package app.puzyr.dict

import android.content.Context
import app.puzyr.BuildConfig
import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * Çevrimdışı Rusça sözlük (OpenRussian.org verisi, CC BY-SA 4.0).
 * Arama yapay zeka değil: sıralı dosyada ikili arama. Bellekte sadece satır başları tutulur.
 *
 * forms.tsv satırı:  biçim(küçük, ё→е) \t lemma,etiket,vurgu,ё|lemma,etiket,vurgu,ё|...
 * lemmas.tsv satırı: vurgulu sözlük biçimi \t tür(n/v/a/o/p) \t bilgi \t İngilizce anlam
 */
object Dictionary {
    /** build-dict.ps1'deki sırayla AYNI. */
    val TAGS: List<String> = buildList {
        add("lemma")
        addAll(listOf("sg_nom", "sg_gen", "sg_dat", "sg_acc", "sg_inst", "sg_prep", "pl_nom", "pl_gen", "pl_dat", "pl_acc", "pl_inst", "pl_prep"))
        addAll(listOf("imperative_sg", "imperative_pl", "past_m", "past_f", "past_n", "past_pl",
            "presfut_sg1", "presfut_sg2", "presfut_sg3", "presfut_pl1", "presfut_pl2", "presfut_pl3"))
        addAll(listOf("comparative", "superlative", "short_m", "short_f", "short_n", "short_pl"))
        for (g in listOf("m", "f", "n", "pl")) for (k in listOf("nom", "gen", "dat", "acc", "inst", "prep")) add("decl_${g}_$k")
    }

    /** [extra]: Wiktionary ile eklenen kelime (okunuş ve anlam için; OCR elemesinde sayılmaz, bkz. [known]). */
    data class Lemma(val accented: String, val pos: Char, val info: String, val en: String, val extra: Boolean = false) {
        val bare get() = accented.replace("'", "")
    }

    /** Bir kelimenin olası çözümlerinden biri. [stress]/[yo]: biçimdeki harf konumu, yoksa -1. */
    data class Analysis(val lemma: Lemma, val tag: String, val stress: Int, val yo: Int)

    private var lemmas: List<Lemma>? = null
    private var buf: MappedByteBuffer? = null
    private var starts: IntArray = IntArray(0)

    val ready get() = buf != null

    @Synchronized
    fun load(ctx: Context) {
        if (buf != null) return
        val dir = File(ctx.filesDir, "dict")
        val marker = File(dir, "version")
        val ver = BuildConfig.VERSION_CODE.toString()
        if (!marker.exists() || marker.readText() != ver) {
            dir.mkdirs()
            for (n in listOf("forms.tsv", "lemmas.tsv")) {
                ctx.assets.open("dict/$n").use { i -> File(dir, n).outputStream().use { i.copyTo(it, 1 shl 16) } }
            }
            marker.writeText(ver)
        }
        loadFrom(dir)
    }

    /** forms.tsv ve lemmas.tsv'yi bir klasörden yükler (testler de bunu kullanır). */
    @Synchronized
    fun loadFrom(dir: File) {
        if (buf != null) return
        lemmas =File(dir, "lemmas.tsv").readLines().filter { it.isNotEmpty() }.map {
            val c = it.split('\t')
            Lemma(c[0], c.getOrElse(1) { "o" }.firstOrNull() ?: 'o', c.getOrElse(2) { "" }, c.getOrElse(3) { "" }, c.getOrNull(4) == "w")
        }
        val raf = RandomAccessFile(File(dir, "forms.tsv"), "r")
        val b = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())
        raf.close()
        val list = IntArrayBuilder()
        list.add(0)
        for (i in 0 until b.limit()) if (b.get(i) == '\n'.code.toByte() && i + 1 < b.limit()) list.add(i + 1)
        starts = list.toArray()
        buf = b
    }

    fun norm(w: String) = w.lowercase().replace('ё', 'е')

    /** Kelimenin bütün çözümleri (sık kullanılan önce). */
    fun lookup(word: String): List<Analysis> {
        val b = buf ?: return emptyList()
        val lm = lemmas ?: return emptyList()
        val key = norm(word).toByteArray(Charsets.UTF_8)
        var lo = 0; var hi = starts.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val c = compareKey(b, starts[mid], key)
            when {
                c < 0 -> lo = mid + 1
                c > 0 -> hi = mid - 1
                else -> return parse(b, starts[mid] + key.size + 1, lm)
            }
        }
        return emptyList()
    }

    /** Satırın anahtarını (tab'a kadar) [key] ile bayt bayt karşılaştırır. */
    private fun compareKey(b: MappedByteBuffer, start: Int, key: ByteArray): Int {
        var i = 0
        while (true) {
            val p = start + i
            val lineEnd = p >= b.limit() || b.get(p) == '\t'.code.toByte()
            if (lineEnd) return if (i == key.size) 0 else -1
            if (i == key.size) return 1
            val x = b.get(p).toInt() and 0xFF; val y = key[i].toInt() and 0xFF
            if (x != y) return x - y
            i++
        }
    }

    private fun parse(b: MappedByteBuffer, from: Int, lm: List<Lemma>): List<Analysis> {
        var end = from
        while (end < b.limit() && b.get(end) != '\n'.code.toByte() && b.get(end) != '\r'.code.toByte()) end++
        val bytes = ByteArray(end - from)
        for (i in bytes.indices) bytes[i] = b.get(from + i)
        return String(bytes, Charsets.UTF_8).split('|').mapNotNull { e ->
            val p = e.split(',')
            if (p.size < 4) return@mapNotNull null
            val l = lm.getOrNull(p[0].toInt()) ?: return@mapNotNull null
            Analysis(l, TAGS.getOrElse(p[1].toInt()) { "?" }, p[2].toInt(), p[3].toInt())
        }
    }

    /**
     * OCR için "gerçek kelime mi": yalnız çekirdek (OpenRussian) sözlük. Büyük sözlükteki nadir biçimler çizimden
     * okunan çöpü kelime saydırıyordu (okuma testinde isabet 65 → 62).
     */
    fun known(word: String): Boolean = lookup(word).any { !it.lemma.extra }

    /** Ё geri getirme: bütün çözümler aynı yerde ё diyorsa koy, yoksa dokunma. */
    fun restoreYo(word: String, a: List<Analysis>): String {
        if (a.isEmpty() || word.contains('ё') || word.contains('Ё')) return word
        val yo = a.map { it.yo }.distinct()
        if (yo.size != 1 || yo[0] < 0 || yo[0] >= word.length) return word
        val i = yo[0]
        val c = if (word[i].isUpperCase()) 'Ё' else 'ё'
        return if (word[i] == 'е' || word[i] == 'Е') word.substring(0, i) + c + word.substring(i + 1) else word
    }

    /** Vurgu konumu: ilk vurgu bilgisi olan çözüm. */
    fun stressOf(a: List<Analysis>): Int = a.firstOrNull { it.stress >= 0 }?.stress ?: -1

    private class IntArrayBuilder {
        private var a = IntArray(1 shl 19); private var n = 0
        fun add(v: Int) { if (n == a.size) a = a.copyOf(a.size * 2); a[n++] = v }
        fun toArray() = a.copyOf(n)
    }
}
