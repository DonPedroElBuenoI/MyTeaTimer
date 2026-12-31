import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Name der erzeugten APK-Dateien: my-tea-timer-release.apk / my-tea-timer-debug.apk
base.archivesName = "my-tea-timer"

// Signatur-Daten für den Release-Build liegen bewusst außerhalb des Projekts.
val releaseSigningFile = file("${System.getProperty("user.home")}/keystores/my-tea-timer.properties")
val releaseSigning = Properties().apply {
    if (releaseSigningFile.exists()) releaseSigningFile.inputStream().use { load(it) }
}

android {
    namespace = "ch.pedro.myteatimer"
    compileSdk {
        // 37.2: von Compose (BOM 2026.12) mindestens 37.1 verlangt.
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "ch.pedro.myteatimer"
        minSdk = 30
        targetSdk = 37
        // Bei jeder neuen Version erhöhen: versionCode immer um 1 (muss steigen, damit Android
        // ein Update akzeptiert), versionName nach Bedarf (z. B. 1.2 für neue Funktionen).
        versionCode = 10
        versionName = "2.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (releaseSigning.isNotEmpty()) {
                storeFile = file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (releaseSigning.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
                // Kein packageScope: Die Teil-Optimierung nur von androidx/kotlin führte zu
                // IllegalAccessError beim Start (kotlin.collections.* nicht zugreifbar).
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}