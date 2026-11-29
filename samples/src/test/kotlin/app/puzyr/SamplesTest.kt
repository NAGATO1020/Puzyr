package app.puzyr

import app.puzyr.dict.Dictionary
import app.puzyr.ocr.PageText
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
 * modeli + aynı karakter listesi + aynı görüntü hazırlığı + aynı temizleme/eleme/düzeltme koduyla (PageText,
 * TextCleaner, Dictionary) okunur, ocr-samples/transcripts.txt ile kelime kelime karşılaştırılır.
 *
 * Ölçüler: bulma (doğru kelimelerin yüzde kaçı okundu), isabet (okunan kelimelerin yüzde kaçı doğru), F1.
 * Sonuç ocr-samples/report.tsv. ocr-samples/baseline.tsv (önceki sürüm) varsa karşılaştırılır:
 * ortalama F1 2 puandan fazla düşerse ya da bir görüntü 15 puandan fazla kötüleşirse test başarısız olur.
 *
 * Telefondan farkı: "Tüm ekran"da telefon önce ML Kit ile baloncuk kutularını bulur (bilgisayarda yok);
 * burada sayfa bir bütün olarak okunur (telefondaki Ocr.read(fullScreen = true) yolu, aynı ayarlarla).
 *
 * gradlew :samples:test -Psamples=1         → uygulamanın ayarlarıyla test + karşılaştırma
 * gradlew :samples:test -Psamples=baseline  → sonucu yeni karşılaştırma noktası yap
 * gradlew :samples:test -Psamples=explore   → farklı ayarları yan yana dene (ocr-samples/explore.tsv)
 */
class SamplesTest {
    private val mode = System.getProperty("puzyr.samples").orEmpty()
    private val root = File(System.getProperty("puzyr.root") ?: "..")
    private val dir = File(root, "ocr-samples")
    /** -Ptessdata=<klasör>: başka bir rus.traineddata ile ölç (eğitilmiş model). Boşsa uygulamanınki. */
    private val model = System.getProperty("puzyr.tessdata").orEmpty().let { if (it.isBlank()) null else File(it).let { f -> if (f.isAbsolute) f else File(root, it) } }
    /** -Psplit=test: sadece ölçüm sayfaları (Split, ocr-samples/split.tsv); eğitimde kullanılan sayfalar ölçülmez. */
    private val split = System.getProperty("puzyr.split").orEmpty()
    private val tag = (if (model == null) "" else "-model") + (if (split.isBlank()) "" else "-$split")

    private val whitelist = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхcчшщъыьэюя".replace('c', 'ц') +
        "0123456789.,!?…-–—«»\"'():;* "

    /** Okuma ayarları. [APP] telefondaki Ocr.read(fullScreen = true) ile aynı olmalı. */
    data class Cfg(
        val name: String,
        val psm: Int = 3,
        val trim: Boolean = false,      // kenardaki siyah bantları kırp
        val upscale: Double = 0.0,      // 0: telefondaki kural (kısa kenar <300 → 3x, <900 → 2x); aksi halde bu kat
        val minScale: Double = 1.0,     // telefondaki kurala alt sınır (Ocr.FULL_MIN_SCALE)
        val binarize: Boolean = false,  // Otsu ile siyah-beyaz
        val filter: Boolean = false,    // sözlükte karşılığı olmayan satırları at
        val correct: Boolean = false,   // tek harf karışıklığını sözlükle düzelt
        // İki aşama (telefondaki TextFinder gibi): önce [psm] ile sadece kelimelerin YERİ bulunur, yakınlar
        // baloncuk olarak gruplanır (PageText.group), her baloncuk ayrı okunur (PSM 6 + Ocr.cleanBlock + isRussian).
        val balloons: Boolean = false,
        val level: Int = 3,             // yer bulma: 3 kelime, 2 satır kutuları
    )

