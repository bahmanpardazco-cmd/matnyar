plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.matnyar"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.matnyar"
        minSdk = 24
        targetSdk = 34
        // Every build on GitHub gets the next number, matching its release tag.
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionCode = build
        versionName = "1.0.$build"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    // One lasting key for every release, so that a new version installs over the old one.
    // The key file itself is the secret; without it (e.g. on a computer) the usual debug key is used.
    System.getenv("SIGNING_KEY_FILE")?.let { key ->
        signingConfigs.getByName("debug") {
            storeFile = file(key)
            storeType = "PKCS12"
            storePassword = "soorat-jalase"
            keyAlias = "app"
            keyPassword = "soorat-jalase"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "onnx" }
}

dependencies {
    // The library and the models are fetched by scripts/fetch-deps.sh
    implementation(files("libs/sherpa-onnx.aar"))
    implementation("androidx.annotation:annotation:1.9.1")
    testImplementation("junit:junit:4.13.2")
}
