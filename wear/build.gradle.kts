plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.l0gic0l.materialradar.wear"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.l0gic0l.materialradar.wear"
        // Wear OS 3; older watches cannot be updated to it.
        minSdk = 30
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0"
        // Most watches run 32-bit apps, the newest 64-bit ones, and the emulator x86_64; the one with Wear OS 3 needs -Px86.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", if (providers.gradleProperty("x86").isPresent) "x86" else "x86_64") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // As for the phone app: F-Droid signs what it publishes, -PdebugSigned is for installing straight away.
            if (providers.gradleProperty("debugSigned").isPresent) signingConfig = signingConfigs.getByName("debug")
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxParallelForks = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 3) }
        }
    }
}

roborazzi {
    outputDir.set(file("src/test/screenshots"))
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)
    implementation(libs.androidx.wear.input)
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.material3)
    implementation(libs.androidx.wear.complications)
    implementation(libs.androidx.concurrent.futures.ktx)
    implementation(libs.androidx.work.runtime)

    testImplementation(testFixtures(project(":shared")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.wear.tiles.testing)
    // What draws tiles on a watch, for the tests to draw them the same way; its resources would not reach them otherwise.
    debugImplementation(libs.androidx.wear.tiles.renderer)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
