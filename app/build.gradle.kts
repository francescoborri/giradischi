plugins {
    id("com.android.application")
}

/**
 * Release signing key. Read from environment variables (GitHub Actions) or from Gradle
 * properties, e.g. in ~/.gradle/gradle.properties on your own computer. It never goes
 * into the repository. Without it, release builds are signed with the debug key.
 */
fun secret(name: String): String? =
    System.getenv(name) ?: (findProperty(name) as String?)

val releaseKeystore = secret("GIRADISCHI_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "io.github.francescoborri.giradischi"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.francescoborri.giradischi"
        minSdk = 33
        targetSdk = 37
        versionCode = 4
        versionName = "0.2.0"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = secret("GIRADISCHI_KEYSTORE_PASSWORD")
                keyAlias = secret("GIRADISCHI_KEY_ALIAS")
                keyPassword = secret("GIRADISCHI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Test builds install next to the published app ("Giradischi Dev"), so trying a change
        // needs neither the release key nor uninstalling the real one.
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
