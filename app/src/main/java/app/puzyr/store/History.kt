package app.puzyr.store

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Geçmiş + önbellek tek JSON dosyasında: filesDir/history.json.
 * Arama yapay zekayla değil programla yapılır:
 *  - görüntü parmak izi (dHash, 64 bit) → aynı baloncuk ikinci kez okunmaz
 *  - metin + dil → aynı cümle ikinci kez çevrilmez
 */
object History {
    data class Entry(
        val time: Long,
        val imageHash: Long,
        val ru: String,
        val confidence: Int,
        val translations: MutableMap<String, String> = mutableMapOf(),
        val words: MutableMap<String, String> = mutableMapOf(), // "kelime|dil" → anlam
        val notes: MutableMap<String, String> = mutableMapOf(), // dil → "kaynak001Fdoğal çeviri001Fnot1001Fnot2"
    )

    private var cache: MutableList<Entry>? = null

    private fun file(ctx: Context) = File(ctx.filesDir, "history.json")

    private fun all(ctx: Context): MutableList<Entry> {
        cache?.let { return it }
        val list = mutableListOf<Entry>()
        runCatching {
            val arr = JSONArray(file(ctx).readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list += Entry(
                    o.getLong("time"), o.getLong("imageHash"), o.getString("ru"), o.optInt("confidence"),
                    o.optJSONObject("translations").toMap(), o.optJSONObject("words").toMap(), o.optJSONObject("notes").toMap(),
                )
            }
        }
        cache = list
        return list
    }

    private fun JSONObject?.toMap(): MutableMap<String, String> {
        val m = mutableMapOf<String, String>()
        this?.keys()?.forEach { m[it] = getString(it) }
        return m
    }

    @Synchronized
    fun save(ctx: Context) {
        val arr = JSONArray()
        all(ctx).takeLast(2000).forEach { e ->
            arr.put(JSONObject().apply {
                put("time", e.time); put("imageHash", e.imageHash); put("ru", e.ru); put("confidence", e.confidence)
                put("translations", JSONObject(e.translations as Map<*, *>))
                put("words", JSONObject(e.words as Map<*, *>))
                put("notes", JSONObject(e.notes as Map<*, *>))
            })
        }
        val tmp = File(ctx.filesDir, "history.json.tmp")
        tmp.writeText(arr.toString(1))
        tmp.renameTo(file(ctx))
    }

    /** Görüntü daha önce okunduysa onu döndürür (en fazla 3 bit fark). */
    fun findByImage(ctx: Context, hash: Long): Entry? =
        all(ctx).lastOrNull { it.imageHash != 0L && java.lang.Long.bitCount(it.imageHash xor hash) <= 3 }

    fun findTranslation(ctx: Context, ru: String, lang: String): String? =
        all(ctx).lastOrNull { it.ru == ru && it.translations[lang] != null }?.translations?.get(lang)

    fun findWord(ctx: Context, word: String, lang: String): String? {
        val k = "$word|$lang"
        return all(ctx).asReversed().firstNotNullOfOrNull { it.words[k] }
    }

    fun add(ctx: Context, e: Entry) { all(ctx) += e }

    private const val SEP = '\u001F'

    /** Yapay zeka notu daha önce alındıysa: (kaynak, doğal çeviri, notlar). */
    fun findNotes(ctx: Context, ru: String, lang: String): Triple<String, String?, List<String>>? {
        val s = all(ctx).lastOrNull { it.ru == ru && it.notes[lang] != null }?.notes?.get(lang) ?: return null
        val p = s.split(SEP)
        return Triple(p[0], p.getOrNull(1)?.ifBlank { null }, p.drop(2).filter { it.isNotBlank() })
    }

    fun saveNotes(ctx: Context, ru: String, lang: String, source: String, natural: String?, notes: List<String>) {
        val e = all(ctx).lastOrNull { it.ru == ru }
            ?: Entry(System.currentTimeMillis(), 0L, ru, 0).also { add(ctx, it) }
        e.notes[lang] = (listOf(source, natural.orEmpty()) + notes).joinToString(SEP.toString())
        runCatching { save(ctx) }
    }

    fun count(ctx: Context) = all(ctx).size

    private fun backup(ctx: Context) = File(ctx.filesDir, "history.backup.json")

    /**
     * Geçmişi temizler. Silinmez: önce yedeğe taşınır (history.backup.json), [restore] ile geri gelir.
     * Bir sonraki temizlemede eski yedeğin yerini yeni yedek alır.
     */
    @Synchronized
    fun clear(ctx: Context) {
        save(ctx)
        val f = file(ctx)
        if (f.exists()) f.copyTo(backup(ctx), overwrite = true)
        cache = mutableListOf()
        save(ctx)
    }

    fun hasBackup(ctx: Context) = backup(ctx).let { it.exists() && it.length() > 2 }

    /** Son temizlemeden önceki geçmişi geri getirir; o arada eklenenler de korunur. */
    @Synchronized
    fun restore(ctx: Context) {
        if (!hasBackup(ctx)) return
        val now = all(ctx).toList()
        backup(ctx).copyTo(file(ctx), overwrite = true)
        cache = null
        val old = all(ctx)
        now.forEach { if (it !in old) old += it }
        save(ctx)
        backup(ctx).delete()
    }

    /** Geçmiş, yeniden eskiye; aynı metnin kayıtları tek satırda birleşir (çeviriler, notlar, kelimeler). */
    fun entries(ctx: Context): List<Entry> =
        all(ctx).groupBy { it.ru }.values.map { g ->
            val last = g.maxBy { it.time }
            Entry(
                last.time, last.imageHash, last.ru, g.maxOf { it.confidence },
                g.flatMap { it.translations.entries }.associate { it.key to it.value }.toMutableMap(),
                g.flatMap { it.words.entries }.associate { it.key to it.value }.toMutableMap(),
                g.flatMap { it.notes.entries }.associate { it.key to it.value }.toMutableMap(),
            )
        }.filter { it.ru.isNotBlank() }.sortedByDescending { it.time }

    /** Bir notun parçaları: (kaynak, doğal çeviri, notlar). */
    fun splitNotes(s: String): Triple<String, String?, List<String>> {
        val p = s.split(SEP)
        return Triple(p[0], p.getOrNull(1)?.ifBlank { null }, p.drop(2).filter { it.isNotBlank() })
    }

    /** Dışa aktarma için dosya yolu. */
    fun exportFile(ctx: Context): File { save(ctx); return file(ctx) }

    /** dHash: 9x8 gri, yan yana pikselleri karşılaştır → 64 bit. */
    fun dHash(b: Bitmap): Long {
        val s = Bitmap.createScaledBitmap(b, 9, 8, true)
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            val l = lum(s.getPixel(x, y)); val r = lum(s.getPixel(x + 1, y))
            h = (h shl 1) or (if (l > r) 1L else 0L)
        }
        if (s !== b) s.recycle()
        // boyut farkını da kat: aynı desen farklı büyüklükte farklı sayılsın
        return h xor (b.width.toLong() * 31 + b.height).rotateLeft(17)
    }

    private fun lum(c: Int) = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
}
