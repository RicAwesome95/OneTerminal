import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Lab Activity 6: read the openrouteservice key from secrets.properties (project root)
val secrets = Properties().apply {
    val file = rootProject.file("secrets.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.ddr4.oneterminal"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ddr4.oneterminal"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "2.0"
        // Makes the key available in Kotlin as BuildConfig.ORS_API_KEY
        buildConfigField("String", "ORS_API_KEY", "\"${secrets.getProperty("ORS_API_KEY", "")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    // Real, scannable QR codes for the e-ticket and QR Ph payment
    implementation("com.google.zxing:core:3.5.3")
    // Lab Activity 6: OpenStreetMap map view (free, no key needed for the map tiles)
    implementation("org.osmdroid:osmdroid-android:6.1.20")
}
