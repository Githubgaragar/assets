plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "es.grabadora.llamadas"
    compileSdk = 35

    defaultConfig {
        applicationId = "es.grabadora.llamadas"
        minSdk = 31
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // Clave fija para que las actualizaciones se instalen encima de la versión anterior
    // sin tener que desinstalar (y sin perder la lista de grabaciones).
    signingConfigs {
        create("fija") {
            storeFile = file("grabadora.keystore")
            storePassword = "android"
            keyAlias = "grabadora"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fija")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fija")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    // Vosk carga sus librerías nativas con JNA: más fiable si se extraen al instalar.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    // Reconocimiento de voz sin conexión (todo se procesa en el teléfono)
    implementation("com.alphacephei:vosk-android:0.3.75")
}
