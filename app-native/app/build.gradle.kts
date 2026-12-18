import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
    id("com.google.devtools.ksp")
}

// Firebase REST config is not committed. Put apiKey/project in
// keys/firebase.properties (or point FIREBASE_PROPS at your own file).
val firebaseProps = Properties().apply {
    val f = file(System.getenv("FIREBASE_PROPS") ?: "/downloads/keys/firebase.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
// Signing key is not committed either. Set KEYSTORE_PATH / KEYSTORE_PASS_FILE.
val keystoreFile = file(System.getenv("KEYSTORE_PATH") ?: "/downloads/keys/locator-release.jks")
val keystorePassFile = file(System.getenv("KEYSTORE_PASS_FILE") ?: "/downloads/keys/keystore-password.txt")

android {
    namespace = "com.razmera.locator"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.razmera.locator"
        minSdk = 24
        targetSdk = 34
        versionCode = 40
        versionName = "3.14.2"
        buildConfigField("String", "FIREBASE_API_KEY", "\"${firebaseProps.getProperty("apiKey", "REPLACE_WITH_FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_PROJECT", "\"${firebaseProps.getProperty("project", "where-customer")}\"")
    }

    signingConfigs {
        if (keystoreFile.exists() && keystorePassFile.exists()) {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePassFile.readText().trim()
                keyAlias = System.getenv("KEY_ALIAS") ?: "locator"
                keyPassword = keystorePassFile.readText().trim()
            }
        }
    }

    buildTypes {
        release {
            // R8 stays off until a minified build can be smoke-tested on a real phone: a release
            // that crashes on launch is worse than a slow one. The rules are ready in
            // proguard-rules.pro for that build.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    ksp { arg("room.schemaLocation", "$projectDir/schemas") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.core:core-ktx:1.13.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
