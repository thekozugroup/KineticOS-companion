plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // JVM screenshot tests (no emulator). See README "Screenshots".
    alias(libs.plugins.paparazzi)
}

android {
    namespace = "com.kineticos.companion"
    // Compiled against the SDK platform already installed on this machine (android-37);
    // runtime behaviour is pinned by targetSdk.
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kineticos.companion"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        // Debug uses AGP's default debug keystore. No release signing is configured yet.
        release {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":ble"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// Copies the recorded Paparazzi references to docs/screens/ with short names for design review.
tasks.register<Copy>("exportScreens") {
    group = "verification"
    description = "Copies recorded screenshot references to docs/screens/."
    from(layout.projectDirectory.dir("src/test/snapshots/images")) {
        include("*_ScreenSnapshotTest_*.png")
    }
    into(rootProject.layout.projectDirectory.dir("docs/screens"))
    rename(".*_ScreenSnapshotTest_(.*)", "$1")
    // Recording writes the references, so export after it when both run in one invocation.
    mustRunAfter(tasks.matching { it.name == "testDebugUnitTest" })
}
