package app.puzyr.ocr

/**
 * Okuma öncesi/sonrası saf yardımcılar (Android'e bağlı değil: telefon ve bilgisayardaki ekran görüntüsü testi
 * AYNI kodu kullanır). Görüntü burada parlaklık dizisi: lum[y * w + x] = 0 (siyah) … 255 (beyaz).
 */
object PageText {

    /**
     * Ekran görüntüsünün kenarlarındaki siyah bantları (durum çubuğu, sayfa dışı) bulur.
     * Dönüş: [sol, üst, sağ, alt) — kırpılacak dikdörtgen. Satır/sütunun %97'si koyuysa bant sayılır.
     */
    fun trimDark(lum: IntArray, w: Int, h: Int, dark: Int = 40, ratio: Double = 0.97): IntArray {
        fun rowDark(y: Int): Boolean { var n = 0; for (x in 0 until w) if (lum[y * w + x] < dark) n++; return n >= w * ratio }
        fun colDark(x: Int, t: Int, b: Int): Boolean { var n = 0; for (y in t until b) if (lum[y * w + x] < dark) n++; return n >= (b - t) * ratio }
        var t = 0; while (t < h - 1 && rowDark(t)) t++
        var b = h; while (b > t + 1 && rowDark(b - 1)) b--
        var l = 0; while (l < w - 1 && colDark(l, t, b)) l++
        var r = w; while (r > l + 1 && colDark(r - 1, t, b)) r--
        return intArrayOf(l, t, r, b)
    }

    /**
     * Koyu zemin üstüne açık yazı mı? Sadece ortadaki bölgeye (%20–%80) bakılır: ekran görüntülerinin üst/alt
     * siyah bantları beyaz sayfayı "koyu" göstermesin.
     */
    fun isDark(lum: IntArray, w: Int, h: Int): Boolean {
        val x0 = w / 5; val x1 = w - w / 5; val y0 = h / 5; val y1 = h - h / 5
        var sum = 0L; var n = 0
        val step = maxOf(1, minOf(x1 - x0, y1 - y0) / 64)
        var y = y0
        while (y < y1) { var x = x0; while (x < x1) { sum += lum[y * w + x]; n++; x += step }; y += step }
        return n > 0 && sum / n < 100
    }

    /** Otsu eşiği: siyah-beyaza çevirmek için en iyi ayırma parlaklığı. */
    fun otsu(lum: IntArray): Int {
        val hist = IntArray(256); lum.forEach { hist[it.coerceIn(0, 255)]++ }
        val total = lum.size.toDouble()
        var sum = 0.0; for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0.0; var best = 0.0; var th = 127
        for (i in 0..255) {
            wB += hist[i]; if (wB == 0.0) continue
            val wF = total - wB; if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB; val mF = (sum - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; th = i }
        }
        return th
    }

    /**
     * Tüm sayfa okumasında çizim/doku çöpünü atar: bir satırdaki kelimelerin en az yarısı sözlükte
     * (ya da 3+ harfli bilinen bir kelime) yoksa satır gider. [known] sözlük sorgusu.
     */
    fun keepRussianLines(raw: String, known: (String) -> Boolean): String =
        raw.lines().filter { line ->
            val words = TextCleaner.words(line)
            if (words.isEmpty()) return@filter line.isBlank()
            val k = words.count { it.length >= 2 && known(it) }
            k * 2 >= words.size || (words.size >= 4 && k * 3 >= words.size)
        }.joinToString("\n")

    /** Dikdörtgen [l, r) × [t, b) — android.graphics.Rect'in saf karşılığı. */
    data class Box(var l: Int, var t: Int, var r: Int, var b: Int) {
        val w get() = r - l
        val h get() = b - t
        fun union(o: Box) { l = minOf(l, o.l); t = minOf(t, o.t); r = maxOf(r, o.r); b = maxOf(b, o.b) }
    }

