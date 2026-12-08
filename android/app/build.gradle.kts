// Szózsák as a native Android app: the same backend as the website, with the phone's own keyboard for guesses.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing comes from the environment, so the keystore and its passwords never enter the repository.
val keystore: String? = System.getenv("SZOZSAK_KEYSTORE")

android {
    namespace = "com.deathscoffer.szozsak"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The id of the web app in a Trusted Web Activity, so this app can ship as its update.
        applicationId = "com.deathscoffer.szozsak"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("SZOZSAK_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("SZOZSAK_VERSION_NAME") ?: "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("SZOZSAK_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SZOZSAK_KEY_ALIAS")
                keyPassword = System.getenv("SZOZSAK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Installs beside the released app.
            applicationIdSuffix = ".dev"
        }
        release {
            isMinifyEnabled = false
            if (keystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.browser:browser:1.10.0")
    // Google sign-in through Play services, with no browser.
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    testImplementation("junit:junit:4.13.2")
    // Gesture tests that run on a phone or emulator: ./gradlew connectedDebugAndroidTest
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // org.json is part of Android, but the JVM unit tests need a real copy.
    testImplementation("org.json:json:20260814")
}
