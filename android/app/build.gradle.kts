plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Android only installs an update over the app if the same key signed both.
// The key stays out of git; without it, release builds use the debug key.
val releaseKey = rootProject.file("mines.jks")

android {
    namespace = "io.github.ejl191.mines"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.ejl191.mines"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "2.6"
    }

    signingConfigs {
        if (releaseKey.exists()) create("release") {
            storeFile = releaseKey
            storePassword = "minesweeper"
            keyAlias = "mines"
            keyPassword = "minesweeper"
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") ?: signingConfigs["debug"] }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.maxParallelForks = 3; it.systemProperty("shots", rootProject.layout.buildDirectory.dir("shots").get().asFile.path) }
    }
}

// The app itself uses nothing outside Android and Kotlin.
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
}
