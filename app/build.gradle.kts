import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release key: scripts/keystore.sh writes signing.properties next to the
// keystore. Neither is committed. Every update installed on a robot must be
// signed with the same key, or Android refuses it.
val signing = rootProject.file("signing.properties").takeIf { it.exists() }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}

android {
    namespace = "uz.robotwaiter.screen"
    compileSdk = 36

    defaultConfig {
        applicationId = "uz.robotwaiter.screen"
        // The robot's Android version is not known yet (docs/03), so stay
        // low: 24 is Android 7.0. The diagnostics screen reports the real one.
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "0.2.0"
    }

    signingConfigs {
        if (signing != null) {
            create("release") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
        disable += setOf(
            // Installed by hand on the robot, never through a store.
            "ExpiredTargetSdkVersion", "OldTargetApi", "DataExtractionRules", "MonochromeLauncherIcon",
            // No androidx on purpose: the shell's only dependency is OkHttp.
            "WebViewApiAvailability",
            // The server is on the restaurant LAN over plain HTTP (network_security_config.xml).
            "InsecureBaseConfiguration",
            // Uzbek has no plural forms after a number.
            "PluralsCandidate",
            // Gradle is pinned with a checksum in gradle-wrapper.properties.
            "AndroidGradlePluginVersion",
            "ButtonStyle",
        )
    }
}

kotlin {
    jvmToolchain(17)
}

base {
    archivesName = "robot-waiter-screen"
}

dependencies {
    // WebSocket client for the robot link: Android has none built in.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
}
