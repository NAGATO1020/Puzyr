package app.puzyr

import app.puzyr.train.TrainData
import net.sourceforge.tess4j.ITessAPI.TessPageIteratorLevel
import net.sourceforge.tess4j.Tesseract
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

/**
 * Gerçek ekran görüntülerinden Tesseract eğitim satırları (.png + .gt.txt + .box). Sadece Split'te "train" olan
 * sayfalar kullanılır; "test" sayfaları ölçüme ayrılmıştır ve buraya hiç girmez.
 *
 * transcripts.txt sayfa düzeyinde, satıra hizalı değil. Bu yüzden: sayfa telefondaki gibi hazırlanır (gri, en az 2x),
 * mevcut model PSM 11 ile satır kutularını ve okumasını verir; okunan satır, sayfanın doğru metninde bulanık aranır
 * (düzenleme mesafesi, alt dizi eşleme), kelime sınırına genişletilir. Eşleşme zayıfsa satır atılır.
 * Çıktı telifli sayfa parçası: sadece bilgisayarda (ocr-train/ gitignore), asla commit edilmez.
 *
 *   gradlew :samples:test --tests app.puzyr.RealLinesTest -Preallines=ocr-train/data/pages
 */
class RealLinesTest {
    private val out = System.getProperty("puzyr.reallines").orEmpty()
    private val root = File(System.getProperty("puzyr.root") ?: "..")
    private val dir = File(root, "ocr-samples")

    /** Eğitim metninde izin verilen karakterler (modelin karakter seti + uygulamanın listesi). */
    private val allowed = (('А'..'я').joinToString("") + "Ёё0123456789.,!?-–—«»\"'():;* ").toSet()

    @Test fun extract() {
        assumeTrue("gerçek satır çıkarma istenmedi (-Preallines=<klasör>)", out.isNotBlank())
        val s = SamplesTest()
        val truth = s.parseTranscripts(File(dir, "transcripts.txt").readText())
        val parts = Split.load(dir, truth.keys)
        val pages = s.mapFiles(truth.keys.toList()).filter { parts[it.first] == Split.TRAIN }
        val dest = File(out).let { if (it.isAbsolute) it else File(root, out) }
        dest.deleteRecursively(); dest.mkdirs()

        val t = Tesseract().apply {
            setDatapath(File(root, "app/src/main/assets/tessdata").absolutePath); setLanguage("rus")
            setOcrEngineMode(1); setPageSegMode(11)
            setVariable("tessedit_char_whitelist", "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя0123456789.,!?…-–—«»\"'():;* ")
        }
        var kept = 0; var dropped = 0
        val log = StringBuilder("sayfa\tsatır\tokunan\tdoğru\tmesafe\tdurum\n")
        for ((name, file) in pages) {
            val img = s.prepare(ImageIO.read(file), SamplesTest.APP)
            val text = truth.getValue(name)
            val norm = norm(text)
            var i = 0
            for (w in t.getWords(img, TessPageIteratorLevel.RIL_TEXTLINE)) {
                val read = norm(w.text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim())
                if (read.count { it.isLetter() } < 2) continue
                val m = match(read, norm, text)
                // En az 4 harf: kısa parçalar ("НО", "АЛ") modele çizimdeki lekeleri kısa kelime diye okumayı öğretiyor (deneme 3)
                val ok = m != null && m.second <= maxOf(1, (m.first.length * 0.25).toInt()) &&
                    m.first.count { it.isLetter() } >= 4 && m.first.all { it in allowed }
                log.append("$name\t$i\t$read\t${m?.first.orEmpty()}\t${m?.second ?: -1}\t${if (ok) "+" else "-"}\n")
                if (!ok) { dropped++; i++; continue }
                val r = w.boundingBox
                val pad = 6
                val l = maxOf(0, r.x - pad); val tp = maxOf(0, r.y - pad)
                val rr = minOf(img.width, r.x + r.width + pad); val b = minOf(img.height, r.y + r.height + pad)
                val crop = img.getSubimage(l, tp, rr - l, b - tp)
                val base = "page_" + name.replace(Regex("[^A-Za-z0-9]+"), "_") + "_%03d".format(i)
                ImageIO.write(crop, "png", File(dest, "$base.png"))
                File(dest, "$base.gt.txt").writeText(m!!.first + "\n")
                TrainData.writeBox(File(dest, "$base.box"), m.first, crop.width, crop.height)
                kept++; i++
            }
        }
        File(dest, "lines.tsv").writeText(log.toString())
        println("Gerçek sayfalar (eğitim): ${pages.size}, satır: $kept alındı, $dropped atıldı (zayıf eşleşme). Ayrıntı: $dest/lines.tsv")
    }

    /** Karşılaştırma biçimi: büyük harf, ё→е; uzunluk korunur (indeksler asıl metinle aynı kalır). */
    private fun norm(s: String) = s.uppercase().replace('Ё', 'Е')

    /**
     * Okunan satırı [t]'de (normalleştirilmiş doğru metin) alt dizi olarak arar (Sellers): başlangıç/bitiş serbest.
     * Bulunan aralık kelime sınırına genişletilir (tirede durur: "НА-" / "ДЕЖДЕ"). Dönüş: (asıl metinden parça, mesafe).
     */
    private fun match(read: String, t: String, orig: String): Pair<String, Int>? {
        // Satır sonu tiresi: transcript kelimeyi birleşik yazıyor ("ОБРАЩАТЬСЯ"), resimde "ОБРАЩАТЬ-". Tiresiz ara, sonra ekle.
        val hy = read.endsWith("-")
        val p = if (hy) read.dropLast(1).trimEnd() else read
        val m = p.length; val n = t.length
        if (m == 0 || n == 0) return null
        val d = Array(m + 1) { IntArray(n + 1) }
        for (i in 1..m) d[i][0] = i
        for (i in 1..m) for (j in 1..n) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (p[i - 1] == t[j - 1]) 0 else 1)
        }
        var end = (1..n).minByOrNull { d[m][it] } ?: return null
        // geriye izle: başlangıç
        var i = m; var j = end
        while (i > 0 && j > 0) {
            val c = d[i][j]
            j = when {
                c == d[i - 1][j - 1] + (if (p[i - 1] == t[j - 1]) 0 else 1) -> { i--; j - 1 }
                c == d[i - 1][j] + 1 -> { i--; j }
                else -> j - 1
            }
        }
        // Kelime sınırına genişlet, ama en çok 2 harf (OCR'ın kenarda kaçırdığı harf). Daha uzunsa:
        // başta → kelimenin ortası (bölünmüş kelimenin devamı ya da kısmi okuma), satırı at;
        // sonda → tireli satır değilse okuma eksik, satırı at.
        var start = j
        var s2 = start
        while (s2 > 0 && t[s2 - 1] != ' ' && t[s2 - 1] != '-') s2--
        if (start - s2 > 2) return null // kelimenin ortasından başlıyor: emin değiliz
        start = s2
        var e2 = end
        while (e2 < n && t[e2] != ' ' && t[e2 - 1] != '-') e2++
        if (!hy) { if (e2 - end > 2) return null; end = e2 }
        var piece = orig.substring(start, end).trim()
        if (hy) piece = piece.trimEnd('-') + "-"
        return piece to dist(read, norm(piece))
    }

    private fun dist(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }
}
