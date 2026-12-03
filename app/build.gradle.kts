plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseKeystore = System.getenv("HI_STUDIO_KEYSTORE")

android {
    namespace = "com.hyperos.islandstudio"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.hyperos.islandstudio"
        minSdk = 31
        targetSdk = 36
        versionCode = 16
        versionName = "1.3.2.1"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (!releaseKeystore.isNullOrBlank()) create("hiStudio") {
            storeFile = file(releaseKeystore)
            storePassword = System.getenv("HI_STUDIO_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("HI_STUDIO_KEY_ALIAS") ?: "hi-studio"
            keyPassword = System.getenv("HI_STUDIO_KEY_PASSWORD") ?: System.getenv("HI_STUDIO_KEYSTORE_PASSWORD")
            enableV1Signing = false
            enableV2Signing = true
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("hiStudio")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("compact") {
            // Same optimizations as release; debug key allows updating local builds.
            initWith(getByName("release"))
            signingConfig = signingConfigs.findByName("hiStudio") ?: signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        // Favor APK size over direct loading of uncompressed entries.
        dex.useLegacyPackaging = true
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
