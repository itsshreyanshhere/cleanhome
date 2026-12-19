import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// keystore/ is not in the repository. With it, every build is signed with the CleanHome release key; without it
// (a fresh clone), builds use the standard debug key so the project still builds. See README "Build".
val keystoreFile = rootProject.file("keystore/keystore.properties")
val hasReleaseKey = keystoreFile.exists()
val keystoreProps = Properties().apply {
    if (hasReleaseKey) keystoreFile.inputStream().use { load(it) }
}

// Monotonic version code (minutes since 2026-01-01 UTC) so every new build installs over the last one.
val autoVersionCode = ((System.currentTimeMillis() / 1000L - 1_767_225_600L) / 60L).toInt().coerceAtLeast(1)

android {
    namespace = "com.cleanhome.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.cleanhome.tv"
        minSdk = 28
        targetSdk = 34
        versionCode = autoVersionCode
        versionName = "1.0"
    }

    signingConfigs {
        if (hasReleaseKey) create("release") {
            storeFile = rootProject.file("keystore/" + keystoreProps.getProperty("storeFile", "cleanhome-release.jks"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
        debug {
            // Same key as release so debug and release builds can replace each other on the TV.
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.10" }

    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
