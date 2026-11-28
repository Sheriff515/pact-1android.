import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Optional cloud settings (Google sign-in / backup). Leave empty to run fully offline.
// Provide them either in /pact-config.properties or as environment variables / GitHub secrets.
val pactConfig = Properties().apply {
    val f = rootProject.file("pact-config.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun cfg(name: String): String = (System.getenv(name) ?: pactConfig.getProperty(name) ?: "").trim()

android {
    namespace = "com.pact.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pact.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.1.0"
        // Both ML runtimes ship native code; the Redmi Note 13 is 64-bit ARM, so keep the APK lean.
        ndk { abiFilters += listOf("arm64-v8a") }
        buildConfigField("String", "FIREBASE_API_KEY", "\"${cfg("FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${cfg("FIREBASE_PROJECT_ID")}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${cfg("GOOGLE_WEB_CLIENT_ID")}\"")
    }

    // A fixed signing key committed to the repo, so every new build installs OVER the old one
    // (no uninstall needed). It is a debug key, not a secret.
    signingConfigs {
        getByName("debug") {
            storeFile = file("pact-debug.keystore")
            storePassword = "pactdebug"
            keyAlias = "pactdebug"
            keyPassword = "pactdebug"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("debug") }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources { noCompress += listOf("tflite", "onnx") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs { pickFirsts += "**/libc++_shared.so" }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.work:work-runtime-ktx:2.9.1")

    implementation("org.tensorflow:tensorflow-lite:2.14.0")
    // Second-opinion detector (NudeNet 320n, ONNX). AGPL-3.0 model: see README before distributing PACT.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")

    // OPTIONAL Shizuku integration (used through reflection; PACT works identically without Shizuku).
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}
