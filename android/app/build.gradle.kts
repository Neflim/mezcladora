plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// El número de compilación lo pone GitHub Actions; compilando a mano queda en 1.
val compilacion = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val firmaArchivo: String? = System.getenv("FIRMA_ARCHIVO")

android {
    namespace = "io.github.neflim.mezcladora"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.neflim.mezcladora"
        minSdk = 26
        targetSdk = 36
        versionCode = compilacion
        versionName = "0.3.1-build.$compilacion"
    }

    signingConfigs {
        if (!firmaArchivo.isNullOrBlank()) {
            create("propia") {
                storeFile = file(firmaArchivo)
                storePassword = System.getenv("FIRMA_CLAVE")
                // Si se reusa la clave de Cuentas Claras, el alias es «cuentasclaras» (ver README).
                keyAlias = System.getenv("FIRMA_ALIAS")?.takeIf { it.isNotBlank() } ?: "mezcladora"
                keyPassword = System.getenv("FIRMA_CLAVE")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Sin clave propia se firma con una temporal (ver README).
            signingConfig = signingConfigs.findByName("propia") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    val compose = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(compose)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")

    testImplementation("junit:junit:4.13.2")
    // En el teléfono org.json viene con Android; en las pruebas hay que traerlo.
    testImplementation("org.json:json:20250517")
}
