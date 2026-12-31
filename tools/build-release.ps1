[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$ExpectedCommit,
    [switch]$Unsigned,
    [switch]$VerifyInstalled,
    [string]$ExpectedCertificateSha256 = 'c4952e188f59c9a9b6a0efe06bc6ac4336903bb7b10997774e088c30e1c85171'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    function Invoke-Checked([string]$Program, [string[]]$Arguments) {
        & $Program @Arguments
        if ($LASTEXITCODE -ne 0) { throw "$Program failed with exit code $LASTEXITCODE" }
    }
    $head = (git rev-parse HEAD).Trim()
    if ($LASTEXITCODE -ne 0) { throw 'Cannot read Git HEAD' }
    $expected = (git rev-parse --verify "$ExpectedCommit^{commit}").Trim()
    if ($LASTEXITCODE -ne 0 -or $head -ne $expected) { throw 'HEAD differs from ExpectedCommit' }
    $status = git status --porcelain --untracked-files=normal
    if ($LASTEXITCODE -ne 0 -or $status) { throw 'Release requires a clean working tree' }
    if (!$env:JAVA_HOME -or !(Test-Path "$env:JAVA_HOME\bin\java.exe")) { throw 'Set JAVA_HOME to JDK 17' }
    $javaInfo = (& "$env:JAVA_HOME\bin\java.exe" -XshowSettings:properties -version 2>&1 | Out-String)
    if ($javaInfo -notmatch 'java.specification.version\s*=\s*17\s') { throw 'JDK 17 is required' }
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
    if (!$sdk) { throw 'Set ANDROID_HOME to the Android SDK' }
    $tools = Join-Path $sdk 'build-tools\35.0.0'
    $aapt = Join-Path $tools 'aapt.exe'
    $signer = Join-Path $tools 'apksigner.bat'
    if (!(Test-Path $aapt) -or !(Test-Path $signer)) { throw 'Android Build Tools 35.0.0 required' }
    $edition = 'hentai-clicker-desu'
    $applicationId = 'com.gxbriel.waifukiss'
    $versionName = '1.1'
    $versionCode = '4'
    if (!$Unsigned) {
        $signing = if ($env:WAIFU_SIGNING_PROPERTIES) { $env:WAIFU_SIGNING_PROPERTIES } else { Join-Path $root 'signing\signing.properties' }
        if (!(Test-Path $signing)) { throw 'Production signing properties are required' }
    } elseif ($VerifyInstalled) { throw 'Installed verification requires a signed release' }
    Invoke-Checked 'python' @('tools/build_provenance.py', 'check-local')
    Invoke-Checked 'python' @('tools/validate_editions.py', '--edition', $edition)
    $gradleArgs = @(':app:testReleaseUnitTest', ':app:lintRelease', ':app:assembleRelease',
        "-Pedition=$edition", "-PgameId=$applicationId", "-PgameVersionName=$versionName", "-PgameVersionCode=$versionCode",
        "-PbuildGitSha=$head", '-PbuildGitDirty=false',
        '-PlocalBenchmarkSigning=false', '--no-daemon', '--console=plain')
    if ($Unsigned) { $gradleArgs += '-PunsignedRelease=true' }
    Invoke-Checked (Join-Path $root 'gradlew.bat') $gradleArgs
    if ((git rev-parse HEAD).Trim() -ne $head -or (git status --porcelain --untracked-files=normal)) {
        throw 'Source tree changed during the build'
    }
    $metadataPath = Join-Path $root 'app\build\outputs\apk\release\output-metadata.json'
    $output = Get-Content $metadataPath -Raw | ConvertFrom-Json
    if ($output.variantName -ne 'release' -or $output.applicationId -ne $applicationId -or $output.elements.Count -ne 1) {
        throw 'Unexpected Gradle output metadata'
    }
    $apk = Join-Path (Split-Path $metadataPath) $output.elements[0].outputFile
    $verify = @('tools/build_provenance.py', 'verify', '--edition', $edition, '--application-id', $applicationId,
        '--version-name', $versionName, '--version-code', $versionCode, '--sha', $head, '--apk', $apk, '--aapt', $aapt)
    if (!$Unsigned) { $verify += @('--apksigner', $signer, '--cert', $ExpectedCertificateSha256) }
    $report = (Invoke-Checked 'python' $verify | Out-String).Trim()
    $result = $report | ConvertFrom-Json
    $suffix = if ($Unsigned) { '-unsigned' } else { '' }
    $dir = Join-Path $root '.release-artifacts'
    New-Item -ItemType Directory -Force $dir | Out-Null
    $dest = Join-Path $dir ("WaifuKiss-{0}-{1}-{2}{3}.apk" -f $versionName, $versionCode, $head.Substring(0,8), $suffix)
    if (Test-Path $dest) {
        if ((Get-FileHash $dest -Algorithm SHA256).Hash -ne (Get-FileHash $apk -Algorithm SHA256).Hash) {
            throw 'Artifact name already exists with different bytes; preserve it and investigate'
        }
    } else { Copy-Item -LiteralPath $apk -Destination $dest }
    if ((Get-FileHash $dest -Algorithm SHA256).Hash.ToLowerInvariant() -ne $result.sha256) { throw 'Artifact copy mismatch' }
    if ($VerifyInstalled) {
        $adb = Join-Path $sdk 'platform-tools\adb.exe'
        $paths = @(& $adb shell pm path $applicationId)
        if ($LASTEXITCODE -ne 0 -or $paths.Count -ne 1 -or $paths[0] -notmatch '^package:(.+/base\.apk)\s*$') {
            throw 'Expected one installed base APK for the production package'
        }
        $remote = $Matches[1]
        $temp = Join-Path ([IO.Path]::GetTempPath()) (([guid]::NewGuid().ToString()) + '.apk')
        try {
            Invoke-Checked $adb @('pull', $remote, $temp) | Out-Null
            if ((Get-FileHash $temp -Algorithm SHA256).Hash.ToLowerInvariant() -ne $result.sha256) {
                throw 'Installed APK differs from this release artifact'
            }
        } finally { if (Test-Path $temp) { Remove-Item -LiteralPath $temp } }
        Write-Host 'Installed APK matches the verified artifact.'
    }
    $result.apk = $dest
    $result | ConvertTo-Json -Depth 4
} finally { Pop-Location }
