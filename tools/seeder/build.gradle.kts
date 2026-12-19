// Test-only fixture: publishes sample Watch Next rows and a MediaSession so CleanHome can be exercised on an emulator.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.cleanhome.seeder"
    compileSdk = 34
    defaultConfig { minSdk = 28; targetSdk = 34; versionCode = 1; versionName = "1" }
    flavorDimensions += "role"
    productFlavors {
        create("shows") { dimension = "role"; applicationId = "com.cleanhome.seeder.shows"; resValue("string", "app_name", "Seeder Shows") }
        create("music") { dimension = "role"; applicationId = "com.cleanhome.seeder.music"; resValue("string", "app_name", "Seeder Music") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
