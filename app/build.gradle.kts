import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The upload key for Google Play lives in keystore.properties (next to this project's settings.gradle.kts), which is never committed.
// See docs/PUBLISHING.md. Without that file the release build still works and is signed with the debug key, for installing on your own phone.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val hasUploadKey = keystoreProperties.getProperty("storeFile") != null

// A phone that has the app from earlier sideloaded builds cannot be updated by one signed with the upload key (Android refuses a different
// signature, and uninstalling first would delete the recordings). For your own phone, build with -PdebugSigned: same release build, debug key.
val signWithDebugKey = providers.gradleProperty("debugSigned").isPresent

android {
    namespace = "com.naryzach.pocketstudio"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.naryzach.pocketstudio"
        minSdk = 26
        targetSdk = 36
        // versionCode must go up by at least one for every upload to Google Play; versionName is what people see
        versionCode = 10
        versionName = "0.4.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasUploadKey) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // installs next to the release build instead of replacing it
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "Pocket Studio (debug)")
        }
        release {
            // Not debuggable (much faster Compose). Signed with the upload key when keystore.properties exists (and -PdebugSigned is not given),
            // else with the debug key.
            signingConfig = signingConfigs.getByName(if (hasUploadKey && !signWithDebugKey) "release" else "debug")
            // R8 shrinks and obfuscates the code, and drops unused resources: a smaller download. The mapping file it writes
            // (app/build/outputs/mapping/release/mapping.txt) is what turns a crash report from Play back into readable names.
            isMinifyEnabled = true
            isShrinkResources = true
            resValue("string", "app_name", "Pocket Studio")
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
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// If keystore.properties names a key file that is not there (moved or renamed), say so plainly. Android Studio's "Generate Signed App Bundle"
// brings its own key, and a -PdebugSigned build does not use the file, so those are left alone.
tasks.matching { it.name == "validateSigningRelease" }.configureEach {
    doFirst {
        val named = keystoreProperties.getProperty("storeFile")?.let { rootProject.file(it) }
        if (named != null && !named.isFile && !signWithDebugKey && !project.hasProperty("android.injected.signing.store.file")) {
            throw GradleException("keystore.properties says the upload key is $named, but there is no such file. Edit storeFile there to point at your key (see docs/PUBLISHING.md).")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}
