plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "site.shoyabsiddique.wristplanner"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "site.shoyabsiddique.wristplanner"
        minSdk = 29
        targetSdk = 36
        // The release workflow numbers its builds; local builds stay at 1.
        versionCode = System.getenv("VERSION_CODE")?.toInt() ?: 2
        versionName = System.getenv("VERSION_NAME") ?: "0.2.0"
    }

    signingConfigs {
        // The release workflow supplies the key, so its builds update an installed app.
        getByName("debug") {
            System.getenv("SIGNING_KEYSTORE")?.let { storeFile = file(it) }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed with this computer's debug key so it installs over the test build and
            // keeps its data. A store release would need a key of its own.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons)
    testImplementation(libs.junit)
}
