plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Shared signing key (the same one your other apps use). The GitHub workflow
// decodes it from the repo secrets. Without those secrets the build still
// works, but falls back to a throwaway debug key (uninstall before updating).
val sharedKeystore: String? = System.getenv("WJOL_KEYSTORE")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.joel.wjol"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.joel.wjol"
        minSdk = 26
        targetSdk = 34
        versionCode = 23
        versionName = "2.14.0"
    }

    signingConfigs {
        getByName("debug") {
            if (sharedKeystore != null) {
                storeFile = file(sharedKeystore)
                storePassword = System.getenv("WJOL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("WJOL_KEY_ALIAS")
                keyPassword = System.getenv("WJOL_KEY_PASSWORD")
            }
        }
    }

    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    // Android Auto + background playback (MediaLibraryService / MediaSession).
    implementation("androidx.media3:media3-session:1.4.1")
}
