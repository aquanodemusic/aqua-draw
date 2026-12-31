import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// keystore.properties + aquadraw-release.jks sign release builds. They lie in signing-key, or next to settings.gradle.kts.
val keyDir = listOf(rootProject.file("signing-key"), rootProject.projectDir).firstOrNull { it.resolve("keystore.properties").exists() }
val keyProps = Properties().apply { keyDir?.resolve("keystore.properties")?.inputStream()?.use { load(it) } }

android {
    namespace = "com.wavecurve.draw"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        // A name of its own, so that it installs beside the older Draw and never touches its drawings.
        // With the older app's key, -PappId=com.wavecurve.draw builds an update for that one instead.
        applicationId = (findProperty("appId") as String?) ?: "com.wavecurve.aquadraw"
        minSdk = 30
        targetSdk = 36
        versionCode = 41
        versionName = "4.4.2"
    }

    signingConfigs {
        if (keyProps.isNotEmpty()) create("release") {
            storeFile = keyDir!!.resolve(keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxHeapSize = "2g"; it.testLogging.showStandardStreams = true }
        }
    }
    // G'MIC is the only native library; packed, it takes less than half the room
    packaging { jniLibs { useLegacyPackaging = true } }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

dependencies {
    // The app itself has no third-party runtime dependencies.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}
