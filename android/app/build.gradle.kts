// The Android app is the website in a Trusted Web Activity: Chrome shows https://szozsak.deaths-coffer.com
// full screen, with no URL bar once the site's /.well-known/assetlinks.json names this app's signing key.
// It has no code of its own; androidbrowserhelper's LauncherActivity does everything.
plugins {
    id("com.android.application")
}

// Release signing comes from the environment, so the keystore and its passwords never enter the repository.
val keystore: String? = System.getenv("SZOZSAK_KEYSTORE")

android {
    namespace = "com.deathscoffer.szozsak"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.deathscoffer.szozsak"
        minSdk = 24
        targetSdk = 36
        versionCode = (System.getenv("SZOZSAK_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("SZOZSAK_VERSION_NAME") ?: "1.0"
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
        release {
            isMinifyEnabled = false
            if (keystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
}

dependencies {
    implementation("com.google.androidbrowserhelper:androidbrowserhelper:2.8.0")
}
