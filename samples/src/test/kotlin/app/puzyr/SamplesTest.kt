package app.puzyr

import app.puzyr.ocr.TextCleaner
import net.sourceforge.tess4j.Tesseract
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.Executors
import javax.imageio.ImageIO

/**
 * Gerçek ekran görüntüleriyle okuma testi (bilgisayarda, telefon gerekmez).
 *
 * ocr-samples/real/ içindeki görüntüler (git'e girmez: telif) telefondakiyle aynı Tesseract + tessdata_best "rus"
 * modeli + aynı karakter listesi + aynı görüntü hazırlığı + TextCleaner ile okunur, ocr-samples/transcripts.txt
 * içindeki doğru metinle kelime kelime karşılaştırılır.
 *
 * Ölçüler: bulma (doğru kelimelerin yüzde kaçı okundu), isabet (okunan kelimelerin yüzde kaçı doğru), F1.
 * Sonuç ocr-samples/report.tsv'ye yazılır. ocr-samples/baseline.tsv (önceki sürüm) varsa karşılaştırılır:
 * ortalama F1 2 puandan fazla düşerse ya da bir görüntü 15 puandan fazla kötüleşirse test başarısız olur.
 *
 * Telefondan farkı: "Tüm ekran"da telefon önce ML Kit ile baloncuk kutularını bulur (bilgisayarda yok);
 * burada sayfa bir bütün olarak okunur (telefondaki yedek yol). Okuma motoru, model ve temizleme aynıdır.
 *
 * Çalıştırma: gradlew testReleaseUnitTest -Psamples=1   (yeni karşılaştırma noktası: -Psamples=baseline)
 */
class SamplesTest {
    private val mode = System.getProperty("puzyr.samples").orEmpty()
    private val root = File(System.getProperty("puzyr.root") ?: "..")
    private val dir = File(root, "ocr-samples")
    private val psm = System.getProperty("puzyr.psm")?.toIntOrNull() ?: 3

    private val whitelist = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя" +
        "0123456789.,!?…-–—«»\"'():;* "

    data class Score(val name: String, val recall: Double, val precision: Double, val words: Int) {
        val f1 get() = if (recall + precision == 0.0) 0.0 else 2 * recall * precision / (recall + precision)
    }

    @Test fun samples() {
        assumeTrue("ekran görüntüsü testi istenmedi (-Psamples=1)", mode.isNotBlank())
        assumeTrue("ocr-samples bulunamadı: $dir", File(dir, "transcripts.txt").exists())

        val truth = parseTranscripts(File(dir, "transcripts.txt").readText())
        val files = mapFiles(truth.keys.toList())
        println("Görüntü: ${files.size} / transcript: ${truth.size}")

        val tessdata = File(root, "app/src/main/assets/tessdata").absolutePath
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 6)
        val pool = Executors.newFixedThreadPool(threads)
        val local = ThreadLocal.withInitial {
            Tesseract().apply {
                setDatapath(tessdata); setLanguage("rus")
                setOcrEngineMode(1) // LSTM
                setPageSegMode(psm) // 3: otomatik düzen (telefonda tüm ekran yedek yolu)
                setVariable("tessedit_char_whitelist", whitelist)
                setVariable("preserve_interword_spaces", "1")
            }
        }
        val started = System.currentTimeMillis()
        val scores = files.map { (name, file) ->
            pool.submit<Score> {
                val raw = local.get().doOCR(prepare(ImageIO.read(file) ?: error("okunamadı: $file")))
                val read = TextCleaner.clean(raw)
                // incelemek için: ham okuma + temizlenmiş metin
                File(dir, "out").apply { mkdirs() }.resolve("$name.txt").writeText("$raw\n----- temiz -----\n$read\n")
                score(name, truth.getValue(name), read)
            }
        }.map { it.get() }
        pool.shutdown()

        val mean = scores.map { it.f1 }.average()
        val report = buildString {
            append("görüntü\tbulma\tisabet\tf1\tkelime\n")
            scores.forEach { append("${it.name}\t${pct(it.recall)}\t${pct(it.precision)}\t${pct(it.f1)}\t${it.words}\n") }
            append("ORTALAMA\t${pct(scores.map { it.recall }.average())}\t${pct(scores.map { it.precision }.average())}\t${pct(mean)}\t${scores.sumOf { it.words }}\n")
        }
        File(dir, "report.tsv").writeText(report)
        println(report)
        println("Süre: ${(System.currentTimeMillis() - started) / 1000} sn, $threads iş parçacığı")