    /**
     * Satır/kelime kutularını baloncuklara birleştirir: alt alta ve yatayda örtüşen satırlar ya da aynı satırda
     * yakın kelimeler aynı grup. [maxLine]: satır yüksekliği üst sınırı (büyük başlıklar her şeyi yutmasın).
     */
    fun group(boxes: List<Box>, maxLine: Int = 80): List<Box> {
        val groups = boxes.map { it.copy() }.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            loop@ for (i in groups.indices) for (j in i + 1 until groups.size) {
                if (close(groups[i], groups[j], maxLine)) {
                    groups[i].union(groups[j]); groups.removeAt(j); changed = true; break@loop
                }
            }
        }
        return groups
    }

    private fun close(a: Box, b: Box, maxLine: Int): Boolean {
        val lineH = minOf(a.h, b.h).coerceAtLeast(1).coerceAtMost(maxLine)
        val vGap = maxOf(0, maxOf(a.t, b.t) - minOf(a.b, b.b))
        val hOverlap = minOf(a.r, b.r) - maxOf(a.l, b.l)
        val hGap = maxOf(0, -hOverlap)
        val narrower = minOf(a.w, b.w)
        return (vGap <= lineH * 0.8 && hOverlap > narrower * 0.25) || // alt alta satırlar
            (vGap == 0 && hGap <= lineH * 0.6)                          // aynı satırda bölünmüş kelimeler
    }

    /** Okuma sırası (indeksler): yukarıdan aşağı; üst kenarı satır başının ortasından yukarıdakiler soldan sağa. */
    fun order(boxes: List<Box>): List<Int> {
        val rows = mutableListOf<MutableList<Int>>()
        for (i in boxes.indices.sortedBy { boxes[it].t }) {
            val head = rows.lastOrNull()?.first()?.let { boxes[it] }
            if (head != null && boxes[i].t < (head.t + head.b) / 2) rows.last().add(i) else rows.add(mutableListOf(i))
        }
        return rows.flatMap { r -> r.sortedBy { boxes[it].l } }
    }

    /** Sözlük testi: kelimelerin en az yarısı sözlükte varsa Rusça yazıdır (efekt yazısı, saat, sayfa no elenir). */
    fun isRussian(ru: String, known: (String) -> Boolean): Boolean {
        val words = TextCleaner.words(ru)
        if (words.isEmpty() || words.sumOf { it.length } < 2) return false
        return words.count { known(it) } * 2 >= words.size
    }

    /** Tesseract'ın sık karıştırdığı harfler (iki yönlü). */
    private val confusions: Map<Char, List<Char>> = run {
        val pairs = listOf(
            "ШЩ", "ИЙ", "ИН", "НП", "ПЛ", "ЬЪ", "ЬБ", "БВ", "ЕЁ", "ЗЭ", "ЦЩ", "ТГ", "ДЛ", "АД", "ОС", "ЖХ", "ЫЬ", "КЖ", "УЧ", "ЯЛ",
        )
        val m = mutableMapOf<Char, MutableList<Char>>()
        for (p in pairs) {
            for ((a, b) in listOf(p[0] to p[1], p[1] to p[0])) {
                m.getOrPut(a) { mutableListOf() } += b
                m.getOrPut(a.lowercaseChar()) { mutableListOf() } += b.lowercaseChar()
            }
        }
        m
    }

    /**
     * Sözlükte olmayan kelimede tek harf karışıklığını düzeltir: tek bir harf değişince sözlükte olan
     * TEK bir kelime çıkıyorsa onu kullanır (birden fazla aday varsa dokunmaz).
     */
    fun correctWord(w: String, known: (String) -> Boolean): String {
        if (w.length < 3 || known(w)) return w
        val found = LinkedHashSet<String>()
        for (i in w.indices) {
            val alts = confusions[w[i]] ?: continue
            for (c in alts) {
                val cand = w.substring(0, i) + c + w.substring(i + 1)
                if (known(cand)) found += cand
                if (found.size > 1) return w
            }
        }
        return found.singleOrNull() ?: w
    }

    /** İki kelime arasındaki harf farkı (ekleme/silme/değiştirme sayısı). */
    fun editDistance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    private fun norm(w: String) = w.lowercase().replace('ё', 'е')
    private fun cyrWords(s: String) = Regex("[А-Яа-яЁё]+").findAll(s).map { it.value }.toList()

    /**
     * Yapay zekanın "OCR hatasını düzelttim" dediği Rusçayı kabul etmeden önce kontrol (uydurmasın diye):
     * - kelime sayısı en fazla 2 değişebilir; OCR'nin okuduğu sözlükteki kelimelerin en az %80'i yerinde kalmalı;
     * - yeni/değişen her kelime sözlükte olmalı ve okunan bir kelimeye (ya da yan yana iki parçanın birleşimine)
     *   harf olarak yakın olmalı: en fazla uzunluğun üçte biri kadar fark (en az 1).
     * Dönüş: kabul edilen düzeltme; değişiklik yoksa ya da şüpheliyse null.
     */
    fun acceptFix(orig: String, fixed: String?, known: (String) -> Boolean): String? {
        val f = fixed?.trim()?.trim('«', '»', '"')?.trim() ?: return null
        if (f.isBlank()) return null
        val ow = cyrWords(orig); val fw = cyrWords(f)
        if (fw.isEmpty() || ow.map(::norm) == fw.map(::norm)) return null
        if (kotlin.math.abs(fw.size - ow.size) > 2) return null
        val fset = fw.map(::norm).toSet()
        val knownOrig = ow.filter { it.length >= 2 && known(it) }
        if (knownOrig.isNotEmpty() && knownOrig.count { norm(it) in fset } * 5 < knownOrig.size * 4) return null
        val oset = ow.map(::norm).toSet()
        val pieces = ow.map(::norm) + ow.zipWithNext { a, b -> norm(a) + norm(b) }
        for (w in fw) {
            val n = norm(w)
            if (n in oset) continue
            if (!known(w)) return null
            val limit = maxOf(1, n.length / 3)
            if (pieces.none { editDistance(n, it) <= limit }) return null
        }
        return f
    }

    /** Metindeki her Kiril kelimeye [correctWord] uygular, gerisine dokunmaz. */
    fun correct(text: String, known: (String) -> Boolean): String =
        Regex("[А-Яа-яЁё]+").replace(text) { correctWord(it.value, known) }
}
