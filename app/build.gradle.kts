plugins {
    id("com.android.application")
}

android {
    namespace = "dev.mediawidget"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.mediawidget"
        minSdk = 33
        targetSdk = 37
        versionCode = 2
        versionName = "0.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
