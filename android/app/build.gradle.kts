plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "co.kemer.tg"
    compileSdk = 34
    defaultConfig {
        applicationId = "co.kemer.tg"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = false
        }
    }
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // Sideload-friendly: same debug key, JAR (v1) + APK (v2) signatures.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.activity:activity-ktx:1.9.2")
    testImplementation("junit:junit:4.13.2")
}

// One installable APK next to kemer_tg.exe. Drop unsigned/debug copies so they are not picked by mistake.
tasks.configureEach {
    if (name == "assembleRelease" || name == "assembleDebug") {
        doLast {
            val dest = rootProject.projectDir.resolve("../KemerBet.apk")
            val candidates = listOf(
                file("build/outputs/apk/release/app-release.apk"),
                file("build/outputs/apk/debug/app-debug.apk"),
            )
            val signed = candidates.firstOrNull { it.exists() }
            if (signed != null) {
                signed.copyTo(dest, overwrite = true)
            }
            file("build/outputs/apk/release/app-release-unsigned.apk").delete()
            file("build/outputs/apk/debug/app-debug.apk").delete()
            file("build/outputs/apk/release/app-release.apk").delete()
        }
    }
}
