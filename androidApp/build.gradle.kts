import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

// Release signing keys live in local.properties (never committed).
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "kz.siva.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "kz.siva.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "PROD_API", "\"https://studenthub.studywithraissov.com\"")
        // FCM push (phase 3) stays off until the owner creates a Firebase project.
        buildConfigField("boolean", "PUSH_ENABLED", "false")
    }

    signingConfigs {
        val storePath = localProperties.getProperty("siva.storeFile")
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = localProperties.getProperty("siva.storePassword")
                keyAlias = localProperties.getProperty("siva.keyAlias")
                keyPassword = localProperties.getProperty("siva.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            buildConfigField("String", "DEFAULT_API", "\"https://studenthub.studywithraissov.com\"")
            // phones only: drops the x86 MapLibre/SQLite native libraries from the release APK
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            // local backend through `adb -s emulator-5554 reverse tcp:8080 tcp:8090` (tools/local-backend.sh)
            buildConfigField("String", "DEFAULT_API", "\"http://127.0.0.1:8080\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { generateLocaleConfig = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.koin.android)
}
