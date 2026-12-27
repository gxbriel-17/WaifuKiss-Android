plugins {
    id("com.android.test")
    id("org.jetbrains.kotlin.android")
    id("androidx.baselineprofile")
}

val edition = providers.gradleProperty("edition").orElse("hentai-clicker-desu").get()
val applicationId = providers.gradleProperty("gameId").orElse(
    if (edition == "hentai-clicker-desu") "com.gxbriel.waifukiss"
    else "dev.gxbriel.lite.${edition.replace('-', '_')}"
).get()

android {
    namespace = "dev.gxbriel.lite.macrobenchmark"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["targetAppId"] = providers.gradleProperty("profileTargetId")
            .orElse("$applicationId.benchmark").get()
        if (providers.gradleProperty("perfettoTracing").orNull == "true") {
            testInstrumentationRunnerArguments["androidx.benchmark.perfettoSdkTracing.enable"] = "true"
        }
    }

    targetProjectPath = ":app"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildTypes {
        create("benchmark") {
            isDebuggable = true
        }
    }
}

dependencies {
    implementation("androidx.benchmark:benchmark-macro-junit4:1.5.0")
    implementation("androidx.test.ext:junit:1.3.0")
    implementation("androidx.test:runner:1.7.0")
    implementation("androidx.test.uiautomator:uiautomator:2.4.1")
    implementation("androidx.tracing:tracing-perfetto:1.0.0")
    implementation("androidx.tracing:tracing-perfetto-binary:1.0.0")
}

baselineProfile {
    useConnectedDevices = true
}
