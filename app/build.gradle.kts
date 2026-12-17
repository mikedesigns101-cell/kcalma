import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

// Clave de firma de release: fuera del repositorio (ver PLAN.md §0). Sin ella, la release no se firma.
val firma = Properties().apply {
    val archivo = file(System.getenv("KCALMA_FIRMA") ?: "C:/Users/Mikel/.kcalma/keystore.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
}

// Token de GitHub solo con permiso de escribir incidencias en kcalma (ver PLAN.md §0). Fuera del repositorio.
val tokenInformes = file(System.getenv("KCALMA_INFORMES") ?: "C:/Users/Mikel/.kcalma/github-informes.txt")
    .takeIf { it.exists() }?.readText()?.trim().orEmpty()

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mikel.kcalma"
    compileSdk = 36

    defaultConfig {
        // No cambiar nunca: los amigos perderían sus datos al actualizar.
        applicationId = "com.mikel.kcalma"
        minSdk = 26
        targetSdk = 36
        // -PcodigoPrueba y -PetiquetaPrueba solo para probar actualizaciones en el emulador
        versionCode = (findProperty("codigoPrueba") as String?)?.toInt() ?: 29
        versionName = "0.13.1"
        buildConfigField("String", "GITHUB_INFORMES", "\"$tokenInformes\"")
        buildConfigField("String", "ETIQUETA_PRUEBA", "\"${findProperty("etiquetaPrueba") ?: ""}\"")
    }

    signingConfigs {
        if (firma.getProperty("storeFile") != null) create("release") {
            storeFile = file(firma.getProperty("storeFile"))
            storePassword = firma.getProperty("storePassword")
            keyAlias = firma.getProperty("keyAlias")
            keyPassword = firma.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // El mapa (MapLibre) trae una librería de ~13 MB por tipo de procesador. Fuera la x86 de 32 bits, que no usa
            // ningún móvil actual; x86_64 se queda para poder probar la versión firmada en el emulador.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        }
    }
    // Librerías nativas comprimidas dentro de la APK: la descarga pesa mucho menos
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    // Copia diaria de «Tu cuenta» en segundo plano
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // Escáner: CameraX + ML Kit incluido en la APK (funciona sin Google Play Services ni conexión)
    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // Pasos del móvil (solo lectura)
    implementation("androidx.health.connect:connect-client:1.1.0")
    // CameraX necesita ListenableFuture; Health Connect trae la versión vacía y la tapa
    implementation("com.google.guava:guava:33.3.1-android")
    // Mapa de las actividades con GPS: MapLibre con los mapas libres de OpenFreeMap (D86), sin clave ni cuenta
    implementation("org.maplibre.gl:android-sdk:13.8.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    // org.json real: en los tests unitarios el de Android son solo huecos
    testImplementation("org.json:json:20240303")
}