    companion object {
        /** Telefondaki tüm ekran okuma ayarları (Ocr.FULL_* ile aynı tutulur). */
        val APP = Cfg("uygulama", psm = 11, minScale = 2.0, filter = true, correct = true)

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

    data class Score(val name: String, val recall: Double, val precision: Double, val words: Int) {
        val f1 get() = if (recall + precision == 0.0) 0.0 else 2 * recall * precision / (recall + precision)
    }

    private val known: (String) -> Boolean = { Dictionary.lookup(it).isNotEmpty() }

    @Test fun samples() {
        assumeTrue("ekran görüntüsü testi istenmedi (-Psamples=1)", mode.isNotBlank())
        assumeTrue("ocr-samples bulunamadı: $dir", File(dir, "transcripts.txt").exists())
        Dictionary.loadFrom(File(root, "app/src/main/assets/dict"))

        val truth = parseTranscripts(File(dir, "transcripts.txt").readText())
        val parts = Split.load(dir, truth.keys)
        val files = mapFiles(truth.keys.toList()).filter { split.isBlank() || parts[it.first] == split }
        println("Görüntü: ${files.size} / transcript: ${truth.size}")

        if (mode == "explore") { explore(files, truth); return }

        model?.let { println("Model: $it (rapor report$tag.tsv; baseline değişmez)") }
        val started = System.currentTimeMillis()
        val scores = run(APP, files, truth, save = true)
        val mean = scores.map { it.f1 }.average()
        val report = buildString {
            append("görüntü\tbulma\tisabet\tf1\tkelime\n")
            scores.forEach { append("${it.name}\t${pct(it.recall)}\t${pct(it.precision)}\t${pct(it.f1)}\t${it.words}\n") }
            append("ORTALAMA\t${pct(scores.map { it.recall }.average())}\t${pct(scores.map { it.precision }.average())}\t${pct(mean)}\t${scores.sumOf { it.words }}\n")
        }
        File(dir, "report$tag.tsv").writeText(report)
        println(report)
        println("Süre: ${(System.currentTimeMillis() - started) / 1000} sn")

        val baseFile = File(dir, "baseline.tsv")
        if (model == null && split.isBlank() && (mode == "baseline" || !baseFile.exists())) {
            baseFile.writeText(report)
            println("Karşılaştırma noktası kaydedildi: $baseFile")
            return
        }
        val base = baseFile.readLines().drop(1).associate { l -> l.split('\t').let { it[0] to it[3].toDouble() / 100 } }
        // Sadece iki ölçümde de olan sayfalar karşılaştırılır (yeni eklenen sayfalar / bölme ortalamayı kaydırmasın)
        val common = scores.filter { it.name in base }
        val baseMean = common.map { base.getValue(it.name) }.average()
        val nowMean = common.map { it.f1 }.average()
        val worse = scores.filter { s -> base[s.name]?.let { s.f1 < it - 0.15 } == true }
        val better = scores.filter { s -> base[s.name]?.let { s.f1 > it + 0.05 } == true }
        println("Önceki ortalama F1 ${pct(baseMean)} → şimdi ${pct(nowMean)} (ortak ${common.size} sayfa; yeni sayfalar dahil tüm ortalama ${pct(mean)})")
        better.forEach { println("  iyileşti: ${it.name} ${pct(base.getValue(it.name))} → ${pct(it.f1)}") }
        worse.forEach { println("  KÖTÜLEŞTİ: ${it.name} ${pct(base.getValue(it.name))} → ${pct(it.f1)}") }
        if (nowMean < baseMean - 0.02 || worse.isNotEmpty()) {
            fail("Okuma kalitesi düştü: ortalama ${pct(baseMean)} → ${pct(nowMean)}, kötüleşen ${worse.size} görüntü")
        }
    }

    /** Ayar denemeleri: her biri bütün görüntülerde; sonuç tablosu explore.tsv. */
    private fun explore(files: List<Pair<String, File>>, truth: Map<String, String>) {
        // 1. tur (psm 3/11/12, kırpma, büyütme, siyah-beyaz) sonuçları docs/tasarim.md'de; burada 2. tur
        // 3. tur: iki aşama (baloncuklara ayırıp ayrı okuma)
        val cfgs = listOf(
            APP,
            Cfg("baloncuk psm11 kelime", 11, minScale = 2.0, balloons = true),
            Cfg("baloncuk psm11 satır", 11, minScale = 2.0, balloons = true, level = 2),
            Cfg("baloncuk psm3 kelime", 3, minScale = 2.0, balloons = true),
            Cfg("baloncuk psm12 kelime", 12, minScale = 2.0, balloons = true),
        )
        val sb = StringBuilder("ayar\tbulma\tisabet\tf1\tboş sayfa\tsn\n")
        for (c in cfgs) {
            val t0 = System.currentTimeMillis()
            val s = run(c, files, truth, save = false)
            val line = "${c.name}\t${pct(s.map { it.recall }.average())}\t${pct(s.map { it.precision }.average())}\t" +
                "${pct(s.map { it.f1 }.average())}\t${s.count { it.recall == 0.0 }}\t${(System.currentTimeMillis() - t0) / 1000}"
            println(line); sb.append(line).append('\n')
            File(dir, "explore.tsv").writeText(sb.toString())
        }
    }

    private fun run(c: Cfg, files: List<Pair<String, File>>, truth: Map<String, String>, save: Boolean): List<Score> {
        val tessdata = (model ?: File(root, "app/src/main/assets/tessdata")).absolutePath
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 6)
        val pool = Executors.newFixedThreadPool(threads)
        val local = ThreadLocal.withInitial {
            Tesseract().apply {
                setDatapath(tessdata); setLanguage("rus")
                setOcrEngineMode(1) // LSTM
                setVariable("tessedit_char_whitelist", whitelist)
                setVariable("preserve_interword_spaces", "1")
            }
        }
        val out = files.map { (name, file) ->
            pool.submit<Score> {
                val t = local.get(); t.setPageSegMode(c.psm)
                val src = ImageIO.read(file) ?: error("okunamadı: $file")
                val (raw, read) = if (c.balloons) balloons(t, src, c) else t.doOCR(prepare(src, c)).let { it to post(it, c) }
                if (save) File(dir, "out$tag").apply { mkdirs() }.resolve("$name.txt").writeText("$raw\n----- sonuç -----\n$read\n")
                score(name, truth.getValue(name), read)
            }
        }.map { it.get() }
        pool.shutdown()
        return out
    }

