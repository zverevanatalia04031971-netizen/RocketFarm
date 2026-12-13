
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.rocketfarm.browser"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rocketfarm.browser"
        minSdk = 23
        targetSdk = 35
        versionCode = 14
        versionName = "2.3"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}


dependencies {
    implementation("androidx.webkit:webkit:1.13.0")
    implementation("androidx.core:core-ktx:1.16.0")
}
