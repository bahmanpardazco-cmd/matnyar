plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.matnyar"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.matnyar"
        minSdk = 24
        targetSdk = 35
        // Every build on GitHub gets the next number, matching its release tag.
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionCode = build
        versionName = "2.0.$build"
        // Phones; the emulator in the tests asks for x86_64.
        ndk { abiFilters += (findProperty("abis") ?: "arm64-v8a,armeabi-v7a").toString().split(',') }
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
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
        ).map { "-opt-in=$it" }
    }
    // Compressed inside the app file: a much smaller download for the same app.
    packaging { jniLibs { useLegacyPackaging = true } }
    testOptions { unitTests { isReturnDefaultValues = true } }
}

dependencies {
    // The library, the models and the fonts are fetched by scripts/fetch-deps.sh
    implementation(files("libs/sherpa-onnx.aar"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // the one inside Android is only a stub on a computer
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
