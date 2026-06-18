plugins {
    id("com.android.application")
}

android {
    namespace = "id.aplikasitugasakhir.iksan"

    // 🛠️ FIX UTAMA: Naikkan ke SDK 37 agar kompatibel dengan library AndroidX terbaru
    compileSdk = 37

    defaultConfig {
        applicationId = "id.aplikasitugasakhir.iksan"
        minSdk = 26
        targetSdk = 34 // Tetap di 34 agar tidak mengubah behavior runtime dasar aplikasimu
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation(libs.activity.ktx)

    // CameraX (Pondasi Utama Radar Kamera Belakang)
    val cameraVersion = "1.3.1"
    implementation("androidx.camera:camera-core:$cameraVersion")
    implementation("androidx.camera:camera-camera2:$cameraVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraVersion")
    implementation("androidx.camera:camera-view:$cameraVersion")

    // Google ML Kit Object Detection (Deteksi Objek Lokal secara Offline & Cepat)
    implementation("com.google.mlkit:object-detection:17.0.2")

    // Google Play Services (Untuk Akurasi GPS & Navigasi Rute Jalan Kaki)
    implementation("com.google.android.gms:play-services-location:21.1.0")
    implementation("com.google.android.gms:play-services-maps:18.2.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}