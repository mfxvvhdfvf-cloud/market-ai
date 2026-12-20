import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun gradleValue(name: String, default: String): String =
    providers.gradleProperty(name).orElse(default).get().trim()

val marketApiUrl: String = gradleValue(
    "API_BASE_URL",
    "https://market-ai-5vid.onrender.com/"
)
require(marketApiUrl.startsWith("https://") || marketApiUrl.startsWith("http://")) {
    "API_BASE_URL must start with https:// (or http:// for local testing)."
}
require(!marketApiUrl.contains('"')) {
    "API_BASE_URL must not contain quotation marks."
}

val appVersionCode: Int = gradleValue("VERSION_CODE", "1")
    .toIntOrNull()
    ?.takeIf { it > 0 }
    ?: error("VERSION_CODE must be a positive integer.")

val appVersionName: String = gradleValue("VERSION_NAME", "2.2.0")

val releaseKeystorePath: String? = System.getenv("MARKET_AI_KEYSTORE_PATH")
    ?.takeIf { it.isNotBlank() }

android {
    namespace = "com.marketai.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.marketai.app"
        minSdk = 24
        targetSdk = 35

        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"$marketApiUrl\""
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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

    signingConfigs {
        releaseKeystorePath?.let { keystorePath ->
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("MARKET_AI_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MARKET_AI_KEY_ALIAS")
                keyPassword = System.getenv("MARKET_AI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true

            if (releaseKeystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }

            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            val customRules = file("proguard-rules.pro")
            if (customRules.exists()) {
                proguardFiles(customRules)
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(
        platform("androidx.compose:compose-bom:2025.06.01")
    )

    implementation("androidx.activity:activity-compose:1.10.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation(
        "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2"
    )

    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
