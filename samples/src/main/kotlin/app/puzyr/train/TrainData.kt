package app.puzyr.train

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.awt.image.ConvolveOp
import java.awt.image.Kernel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/**
 * Tesseract ince ayarı için eğitim verisi (satır görüntüsü + doğru metin).
 *
 * Metin: uygulamanın sözlüğündeki (assets/dict/forms.tsv) kelime biçimlerinden rastgele, sık kelimeler daha sık;
 * cümle anlamlı değil ama harf dizileri gerçek Rusça. Telifli metin yok. ocr-samples/ HİÇ kullanılmaz (ölçüm seti).
 * Görüntü: OFL yazı tipleriyle (ocr-train/fonts/, depoya girmez) çizilir; çizgi roman baloncuğu gibi çoğunlukla
 * BÜYÜK harf, küçük boyda çizilip telefondaki gibi büyütülür; sıkıştırma, eğim, bulanıklık, kalınlık, gürültü, JPEG.
 *
 * Çıktı (tesstrain biçimi): <ad>.png + <ad>.gt.txt + <ad>.box (WordStr satır kutusu; tesstrain'in
 * generate_line_box.py'sinin yaptığını yapar, Python gerekmez).
 *
 *   gen   <dict klasörü> <fonts klasörü> <çıktı> <satır sayısı> [tohum]
 *   boxes <klasör>      → .png + .gt.txt çiftlerine .box yazar (telefonda toplanan gerçek örnekler için)
 */
fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "gen" -> {
            val n = args.getOrNull(4)?.toInt() ?: 4000
            val seed = args.getOrNull(5)?.toLong() ?: 42L
            TrainData(File(args[1]), File(args[2]), Random(seed)).generate(File(args[3]), n)
        }
        "boxes" -> println("kutu yazıldı: ${TrainData.boxDir(File(args[1]))}")
        else -> error("kullanım: gen <dict> <fonts> <çıktı> <sayı> [tohum] | boxes <klasör>")
    }
}

class TrainData(dictDir: File, fontDir: File, private val rnd: Random) {
    /** Yazı tipi + payı: çizgi roman tipleri ağırlıklı, klavye tipleri az (model eskisini unutmasın). */
    private class F(val name: String, val font: Font, val weight: Double)

    private val fonts: List<F>
    private val byRank: Array<List<String>>

    init {
        // Klavye ve el yazısı (script) tipleri az: sayfalardaki harfler düzgün çizgi roman harfi
        val light = listOf("PT_Sans", "Rubik", "BadScript", "Caveat", "AmaticSC")
        fonts = fontDir.listFiles { f -> f.extension.lowercase() in setOf("ttf", "otf") }.orEmpty().sortedBy { it.name }
            .map { f -> F(f.nameWithoutExtension, Font.createFont(Font.TRUETYPE_FONT, f), if (light.any { f.name.startsWith(it) }) 0.35 else 1.0) }
            .filter { it.font.canDisplayUpTo(ALPHABET) == -1 || run { println("Kiril eksik, atlandı: ${it.name}"); false } }
        require(fonts.isNotEmpty()) { "yazı tipi yok: $fontDir" }

        // biçim → sözlükteki ilk lemma sırası (lemmas.tsv sıklık sırasında). Sıra başına biçim listesi.
        val m = HashMap<Int, MutableList<String>>()
        File(dictDir, "forms.tsv").forEachLine { l ->
            val tab = l.indexOf('\t'); if (tab <= 0) return@forEachLine
            val w = l.substring(0, tab)
            if (!WORD.matches(w)) return@forEachLine
            val rank = l.substring(tab + 1).split('|').minOf { it.substringBefore(',').toIntOrNull() ?: Int.MAX_VALUE }
            if (rank < MAX_RANK) m.getOrPut(rank) { mutableListOf() }.add(w)
        }
        byRank = Array(MAX_RANK) { m[it] ?: emptyList() }
        println("Yazı tipi: ${fonts.size} (${fonts.joinToString { it.name }}), kelime biçimi: ${m.values.sumOf { it.size }}")
    }

