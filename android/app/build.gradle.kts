
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.marketai.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.marketai.app"
        minSdk = 24
        targetSdk = 35

        versionCode = (project.findProperty("VERSION_CODE") as String?)
            ?.toInt() ?: 1

        versionName = project.findProperty("VERSION_NAME") as String?
            ?: "0.2.0"

        val apiBaseUrl = (project.findProperty("API_BASE_URL") as String?)
            ?: "https://market-ai-5vid.onrender.com"

        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"$apiBaseUrl\""
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    signingConfigs {
        create("release") {
            val storePath = System.getenv("MARKET_AI_KEYSTORE_PATH")

            if (!storePath.isNullOrBlank()) {
                storeFile = file(storePath)
                storePassword = System.getenv("MARKET_AI_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MARKET_AI_KEY_ALIAS")
                keyPassword = System.getenv("MARKET_AI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            val storePath = System.getenv("MARKET_AI_KEYSTORE_PATH")

            if (!storePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }

            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))

    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