    /**
     * İki aşamalı okuma. Dönüş: (ham, sonuç). Ham: baloncuk kutuları ve her birinin ham okuması.
     * Telefonda yer bulmayı ML Kit yapıyor; burada Tesseract'ın kelime kutuları kullanılır, gerisi aynı kod.
     */
    private fun balloons(t: Tesseract, src: BufferedImage, c: Cfg): Pair<String, String> {
        val det = prepare(src, c)
        val k = det.width.toDouble() / src.width
        val words = t.getWords(det, c.level)
            .filter { w -> w.text.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' } }
            .map { w ->
                val r = w.boundingBox
                PageText.Box((r.x / k).toInt(), (r.y / k).toInt(), ((r.x + r.width) / k).toInt(), ((r.y + r.height) / k).toInt())
            }
            .filter { it.w > 4 && it.h > 4 }
        val groups = PageText.group(words)
        t.setPageSegMode(6) // telefondaki PSM_SINGLE_BLOCK
        val raw = StringBuilder(); val out = mutableListOf<String>()
        for (i in PageText.order(groups)) {
            val g = groups[i]
            val pad = maxOf(6, g.h / 12)
            val l = maxOf(0, g.l - pad); val tp = maxOf(0, g.t - pad)
            val r = minOf(src.width, g.r + pad); val b = minOf(src.height, g.b + pad)
            if (r - l < 12 || b - tp < 12) continue
            val text = t.doOCR(prepare(src.getSubimage(l, tp, r - l, b - tp), Cfg("blok")))
            val ru = PageText.correct(TextCleaner.clean(text), known) // Ocr.cleanBlock
            val ok = PageText.isRussian(ru, known)
            raw.append("[$l,$tp,$r,$b] ${if (ok) "+" else "-"}\n").append(text.trim()).append("\n\n")
            if (ok) out += ru
        }
        return raw.toString() to out.joinToString("\n")
    }

    /** Okuma sonrası: (satır eleme) → temizleme → (düzeltme). Telefondaki sırayla aynı. */
    private fun post(raw: String, c: Cfg): String {
        var s = raw
        if (c.filter) s = PageText.keepRussianLines(s, known)
        s = TextCleaner.clean(s)
        if (c.correct) s = PageText.correct(s, known)
        return s
    }

    private fun pct(d: Double) = "%.1f".format(java.util.Locale.ROOT, d * 100)

    /** "### ad" başlıklı bölümler. */
    fun parseTranscripts(text: String): Map<String, String> {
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
    fun mapFiles(names: List<String>): List<Pair<String, File>> {
        val real = File(dir, "real")
        val webp = names.filter { it.startsWith("webp-") }.map { it to File(real, it.removePrefix("webp-") + ".webp") }
        // Yeni sayfalar kendi adıyla durur ("12.10.06" → real/12.10.06.jpeg); eskiler sample-NN (sadece onlar arasında sıralı)
        val rest = names.filterNot { it.startsWith("webp-") }
        val direct = rest.map { it to File(real, "$it.jpeg") }.filter { it.second.exists() }
        val legacy = rest.filter { n -> direct.none { it.first == n } }.sortedBy { "$it.jpeg" }
            .mapIndexed { i, n -> n to File(real, "sample-%02d.jpeg".format(i + 1)) }
        return (webp + legacy + direct).filter { it.second.exists() }
    }

    /** Telefondaki Ocr.prepare ile aynı adımlar: gri ton, (kırp), büyüt, (siyah-beyaz), koyu zeminse ters çevir. */
    fun prepare(src: BufferedImage, c: Cfg): BufferedImage {
        var w = src.width; var h = src.height
        var lum = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val p = src.getRGB(x, y)
            lum[y * w + x] = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        if (c.trim) {
            val (l, t, r, b) = PageText.trimDark(lum, w, h).toList()
            val nw = r - l; val nh = b - t
            val cut = IntArray(nw * nh)
            for (y in 0 until nh) System.arraycopy(lum, (y + t) * w + l, cut, y * nw, nw)
            lum = cut; w = nw; h = nh
        }
        val short = minOf(w, h)
        val scale = if (c.upscale > 0) c.upscale else maxOf(c.minScale, when { short < 300 -> 3.0; short < 900 -> 2.0; else -> 1.0 })
        val dark = PageText.isDark(lum, w, h)
        var img = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        img.raster.setPixels(0, 0, w, h, lum)
        if (scale != 1.0) {
            val sw = (w * scale).toInt(); val sh = (h * scale).toInt()
            val big = BufferedImage(sw, sh, BufferedImage.TYPE_BYTE_GRAY)
            big.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                drawImage(img, 0, 0, sw, sh, null); dispose()
            }
            img = big; w = sw; h = sh
        }
        val r = img.raster
        val th = if (c.binarize) PageText.otsu(r.getPixels(0, 0, w, h, null as IntArray?)) else -1
        if (dark || th >= 0) for (y in 0 until h) for (x in 0 until w) {
            var v = r.getSample(x, y, 0)
            if (th >= 0) v = if (v > th) 255 else 0
            if (dark) v = 255 - v
            r.setSample(x, y, 0, v)
        }
        return img
    }
}
