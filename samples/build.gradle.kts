// Ekran görüntüsü testi (bilgisayarda, telefon gerekmez). Ayrı modül: Android testleri java.awt / ImageIO kullanamıyor.
//   gradlew :samples:test -Psamples=1          → ocr-samples/ ile okuma testi, önceki sürümle karşılaştırma
//   gradlew :samples:test -Psamples=baseline   → sonucu yeni karşılaştırma noktası yap
plugins { id("org.jetbrains.kotlin.jvm") }

// Eğitim betiği (scripts/ocr-train.ps1) kendi derleme klasörünü kullanır: başka bir oturumun ekran görüntüsü testiyle çakışmasın
if (project.hasProperty("trainbuild")) layout.buildDirectory.set(file("build-train"))

// Uygulamanın kendi temizleme kodu (Android'e bağlı değil) aynen kullanılır
sourceSets.main {
    kotlin.srcDir("../app/src/main/java")
    kotlin.include("app/puzyr/ocr/TextCleaner.kt", "app/puzyr/ocr/PageText.kt", "app/puzyr/dict/Dictionary.kt", "stubs/**", "app/puzyr/train/**")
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
    // Başka bir model klasörüyle ölçüm (ör. eğitilmiş model): -Ptessdata=ocr-train/out
    systemProperty("puzyr.tessdata", (project.findProperty("tessdata") ?: "").toString())
    systemProperty("puzyr.split", (project.findProperty("split") ?: "").toString())
    // Gerçek sayfalardan eğitim satırları (RealLinesTest): -Preallines=ocr-train/data/pages
    systemProperty("puzyr.reallines", (project.findProperty("reallines") ?: "").toString())
    maxHeapSize = "3g"
    testLogging { showStandardStreams = true; events("failed") }
    if (project.hasProperty("samples") || project.hasProperty("reallines")) outputs.upToDateWhen { false }
}

// Tesseract ince ayarı için eğitim verisi (scripts/ocr-train.ps1 çağırır):
//   gradlew :samples:trainData -Plines=4000            → ocr-train/data/gen/ (.png + .gt.txt + .box)
//   gradlew :samples:trainData -Pboxes=<klasör>         → telefondan gelen .png + .gt.txt çiftlerine .box
tasks.register<JavaExec>("trainData") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("app.puzyr.train.TrainDataKt")
    workingDir = rootProject.projectDir
    maxHeapSize = "2g"
    val boxes = project.findProperty("boxes")?.toString()
    args = if (boxes != null) listOf("boxes", boxes) else listOf(
        "gen", "app/src/main/assets/dict", (project.findProperty("fonts") ?: "ocr-train/fonts").toString(),
        (project.findProperty("out") ?: "ocr-train/data/gen").toString(),
        (project.findProperty("lines") ?: "4000").toString(), (project.findProperty("seed") ?: "42").toString(),
    )
}
