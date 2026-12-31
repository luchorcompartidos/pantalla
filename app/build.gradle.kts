plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Número de compilación de GitHub Actions: hace que cada APK nuevo sea una actualización del anterior.
val numeroCompilacion = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
val rutaFirma: String? = System.getenv("KEYSTORE_PATH")

android {
    namespace = "com.luchor.pantalla"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.luchor.pantalla"
        minSdk = 26          // Android 8.0: botones de Ajustes rápidos (7+) y "Agregar widget" desde la app (8+)
        targetSdk = 35
        versionCode = numeroCompilacion
        // Lo define el workflow según el tag (ej. 0.0.1); en compilaciones de prueba queda "prueba-N".
        versionName = System.getenv("VERSION_NAME") ?: "prueba-$numeroCompilacion"
    }

    signingConfigs {
        create("fija") {
            if (rutaFirma != null) {
                storeFile = file(rutaFirma)
                storePassword = System.getenv("KEYSTORE_PASS")
                keyAlias = System.getenv("KEYSTORE_ALIAS")   // lo detecta el workflow
                keyPassword = System.getenv("KEYSTORE_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (rutaFirma != null) signingConfigs.getByName("fija")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        // Solo NewApi: lo revisa el paso "Revisar funciones nuevas" de compilar.yml.
        checkOnly += "NewApi"
        abortOnError = false
        checkReleaseBuilds = false
    }
}
