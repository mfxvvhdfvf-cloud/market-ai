
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val marketApiUrl = providers.gradleProperty("API_BASE_URL")
    .orElse("https://market-ai-api.onrender.com/")
    .get()
    .trim()

android {
    namespace = "com.marketai.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.marketai.app"
        minSdk = 24
        targetSdk = 35

        versionCode = providers.gradleProperty("VERSION_CODE")
            .orElse("1")
            .get()
            .toInt()

        versionName = providers.gradleProperty("VERSION_NAME")
            .orElse("2.1.0")
            .get()

        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"${marketApiUrl}\""
        )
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }

        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile(
                    "proguard-android-optimize.txt"
                ),
                "proguard-rules.pro"
            )
        }
    }
}

dependencies {
    implementation(
        platform("androidx.compose:compose-bom:2025.02.00")
    )

    implementation("androidx.activity:activity-compose:1.10.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.compose.material3:material3")

    implementation(
        "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0"
    )

    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
