package app.puzyr.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Yapay zeka çevirilerinin kalıcı önbelleği: Rusça satır + dil → çeviri. Aynı cümle için yapay zekaya
 * yeniden sorulmaz (ücretsiz kota). Bozuk dosya boş sayılır; en eski kayıtlar [max] üstünde atılır.
 */
class AiCache(private val file: File, private val max: Int = 4000) {
    data class Hit(val tr: String, val fixed: String?, val source: String)

    private val map = LinkedHashMap<String, Hit>()

    init {
        runCatching {
            val a = JSONArray(file.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                map[o.getString("k")] = Hit(o.getString("tr"), o.optString("fixed").ifEmpty { null }, o.optString("source"))
            }
        }
    }

    private fun key(ru: String, lang: String) = "$lang\u001F$ru"

    /** Dil kontrolünden geçmeyen eski kayıt yok sayılır. */
    @Synchronized
    fun get(ru: String, lang: String): Hit? = map[key(ru, lang)]?.takeIf { LangCheck.foreign(it.tr, lang).isEmpty() }

    /** Bütün satırlar önbellekteyse sırayla, biri eksikse null. */
    fun all(lines: List<String>, lang: String): List<Hit>? = lines.map { get(it, lang) ?: return null }

    @Synchronized
    fun put(lines: List<String>, lang: String, b: Notes.Balloons) {
        lines.forEachIndexed { i, ru ->
            val tr = b.tr.getOrNull(i) ?: return@forEachIndexed
            val k = key(ru, lang)
            map.remove(k)
            map[k] = Hit(tr, b.fixed.getOrNull(i), b.source)
        }
        while (map.size > max) map.remove(map.keys.first())
        val a = JSONArray()
        map.forEach { (k, h) ->
            a.put(JSONObject().put("k", k).put("tr", h.tr).put("fixed", h.fixed.orEmpty()).put("source", h.source))
        }
        file.parentFile?.mkdirs()
        val t = File(file.path + ".tmp")
        t.writeText(a.toString())
        if (!t.renameTo(file)) { t.copyTo(file, overwrite = true); t.delete() }
    }
}
