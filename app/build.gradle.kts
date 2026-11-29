import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// İmza anahtarı depo DIŞINDA durur: ../Puzyr-keys/keystore.properties
val keyProps = Properties().apply {
    val f = rootProject.file("../Puzyr-keys/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.puzyr"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.puzyr"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.property("puzyrVersionCode") as String).toInt()
        versionName = project.property("puzyrVersionName") as String
        buildConfigField("String", "UPDATE_REPO", "\"NAGATO1020/Puzyr\"")
        // Sadece 64-bit ARM telefonlar (Poco X6 Pro ve günümüz telefonları): APK küçük kalır
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (keyProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file("../Puzyr-keys/" + keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keyProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources { noCompress += listOf("traineddata", "onnx") }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    // Çevrimdışı OCR (Tesseract; rus modeli assets/tessdata içinde)
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    // Çevrimdışı çeviri (ru -> tr/en/fr; modeller telefona bir kez iner)
    implementation("com.google.mlkit:translate:17.0.3")
    // Telefonda çalışan dil modeli (Qwen3-4B, .litertlm). 0.18+ sürümlerinde Qwen şablonu boş mesaj gönderiyor: 0.17.1'de kal
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.17.1")
    // Yazı bölgesi bulucu (çevrimdışı, modeli APK içinde): sadece kutuları kullanırız, okumayı Tesseract yapar
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // PaddleOCR modellerini (ONNX) telefonda çalıştırır
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // birim testlerinde Android'in org.json'u boş taklit
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
