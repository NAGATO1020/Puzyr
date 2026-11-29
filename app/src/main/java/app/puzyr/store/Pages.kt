package app.puzyr.store

import app.puzyr.ocr.PageText
import app.puzyr.ocr.Pt
import app.puzyr.ocr.Region
import app.puzyr.ocr.RegionKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Bir alanın bir dildeki metinleri: hızlı (makine) çeviri, yapay zeka çevirisi, kaynağı, düzeltilmiş Rusça. */
data class RegionText(val machine: String?, val ai: String?, val source: String?, val fixed: String? = null)

/** Çevrilmiş sayfa. [texts]: dil → alanlarla aynı sırada metinler. */
data class SavedPage(
    val id: String,
    val lastOpened: Long,
    val hash: List<Long>,
    val width: Int,
    val height: Int,
    val regions: List<Region>,
    val texts: Map<String, List<RegionText>>,
)

/**
 * Sayfa parmak izi (256 bit): üst ve alt çubuklar (saat, uygulama düğmeleri) atılır, kalan bölge 17x16 hücreye
 * bölünür, yan yana hücrelerin ortalama parlaklığı karşılaştırılır.
 */
object PageHash {
    const val MAX_DISTANCE = 8
    private const val TOP = 0.08
    private const val BOTTOM = 0.12

    /** [lum]: lum[y * w + x] = 0…255. */
    fun of(lum: IntArray, w: Int, h: Int): List<Long> {
        val y0 = (h * TOP).toInt(); val y1 = (h * (1 - BOTTOM)).toInt()
        val mean = Array(16) { gy ->
            DoubleArray(17) { gx ->
                val xa = gx * w / 17; val xb = maxOf(xa + 1, (gx + 1) * w / 17)
                val ya = y0 + gy * (y1 - y0) / 16; val yb = maxOf(ya + 1, y0 + (gy + 1) * (y1 - y0) / 16)
                var sum = 0L
                for (y in ya until yb) for (x in xa until xb) sum += lum[y * w + x]
                sum.toDouble() / ((yb - ya) * (xb - xa))
            }
        }
        val out = LongArray(4)
        for (y in 0 until 16) for (x in 0 until 16) {
            val bit = y * 16 + x
            if (mean[y][x] > mean[y][x + 1]) out[bit / 64] = out[bit / 64] or (1L shl (bit % 64))
        }
        return out.toList()
    }

    fun distance(a: List<Long>, b: List<Long>): Int =
        if (a.size != b.size) Int.MAX_VALUE else a.indices.sumOf { java.lang.Long.bitCount(a[it] xor b[it]) }
}

/** Sayfa hafızası: [root]/<id>/page.json (+ page.jpg). Okunamayan kayıt yok sayılır. */
class Pages(private val root: File) {
    private fun dir(id: String) = File(root, id)

    @Synchronized
    fun save(p: SavedPage, jpeg: ByteArray?) {
        val d = dir(p.id).apply { mkdirs() }
        if (jpeg != null) File(d, "page.jpg").writeBytes(jpeg)
        val tmp = File(d, "page.json.tmp"); val f = File(d, "page.json")
        tmp.writeText(toJson(p).toString())
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
    }

    private fun read(d: File): SavedPage? = runCatching { fromJson(d.name, JSONObject(File(d, "page.json").readText())) }.getOrNull()

    private fun folders() = root.listFiles()?.filter { it.isDirectory }.orEmpty()

    private fun all() = folders().mapNotNull { read(it) }

    /** Aynı boyutta, parmak izi en yakın sayfa ([PageHash.MAX_DISTANCE] içinde). */
    fun find(hash: List<Long>, w: Int, h: Int): SavedPage? =
        all().filter { it.width == w && it.height == h }
            .map { it to PageHash.distance(it.hash, hash) }
            .filter { it.second <= PageHash.MAX_DISTANCE }
            .minByOrNull { it.second }?.first

    @Synchronized
    fun touch(id: String, now: Long) {
        read(dir(id))?.let { save(it.copy(lastOpened = now), null) }
    }

    fun delete(id: String) { dir(id).deleteRecursively() }
    fun deleteAll() { root.deleteRecursively() }
    fun count() = all().size

    /** Son açılışı [KEEP_MS]'den eski sayfalar ve okunamayan klasörler silinir. */
    fun cleanup(now: Long) {
        for (d in folders()) {
            val p = read(d)
            if (p == null || now - p.lastOpened > KEEP_MS) d.deleteRecursively()
        }
    }

    private fun toJson(p: SavedPage) = JSONObject()
        .put("lastOpened", p.lastOpened).put("width", p.width).put("height", p.height)
        .put("hash", JSONArray().apply { p.hash.forEach { put(it) } })
        .put("regions", JSONArray().apply {
            p.regions.forEach { r ->
                put(JSONObject().put("id", r.id).put("kind", r.kind.name)
                    .put("box", JSONArray().put(r.box.l).put(r.box.t).put(r.box.r).put(r.box.b))
                    .put("path", JSONArray().apply { r.path.forEach { put(it.x); put(it.y) } })
                    .put("ru", r.ru).put("confidence", r.confidence))
            }
        })
        .put("texts", JSONObject().apply {
            p.texts.forEach { (lang, list) ->
                put(lang, JSONArray().apply {
                    list.forEach { t ->
                        put(JSONObject().putOpt("machine", t.machine).putOpt("ai", t.ai)
                            .putOpt("source", t.source).putOpt("fixed", t.fixed))
                    }
                })
            }
        })

    private fun fromJson(id: String, o: JSONObject): SavedPage {
        fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
        fun JSONObject.str(k: String) = if (has(k)) getString(k) else null
        val hash = o.getJSONArray("hash").let { a -> (0 until a.length()).map { a.getLong(it) } }
        val regions = o.getJSONArray("regions").objects().map { r ->
            val b = r.getJSONArray("box"); val p = r.getJSONArray("path")
            Region(
                r.getInt("id"), RegionKind.valueOf(r.getString("kind")),
                PageText.Box(b.getInt(0), b.getInt(1), b.getInt(2), b.getInt(3)),
                (0 until p.length() / 2).map { Pt(p.getInt(it * 2), p.getInt(it * 2 + 1)) },
                r.getString("ru"), r.getInt("confidence"),
            )
        }
        val t = o.getJSONObject("texts")
        val texts = t.keys().asSequence().associateWith { lang ->
            t.getJSONArray(lang).objects().map { RegionText(it.str("machine"), it.str("ai"), it.str("source"), it.str("fixed")) }
        }
        return SavedPage(id, o.getLong("lastOpened"), hash, o.getInt("width"), o.getInt("height"), regions, texts)
    }

    companion object { const val KEEP_MS = 10L * 24 * 60 * 60 * 1000 }
}
