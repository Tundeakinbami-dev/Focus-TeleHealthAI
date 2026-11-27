import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services) apply false
}

// Keep protobuf-javalite compatible with Firebase's bundled Protolite classes.
configurations.configureEach {
    resolutionStrategy.force(
        "com.google.protobuf:protobuf-javalite:3.25.1"
    )
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(localPropertiesFile.inputStream())
}

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("keystore.properties")
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(keystorePropertiesFile.inputStream())
}

fun escapeBuildConfigString(value: String): String =
    value.trim().replace("\\", "\\\\").replace("\"", "\\\"")

val presageApiKey: String = escapeBuildConfigString(localProperties.getProperty("PRESAGE_API_KEY") ?: "")
val geminiApiKey: String = escapeBuildConfigString(localProperties.getProperty("GEMINI_API_KEY") ?: "")
val aiProxyUrl: String = escapeBuildConfigString(localProperties.getProperty("AI_PROXY_URL") ?: "")
val allowUnproxiedReleaseKey: Boolean =
    (localProperties.getProperty("ALLOW_UNPROXIED_RELEASE_KEY") ?: "false").trim().toBoolean()
val hasGoogleServicesJson: Boolean = file("google-services.json").exists()

android {
    namespace = "com.focustelehealth.app"
    compileSdk = 36

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            val storeFilePath = keystoreProperties.getProperty("storeFile")?.trim()
            val storePw = keystoreProperties.getProperty("storePassword")?.trim()
            val alias = keystoreProperties.getProperty("keyAlias")?.trim()
            val keyPw = keystoreProperties.getProperty("keyPassword")?.trim()
            if (!storeFilePath.isNullOrBlank() && !storePw.isNullOrBlank() && !alias.isNullOrBlank() && !keyPw.isNullOrBlank()) {
                create("release") {
                    storeFile = rootProject.file(storeFilePath)
                    storePassword = storePw
                    keyAlias = alias
                    keyPassword = keyPw
                }
            }
        }
    }

    defaultConfig {
        applicationId = "com.focustelehealth.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "PRESAGE_API_KEY", "\"$presageApiKey\"")
        buildConfigField("String", "GEMINI_API_KEY", "\"\"")
        buildConfigField("String", "AI_PROXY_URL", "\"$aiProxyUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfigs.findByName("release")?.let {
                signingConfig = it
            }
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }

            // Never embed raw GEMINI_API_KEY into release APKs when using a backend proxy or Firebase AI Logic
            val releaseGeminiKey = if (aiProxyUrl.isBlank() && !hasGoogleServicesJson && allowUnproxiedReleaseKey) {
                logger.warn("SECURITY WARNING: Embedding GEMINI_API_KEY in release APK via ALLOW_UNPROXIED_RELEASE_KEY=true. Use AI_PROXY_URL or google-services.json for public distribution.")
                geminiApiKey
            } else {
                if (aiProxyUrl.isBlank() && !hasGoogleServicesJson && geminiApiKey.isNotBlank()) {
                    logger.lifecycle("Release security: withholding GEMINI_API_KEY from release APK. Configure AI_PROXY_URL or app/google-services.json (or set ALLOW_UNPROXIED_RELEASE_KEY=true for trusted closed demos).")
                }
                ""
            }
            buildConfigField("String", "GEMINI_API_KEY", "\"$releaseGeminiKey\"")
        }
        debug {
            buildConfigField("String", "PRESAGE_API_KEY", "\"$presageApiKey\"")
            buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")
            buildConfigField("String", "AI_PROXY_URL", "\"$aiProxyUrl\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=com.google.firebase.ai.type.PublicPreviewAPI"
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    // Coroutines & Serialization
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Local Storage (Room)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Background notifications
    implementation(libs.androidx.work.runtime.ktx)

    // CameraX
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation("com.google.guava:guava:33.3.1-android")

    // Presage SmartSpectra SDK
    implementation(libs.presage.smartspectra)

    // Firebase AI Logic & On-Device Hybrid Inference
    implementation(libs.firebase.ai)
    implementation(libs.firebase.ai.ondevice)

    // Firebase Ecosystem
    implementation(libs.firebase.appcheck)
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.appcheck.debug)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

// Apply Google Services plugin only when google-services.json is present
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}