    /** Sık kelime daha olası: sıra log-düzgün dağılımdan (Zipf'e yakın). */
    private fun word(): String {
        while (true) {
            val r = (exp(rnd.nextDouble() * ln(MAX_RANK.toDouble())) - 1).toInt()
            val list = byRank[r]
            if (list.isNotEmpty()) return list[rnd.nextInt(list.size)]
        }
    }

    /** Baloncuk satırı gibi: 1-5 kelime, noktalama, bazen sayı, tırnak, satır sonu tiresi. */
    fun line(): String {
        val n = listOf(1, 2, 2, 3, 3, 3, 4, 4, 5).random(rnd)
        val words = MutableList(n) { word() }
        if (rnd.nextDouble() < 0.06) words.add(rnd.nextInt(words.size + 1), rnd.nextInt(1, 4000).toString())
        val sb = StringBuilder()
        if (rnd.nextDouble() < 0.05) sb.append("...")
        for ((i, w) in words.withIndex()) {
            if (i > 0) sb.append(if (rnd.nextDouble() < 0.05) listOf(" - ", " — ", "-").random(rnd) else " ")
            sb.append(w)
            if (i < words.size - 1 && rnd.nextDouble() < 0.12) sb.append(listOf(",", ",", "...", "!", "?", ":", ";").random(rnd))
        }
        var s = sb.toString()
        when {
            rnd.nextDouble() < 0.10 -> { // satır sonunda bölünmüş kelime: "СОПРО-"
                val last = s.substringAfterLast(' ')
                if (last.length >= 5) s = s.dropLast(last.length) + last.take(rnd.nextInt(2, last.length - 2)) + "-"
            }
            rnd.nextDouble() < 0.7 -> s += listOf(".", "!", "?", "?!", "...", "!!", "!?", ",").random(rnd)
        }
        if (rnd.nextDouble() < 0.05) s = if (rnd.nextBoolean()) "«$s»" else "\"$s\""
        if (rnd.nextDouble() < 0.03) s = "($s)"
        return when {
            rnd.nextDouble() < 0.80 -> s.uppercase()
            rnd.nextDouble() < 0.5 -> s.replaceFirstChar { it.uppercase() }
            else -> s
        }
    }

    fun generate(out: File, count: Int) {
        out.mkdirs()
        val total = fonts.sumOf { it.weight }
        repeat(count) { i ->
            var x = rnd.nextDouble() * total
            val f = fonts.firstOrNull { x -= it.weight; x <= 0 } ?: fonts.last()
            val text = line()
            val img = render(text, f.font) ?: return@repeat
            val base = "%s_%05d".format(f.name.replace(Regex("[^A-Za-z0-9_-]"), ""), i)
            ImageIO.write(img, "png", File(out, "$base.png"))
            File(out, "$base.gt.txt").writeText(text + "\n")
            writeBox(File(out, "$base.box"), text, img.width, img.height)
            if ((i + 1) % 500 == 0) println("${i + 1} / $count")
        }
        println("Bitti: $out")
    }

