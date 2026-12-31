import java.util.Properties
import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("androidx.baselineprofile")
}
// Source identity is embedded in BuildConfig and the release asset manifest.
fun gitOutput(vararg args: String): String = runCatching {
    val process = ProcessBuilder(listOf("git") + args).directory(rootDir).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
    check(process.waitFor() == 0)
    output
}.getOrDefault("")
val detectedGitSha = gitOutput("rev-parse", "HEAD").takeIf { it.matches(Regex("[0-9a-f]{40}")) }
val gitSha = providers.gradleProperty("buildGitSha").orNull?.also {
    require(it.matches(Regex("[0-9a-f]{40}"))) { "Invalid buildGitSha" }
} ?: detectedGitSha ?: "unknown"
val gitDirty = providers.gradleProperty("buildGitDirty").orNull?.toBooleanStrict()
    ?: (gitSha == "unknown" || gitOutput("status", "--porcelain", "--untracked-files=normal").isNotEmpty())
val versionLabel = providers.gradleProperty("gameVersionName").orElse("1.1").get()
val versionNumber = providers.gradleProperty("gameVersionCode").orElse("4").get().toInt()
val edition = providers.gradleProperty("edition").orElse("hentai-clicker-desu").get()
require(edition.matches(Regex("[a-z0-9_-]+"))) { "Invalid edition" }
val pack = rootProject.file("editions/$edition")
val editionAssets = pack.resolve("assets")
val stagedEditionAssets = layout.buildDirectory.dir("generated/editionAssets/main")
val stagedEditionThumbs = layout.buildDirectory.dir("generated/editionThumbs/main")
val gameId = providers.gradleProperty("gameId").orElse(
    if (edition == "hentai-clicker-desu") "com.gxbriel.waifukiss" else "dev.gxbriel.lite.${edition.replace('-', '_')}"
).get()
require(edition == "hentai-clicker-desu" || gameId != "com.gxbriel.waifukiss") { "Each edition needs a separate applicationId" }
val catalogFile = editionAssets.resolve("catalog.json")
require(catalogFile.isFile) { "Missing catalog for $edition" }
val catalogData = groovy.json.JsonSlurper().parse(catalogFile) as Map<*, *>
val artworkSources = linkedMapOf<String, File>()
(catalogData["characters"] as? List<*> ?: error("Invalid edition catalog: missing characters"))
    .forEach { character ->
        val stages = (character as? Map<*, *>)?.get("stages") as? List<*>
            ?: error("Invalid edition catalog: missing stages")
        stages.forEach stageLoop@{ stage ->
            val art = (stage as? Map<*, *>)?.get("art") as? String ?: return@stageLoop
            require(!art.startsWith('/') && art.split('/').none { it.isBlank() || it == "." || it == ".." }) {
                "Invalid art path: $art"
            }
            val source = editionAssets.resolve(art)
            require(source.isFile) {
                "Missing selected art asset: $art. Keep originals in originals/ and add only the chosen game asset under assets/."
            }
            artworkSources.putIfAbsent(art, source)
        }
    }

val generateBlurredThumbs = tasks.register<Exec>("generateBlurredThumbs") {
    workingDir(rootProject.projectDir)
    inputs.file(catalogFile)
    inputs.files(artworkSources.values)
    outputs.dir(stagedEditionThumbs)
    commandLine(
        providers.gradleProperty("pythonExecutable").orElse("python").get(),
        rootProject.file("tools/generate_blurred_thumbs.py"),
        "--edition", edition,
        "--output-dir", stagedEditionThumbs.get().dir("thumbs").asFile.absolutePath
    )
}

// Sync is Gradle-incremental: unchanged inputs keep the output UP-TO-DATE;
// on an art change, only selected catalog assets are synced, never originals/cache.
val prepareEditionAssets = tasks.register<Sync>("prepareEditionAssets") {
    from(catalogFile) { rename { "catalog.json" } }
    val musicDir = editionAssets.resolve("music")
    if (musicDir.isDirectory) {
        from(musicDir) {
            include("*.mp3")
            into("music")
        }
    }
    artworkSources.forEach { (art, source) ->
        from(source) {
            val parent = art.substringBeforeLast('/', "")
            if (parent.isNotEmpty()) into(parent)
            rename { art.substringAfterLast('/') }
        }
    }
    into(stagedEditionAssets)
    includeEmptyDirs = false
}

val releaseProvenanceDir = layout.buildDirectory.dir("generated/releaseProvenance")
val generateReleaseProvenance = tasks.register<Exec>("generateReleaseProvenance") {
    inputs.file(catalogFile)
    inputs.files(artworkSources.values)
    inputs.files(fileTree(editionAssets.resolve("music")) { include("*.mp3") })
    inputs.file(rootProject.file("tools/build_provenance.py"))
    inputs.dir("src/main/res")
    inputs.property("identity", listOf(edition, gameId, versionLabel, versionNumber.toString(), gitSha, gitDirty.toString()))
    outputs.dir(releaseProvenanceDir)
    workingDir(rootProject.projectDir)
    commandLine(
        providers.gradleProperty("pythonExecutable").orElse("python").get(),
        rootProject.file("tools/build_provenance.py"), "generate",
        "--edition", edition, "--application-id", gameId,
        "--version-name", versionLabel, "--version-code", versionNumber.toString(),
        "--sha", gitSha, "--dirty", gitDirty.toString(),
        "--output", releaseProvenanceDir.get().asFile.absolutePath
    )
}

