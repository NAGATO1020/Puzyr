// Ekran görüntüsü testi (bilgisayarda, telefon gerekmez). Ayrı modül: Android testleri java.awt / ImageIO kullanamıyor.
//   gradlew :samples:test -Psamples=1          → ocr-samples/ ile okuma testi, önceki sürümle karşılaştırma
//   gradlew :samples:test -Psamples=baseline   → sonucu yeni karşılaştırma noktası yap
plugins { id("org.jetbrains.kotlin.jvm") }

// Uygulamanın kendi temizleme kodu (Android'e bağlı değil) aynen kullanılır
sourceSets.main {
    kotlin.srcDir("../app/src/main/java")
    kotlin.include("app/puzyr/ocr/TextCleaner.kt", "app/puzyr/ocr/PageText.kt", "app/puzyr/dict/Dictionary.kt", "stubs/**")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Telefondakiyle aynı Tesseract (LSTM) + webp okuyucu
    testImplementation("net.sourceforge.tess4j:tess4j:5.13.0")
    testImplementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
java { targetCompatibility = JavaVersion.VERSION_17; sourceCompatibility = JavaVersion.VERSION_17 }

tasks.test {
    systemProperty("puzyr.samples", (project.findProperty("samples") ?: "").toString())
    systemProperty("puzyr.root", rootProject.projectDir.absolutePath)
    systemProperty("puzyr.psm", (project.findProperty("psm") ?: "").toString())
    maxHeapSize = "3g"
    testLogging { showStandardStreams = true; events("failed") }
    if (project.hasProperty("samples")) outputs.upToDateWhen { false }
}
