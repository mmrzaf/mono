import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Release signing comes from the environment so no key material lives in the repository.
val keystore: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "dev.mono"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.mono.offline"
        minSdk = 30
        targetSdk = 35
        versionCode = 3
        versionName = "1.1.0"
    }

    // The app ships English only, so the translations bundled in AndroidX libraries are dead
    // weight.
    androidResources { localeFilters += "en" }

    dependenciesInfo { includeInApk = false }

    // Metadata for debuggers and Kotlin reflection, which the app does not use.
    packaging.resources.excludes +=
        setOf(
            "DebugProbesKt.bin",
            "kotlin/**",
            "kotlin-tooling-metadata.json",
            "META-INF/*.version",
        )

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        create("release") {
            if (keystore != null) {
                storeFile = file(keystore)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    lint {
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
        // Media3 posts the only notification, and media controls need no permission.
        disable += "NotificationPermission"
    }

    // The playback and screen tests run the real app on Robolectric.
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.maxHeapSize = "2g" }
    }
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.media3.test.utils)
}
