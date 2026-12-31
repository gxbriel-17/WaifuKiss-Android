# Production release build

Use JDK 17, Android SDK Build Tools 35.0.0, Python with Pillow, and the
checked-in Gradle 8.13 wrapper. Set JAVA_HOME and ANDROID_HOME. Restore the
edition's catalog-referenced artwork and music locally before building.

From a clean checkout at the intended commit:

    git fetch origin
    .\tools\build-release.ps1 -ExpectedCommit origin/main

Production signing uses signing/signing.properties or the path in
WAIFU_SIGNING_PROPERTIES. Keep that file and the keystore outside Git.
The default certificate fingerprint is the recorded RuStore reference.
Use -ExpectedCertificateSha256 only when intentionally verifying a different
trusted certificate. Use -Unsigned for CI builds without production signing.
It produces an explicitly unsigned artifact.

The script validates inputs, runs release tests/lint/assembly, verifies the
packaged metadata, selected asset hashes, package/version and signing
certificate, and copies the verified APK into .release-artifacts. The
filename contains the version, versionCode and commit. An existing file
with different bytes is never overwritten. Settings displays the commit;
a dirty development build is marked local.

To compare an already installed single-APK production app without changing
the device, add -VerifyInstalled. This pulls its base APK and compares
SHA-256. Split installations are reported as unsupported. The script never
installs, uninstalls or clears application data. For a deliberate signed
update, use adb install -r on the verified artifact after checking the
certificate and version.

## Version reference

The current Gradle default is 1.1 (4). The historical release document
records a signed 1.1 (3) build and a physical RuStore 1.0.0 (2) reference.
It does not establish that 1.1 (3) was published. No version is advanced
automatically; confirm the live RuStore version before publication.

Local artwork, music and other ignored resources must match the intended
edition. The embedded asset manifest hashes the catalog, selected artwork
and music. Release verification checks their actual packaged bytes and
rejects unexpected assets. Source-check CI fixtures are disposable and must
never be used for production.
