import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

val keys = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}

android {
    namespace = "app.alphareimagined"
    compileSdk = 36
    ndkVersion = "29.0.14206865"
    externalNativeBuild { ndkBuild { path = file("src/main/cpp/Android.mk") } }
    defaultConfig {
        applicationId = "app.alphareimagined"
        minSdk = 29
        targetSdk = 36
        versionCode = 13
        versionName = "2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("release") {
            if (keys.isNotEmpty()) {
                storeFile = rootProject.file(keys.getProperty("file"))
                storePassword = keys.getProperty("password")
                keyAlias = keys.getProperty("alias")
                keyPassword = keys.getProperty("password")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keys.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "3g"
                it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
                it.systemProperty("robolectric.dependency.repo.id", "central")
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
            }
        }
    }
    // El modelo se lee directamente desde el APK, y para eso tiene que ir sin comprimir.
    androidResources { noCompress += "onnx" }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs {
            // Comprimidas, la descarga pesa 23 MB menos.
            useLegacyPackaging = true
            // El motor del modelo, solo para móviles de 64 bits. Con -Pemulator, también para el emulador.
            for (abi in listOf("armeabi-v7a", "x86") + if (hasProperty("emulator")) emptyList() else listOf("x86_64")) excludes += "lib/$abi/libonnxruntime*.so"
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.1")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.camera:camera-camera2:1.5.2")
    implementation("androidx.camera:camera-lifecycle:1.5.2")
    implementation("androidx.camera:camera-view:1.5.2")
    // Para dibujar códigos; leerlos, con zxing-cpp, que además los localiza cuando aún no se leen.
    implementation("com.google.zxing:core:3.5.3")
    implementation("io.github.zxing-cpp:android:3.0.2")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Reproduce el vídeo mientras se le prueban LUTs. Lo que se exporta no pasa por aquí.
    implementation("androidx.media3:media3-exoplayer:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.50.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.50.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    // El mismo motor, para probar el modelo de verdad en el ordenador.
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.32.0")
    // Con un móvil o un emulador: la gráfica, los códecs y el sonido.
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