    /** Küçük boyda çiz (ekrandaki gibi), boz, sonra telefondaki gibi büyüt. */
    private fun render(text: String, font: Font): BufferedImage? {
        val px = rnd.nextDouble(13.0, 30.0)
        val attrs = mapOf(TextAttribute.SIZE to px.toFloat(), TextAttribute.TRACKING to rnd.nextDouble(-0.02, 0.08).toFloat())
        val frc = FontRenderContext(null, true, true)
        val layout = TextLayout(text, font.deriveFont(attrs), frc)
        val tx = AffineTransform()
        tx.rotate(Math.toRadians(rnd.nextDouble(-1.5, 1.5)))
        tx.shear(rnd.nextDouble(-0.12, 0.08), 0.0)
        // dar el yazısı (çizgi roman harfleri çoğunlukla sıkışık)
        tx.scale(if (rnd.nextDouble() < 0.5) rnd.nextDouble(0.72, 0.95) else rnd.nextDouble(0.95, 1.1), 1.0)
        val shape = tx.createTransformedShape(layout.getOutline(null))
        val b = shape.bounds2D
        val pad = (px * rnd.nextDouble(0.3, 0.8)).toInt() + 2
        val w = (b.width + 2 * pad).toInt(); val h = (b.height + 2 * pad).toInt()
        if (w < 8 || h < 8 || w > 4000) return null

        val bg = if (rnd.nextDouble() < 0.8) 255 else rnd.nextInt(215, 255)
        val ink = rnd.nextInt(0, 70)
        var img = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        img.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            color = Color(bg, bg, bg); fillRect(0, 0, w, h)
            translate(pad - b.x, pad - b.y)
            color = Color(ink, ink, ink); fill(shape)
            if (rnd.nextDouble() < 0.35) { // kalın kalem
                stroke = BasicStroke(rnd.nextDouble(0.3, px / 14).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                draw(shape)
            }
            dispose()
        }
        if (rnd.nextDouble() < 0.3) img = blur(img, rnd.nextDouble(0.3, 0.8))
        if (rnd.nextDouble() < 0.3) noise(img, rnd.nextInt(3, 10))
        if (rnd.nextDouble() < 0.4) img = jpeg(img, rnd.nextDouble(0.5, 0.95).toFloat())
        // telefondaki Ocr.prepare: en az 2x büyütme, çift doğrusal
        val k = listOf(2.0, 2.0, 2.0, 2.0, 2.5, 3.0).random(rnd)
        val big = BufferedImage((w * k).toInt(), (h * k).toInt(), BufferedImage.TYPE_BYTE_GRAY)
        big.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(img, 0, 0, big.width, big.height, null); dispose()
        }
        return big
    }

    private fun blur(img: BufferedImage, sigma: Double): BufferedImage {
        val r = 1
        val k = FloatArray(9); var s = 0f
        for (y in -r..r) for (x in -r..r) { val v = exp(-(x * x + y * y) / (2 * sigma * sigma)).toFloat(); k[(y + r) * 3 + x + r] = v; s += v }
        for (i in k.indices) k[i] /= s
        // kenarı beyaz tutmak için ConvolveOp EDGE_NO_OP
        return ConvolveOp(Kernel(3, 3, k), ConvolveOp.EDGE_NO_OP, null).filter(img, null)
    }

    private fun noise(img: BufferedImage, amp: Int) {
        val r = img.raster
        for (y in 0 until img.height) for (x in 0 until img.width)
            r.setSample(x, y, 0, (r.getSample(x, y, 0) + rnd.nextInt(-amp, amp + 1)).coerceIn(0, 255))
    }

    private fun jpeg(img: BufferedImage, q: Float): BufferedImage {
        val w = ImageIO.getImageWritersByFormatName("jpeg").next()
        val bos = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(bos).use { ios ->
            w.output = ios
            val p = w.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = q }
            w.write(null, IIOImage(img, null, null), p)
        }
        w.dispose()
        val back = ImageIO.read(ByteArrayInputStream(bos.toByteArray()))
        val g = BufferedImage(back.width, back.height, BufferedImage.TYPE_BYTE_GRAY)
        g.createGraphics().apply { drawImage(back, 0, 0, null); dispose() }
        return g
    }

    companion object {
        const val MAX_RANK = 40000
        val WORD = Regex("[а-я]+(-[а-я]+)?")
        const val ALPHABET = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя0123456789.,!?-«»"

        /**
         * tesstrain'in generate_line_box.py'si: satırdaki her karakter için tüm satırı kaplayan kutu (WordStr biçimi).
         * Kutu koordinatları sol-alt köşeden.
         */
        fun writeBox(f: File, text: String, w: Int, h: Int) {
            val sb = StringBuilder("WordStr 0 0 $w $h 0 #").append(text).append('\n')
            sb.append("\t 0 0 $w $h 0\n")
            f.writeText(sb.toString())
        }

        /** Klasördeki her .png + .gt.txt çifti için .box. */
        fun boxDir(dir: File): Int {
            var n = 0
            dir.listFiles { f -> f.name.endsWith(".gt.txt") }.orEmpty().forEach { gt ->
                val png = File(dir, gt.name.removeSuffix(".gt.txt") + ".png")
                val img = if (png.exists()) ImageIO.read(png) else null
                if (img != null) { writeBox(File(dir, png.nameWithoutExtension + ".box"), gt.readText().trim(), img.width, img.height); n++ }
            }
            return n
        }
    }
}