        val baseFile = File(dir, "baseline.tsv")
        if (mode == "baseline" || !baseFile.exists()) {
            baseFile.writeText(report)
            println("Karşılaştırma noktası kaydedildi: $baseFile")
            return
        }
        val base = baseFile.readLines().drop(1).associate { l -> l.split('\t').let { it[0] to it[3].toDouble() / 100 } }
        val baseMean = base["ORTALAMA"] ?: 0.0
        val worse = scores.filter { s -> base[s.name]?.let { s.f1 < it - 0.15 } == true }
        val better = scores.filter { s -> base[s.name]?.let { s.f1 > it + 0.05 } == true }
        println("Önceki ortalama F1 ${pct(baseMean)} → şimdi ${pct(mean)}")
        better.forEach { println("  iyileşti: ${it.name} ${pct(base.getValue(it.name))} → ${pct(it.f1)}") }
        worse.forEach { println("  KÖTÜLEŞTİ: ${it.name} ${pct(base.getValue(it.name))} → ${pct(it.f1)}") }
        if (mean < baseMean - 0.02 || worse.isNotEmpty()) {
            fail("Okuma kalitesi düştü: ortalama ${pct(baseMean)} → ${pct(mean)}, kötüleşen ${worse.size} görüntü")
        }
    }

    private fun pct(d: Double) = "%.1f".format(java.util.Locale.ROOT, d * 100)

    /** "### ad" başlıklı bölümler. */
    private fun parseTranscripts(text: String): Map<String, String> {
        val m = linkedMapOf<String, String>()
        var name: String? = null
        val sb = StringBuilder()
        for (line in text.lines()) {
            if (line.startsWith("### ")) {
                name?.let { m[it] = sb.toString().trim() }
                name = line.removePrefix("### ").trim(); sb.clear()
            } else sb.append(line).append('\n')
        }
        name?.let { m[it] = sb.toString().trim() }
        return m
    }

    /**
     * webp-N → real/N.webp. Zaman damgalı adlar ("19.39.29 (1)") asıl dosya adlarıdır;
     * sample-NN.jpeg bu adların ".jpeg" ekli sıralamasıyla numaralandı ("19.39.29 (1).jpeg" < "19.39.29.jpeg").
     */
    private fun mapFiles(names: List<String>): List<Pair<String, File>> {
        val real = File(dir, "real")
        val webp = names.filter { it.startsWith("webp-") }.map { it to File(real, it.removePrefix("webp-") + ".webp") }
        val jpeg = names.filterNot { it.startsWith("webp-") }.sortedBy { "$it.jpeg" }
            .mapIndexed { i, n -> n to File(real, "sample-%02d.jpeg".format(i + 1)) }
        return (webp + jpeg).filter { it.second.exists() }
    }

    /** Telefondaki Ocr.prepare ile aynı: gri ton, kısa kenar küçükse büyüt, koyu zeminse ters çevir. */
    private fun prepare(src: BufferedImage): BufferedImage {
        val short = minOf(src.width, src.height)
        val scale = when { short < 300 -> 3.0; short < 900 -> 2.0; else -> 1.0 }
        val w = (src.width * scale).toInt(); val h = (src.height * scale).toInt()
        val gray = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        gray.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(src, 0, 0, w, h, null); dispose()
        }
        if (isDark(src)) {
            val r = gray.raster
            for (y in 0 until h) for (x in 0 until w) r.setSample(x, y, 0, 255 - r.getSample(x, y, 0))
        }
        return gray
    }

    private fun isDark(b: BufferedImage): Boolean {
        val small = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
        small.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            // telefondaki Ocr.isDark gibi sadece orta bölge (%20–%80)
            val x = b.width / 5; val y = b.height / 5
            drawImage(b, 0, 0, 32, 32, x, y, b.width - x, b.height - y, null); dispose()
        }
        var sum = 0L
        for (y in 0 until 32) for (x in 0 until 32) {
            val c = small.getRGB(x, y)
            sum += ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }
        return sum / 1024 < 100
    }

    companion object {
        /** Karşılaştırma için: büyük harf, ё→е, kelime içi tire (satır sonu dahil) birleşir, 2+ harfli kelimeler. */
        fun tokens(s: String): List<String> {
            val t = Regex("(\\p{L})[-‐–]\\s*(\\p{L})").replace(s.uppercase().replace('Ё', 'Е')) { it.groupValues[1] + it.groupValues[2] }
            return Regex("[\\p{L}\\d]+").findAll(t).map { it.value }.filter { it.length >= 2 }.toList()
        }

        fun score(name: String, truth: String, read: String): Score {
            val want = tokens(truth); val got = tokens(read)
            val bag = got.groupingBy { it }.eachCount().toMutableMap()
            var hit = 0
            for (w in want) { val n = bag[w] ?: 0; if (n > 0) { hit++; bag[w] = n - 1 } }
            return Score(
                name,
                if (want.isEmpty()) 1.0 else hit.toDouble() / want.size,
                if (got.isEmpty()) 0.0 else hit.toDouble() / got.size,
                want.size,
            )
        }
    }
}
