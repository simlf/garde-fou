plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing reads a personal keystore from ~/.gradle/gradle.properties (see README).
// Without these properties, assembleRelease signs with the debug key.
val releaseStoreFile = providers.gradleProperty("xsg.storeFile").orNull
val releaseStorePassword = providers.gradleProperty("xsg.storePassword").orNull
val releaseKeyAlias = providers.gradleProperty("xsg.keyAlias").orNull
val releaseKeyPassword = providers.gradleProperty("xsg.keyPassword").orNull
val hasReleaseKey = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all { it != null }

android {
    namespace = "dev.xscrollguard"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.xscrollguard"
        // 28 is the floor for AccessibilityEvent.scrollDeltaY.
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        // LiteRT's native libraries for the phone's processor only.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // Readable stack traces matter more than APK size for a one-user app.
            isMinifyEnabled = false
            // Without a personal key, the debug key: the release build installs over a debug one and
            // runs the picture check about 30% faster, because a debuggable app is not fully compiled.
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = false
    }
}

dependencies {
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    // Supplies Dispatchers.Main; without it MainScope().launch crashes the app at start.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Runs the bundled picture model on the CPU.
    implementation("com.google.ai.edge.litert:litert:2.5.0")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