// Explicit opt-in JPEG pass only; normal assemble tasks never run encoders.
tasks.register<Exec>("optimizeEditionAssets") {
    workingDir(rootProject.projectDir)
    commandLine(
        providers.gradleProperty("pythonExecutable").orElse("python").get(),
        rootProject.file("tools/optimize_jpegs.py"),
        "--edition", edition,
        "--jpegtran", providers.gradleProperty("jpegtranExecutable")
            .orElse(providers.environmentVariable("JPEGTRAN"))
            .orElse("jpegtran").get(),
        "--jobs", providers.gradleProperty("assetJobs").orElse("4").get()
    )
}
android {
    namespace = "dev.gxbriel.lite"
    compileSdk = 35
    defaultConfig {
        applicationId = gameId
        minSdk = 26
        targetSdk = 35
        versionCode = versionNumber
        versionName = versionLabel
        buildConfigField("String", "BUILD_GIT_SHA", "\"$gitSha\"")
        buildConfigField("boolean", "BUILD_DIRTY", gitDirty.toString())
        buildConfigField("String", "BUILD_EDITION", "\"$edition\"")
        resValue("string", "app_name", providers.gradleProperty("gameName").orElse("Waifu Kiss").get())
        val localConfig = Properties().apply {
            rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
        }
        val metricaKey = providers.gradleProperty("appMetricaApiKey")
            .orElse(providers.environmentVariable("APPMETRICA_API_KEY"))
            .orElse(localConfig.getProperty("appMetricaApiKey", "")).get()
        require(metricaKey.isEmpty() || metricaKey.matches(Regex("[a-zA-Z0-9_-]+")))
        buildConfigField("String", "APPMETRICA_API_KEY", "\"$metricaKey\"")
        buildConfigField("boolean", "USE_YANDEX_DEMO_ADS", "false")
        buildConfigField("boolean", "BENCHMARK_TRACE", "false")
        buildConfigField("boolean", "BENCHMARK_JANK_STATS", "true")
        buildConfigField("int", "FOG_DRIFT_MS", "80")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets["main"].assets.setSrcDirs(listOf(stagedEditionAssets, stagedEditionThumbs))
    sourceSets["release"].assets.srcDir(generateReleaseProvenance)
    buildFeatures {
        compose = true
        buildConfig = true
    }
    val signingPropertiesFile = providers.environmentVariable("WAIFU_SIGNING_PROPERTIES").orNull
        ?.let { file(it) } ?: rootProject.file("signing/signing.properties")
    if (providers.gradleProperty("unsignedRelease").orNull != "true" && signingPropertiesFile.isFile) {
        val signingProps = Properties().apply {
            signingPropertiesFile.inputStream().use { load(it) }
        }
        signingConfigs {
            create("release") {
                val configuredStore = File(signingProps.getProperty("storeFile"))
                storeFile = if (configuredStore.isAbsolute) configuredStore else {
                    val local = rootProject.file(configuredStore.path)
                    if (local.isFile) local else signingPropertiesFile.parentFile.parentFile.resolve(configuredStore.path)
                }
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
                storeType = signingProps.getProperty("storeType", "PKCS12")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val localConfig = Properties().apply {
            rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
        }
        val metricaKey = providers.gradleProperty("appMetricaApiKey")
            .orElse(providers.environmentVariable("APPMETRICA_API_KEY"))
            .orElse(localConfig.getProperty("appMetricaApiKey", "")).get()
        require(metricaKey.isEmpty() || metricaKey.matches(Regex("[a-zA-Z0-9_-]+")))
        buildConfigField("String", "APPMETRICA_API_KEY", "\"$metricaKey\"")
        buildConfigField("boolean", "USE_YANDEX_DEMO_ADS", "false")
            if (providers.gradleProperty("localBenchmarkSigning").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            } else if (signingConfigs.findByName("release") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("benchmark") {
            initWith(getByName("release"))
            buildConfigField("boolean", "BENCHMARK_TRACE", "true")
            buildConfigField("boolean", "BENCHMARK_JANK_STATS", providers.gradleProperty("benchmarkJankStats").orElse("true").get().toBooleanStrict().toString())
            val fogInterval = providers.gradleProperty("benchmarkFogMs").orElse("80").get().toInt()
            require(fogInterval in setOf(0, 16, 80))
            buildConfigField("int", "FOG_DRIFT_MS", fogInterval.toString())
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        create("adPreview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".adpreview"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            buildConfigField("boolean", "USE_YANDEX_DEMO_ADS", "true")
            resValue("string", "app_name", "Waifu Kiss · Yandex Demo")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
tasks.named("preBuild").configure { dependsOn(prepareEditionAssets, generateBlurredThumbs) }
tasks.matching { it.name == "mergeReleaseAssets" }.configureEach { dependsOn(generateReleaseProvenance) }
tasks.matching { it.name.contains("Release", ignoreCase = true) && it.name.contains("lint", ignoreCase = true) }
    .configureEach { dependsOn(generateReleaseProvenance) }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.runtime:runtime-tracing")
    implementation("androidx.metrics:metrics-performance:1.0.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    baselineProfile(project(":macrobenchmark"))
    implementation("com.yandex.android:mobileads:8.8.1")
    implementation("io.appmetrica.analytics:analytics:8.6.0")
    implementation("ru.rustore.sdk:review:11.0.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
baselineProfile {
    saveInSrc = true
}
