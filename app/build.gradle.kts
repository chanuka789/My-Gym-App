import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The signing key is never stored in this repository. See docs/BUILD.md.
val signing = Properties().apply {
    val f = rootProject.file("signing/keystore.properties")
    if (f.exists()) f.inputStream().use(::load)
}

android {
    namespace = "com.spotter.coach"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.spotter.coach"
        minSdk = 34
        targetSdk = 37
        versionCode = 3
        versionName = "2.0.0"
        manifestPlaceholders["openHttp"] = providers.gradleProperty("emulator").isPresent.toString() // the real app only uses https
        buildConfigField("boolean", "EMULATOR", providers.gradleProperty("emulator").isPresent.toString())
    }

    signingConfigs {
        if (signing.isNotEmpty()) create("release") {
            storeFile = rootProject.file("signing/" + signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            ndk { abiFilters += if (providers.gradleProperty("emulator").isPresent) "x86_64" else "arm64-v8a" }
        }
        debug {
            ndk { abiFilters += if (providers.gradleProperty("emulator").isPresent) listOf("x86_64") else listOf("arm64-v8a", "x86_64") }
        }
    }

    // Tests on the virtual phone only: it cannot read ASTC pictures. See tools/look/emulator_textures.py.
    if (providers.gradleProperty("emulator").isPresent) sourceSets.getByName("release").assets.directories.add(rootProject.file("build/emulator-assets").path)
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += listOf("glb", "ktx") } // the 3D engine reads them directly from the app file
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.systemProperty("robolectric.graphicsMode", "NATIVE"); it.maxHeapSize = "3g"; it.systemProperty("roborazzi.test.record", "true"); it.systemProperty("shots", rootProject.layout.buildDirectory.dir("shots").get().asFile.path) } } }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

kotlin { jvmToolchain(21) }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.health)
    implementation(libs.filament)
    implementation(libs.filament.gltfio)
    implementation(libs.filament.utils)
    implementation(libs.backdrop)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.compose.test.junit)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.test.manifest)
}
