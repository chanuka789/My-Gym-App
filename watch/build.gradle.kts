import java.util.Properties

plugins { alias(libs.plugins.android.application) }

val signing = Properties().apply { val f = rootProject.file("signing/keystore.properties"); if (f.exists()) f.inputStream().use(::load) }

/** A very small app for the watch. It has no libraries: one screen, one service. */
android {
    namespace = "com.spotter.watch"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { applicationId = "com.spotter.watch"; minSdk = 30; targetSdk = 35; versionCode = 1; versionName = "1.0.0" }
    signingConfigs { if (signing.isNotEmpty()) create("release") { storeFile = rootProject.file("signing/" + signing.getProperty("storeFile")); storePassword = signing.getProperty("storePassword"); keyAlias = signing.getProperty("keyAlias"); keyPassword = signing.getProperty("keyPassword") } }
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.findByName("release") } }
}
kotlin { jvmToolchain(21) }
