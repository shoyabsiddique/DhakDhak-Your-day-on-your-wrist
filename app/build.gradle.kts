import java.util.Properties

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
        versionCode = System.getenv("VERSION_CODE")?.toInt() ?: 3
        versionName = System.getenv("VERSION_NAME") ?: "0.2.1"
    }

    signingConfigs {
        // The release workflow supplies the key, so its builds update an installed app.
        getByName("debug") {
            System.getenv("SIGNING_KEYSTORE")?.let { storeFile = file(it) }
        }
        // The Play Store upload key. keystore.properties stays on this computer, out of git.
        val upload = rootProject.file("keystore.properties")
        if (upload.exists()) {
            val key = Properties().apply { upload.inputStream().use { load(it) } }
            create("upload") {
                storeFile = file(key.getProperty("storeFile"))
                storePassword = key.getProperty("storePassword")
                keyAlias = key.getProperty("keyAlias")
                keyPassword = key.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with this computer's debug key so it installs over the test build and
            // keeps its data. A store release would need a key of its own.
            signingConfig = signingConfigs.getByName("debug")
        }
        // The Play Store bundle: ./gradlew bundlePlay. Unsigned until there is an upload key.
        create("play") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.findByName("upload")
            matchingFallbacks += "release"
        }
    }

    // Models run on phones only; the emulator's copy of the library would only add size.
    packaging {
        jniLibs.excludes += "lib/x86_64/liblitertlm_jni.so"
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
    // Runs the assistant's models on the phone.
    implementation(libs.litertlm)
    testImplementation(libs.junit)
    // The Android one is only a stub on the computer that runs the tests.
    testImplementation("org.json:json:20240303")
}
