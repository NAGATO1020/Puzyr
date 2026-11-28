package app.puzyr.store

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Sayfalara bölünmüş cümleler için hafıza: parçalar ①②③ sırasıyla biriktirilir,
 * sonra "Birlikte çevir" ile tek cümle olarak çevrilir. Uygulama kapansa da durur.
 */
object Collector {
    data class Part(val no: Int, val ru: String, val thumb: String?)

    private fun dir(ctx: Context) = File(ctx.filesDir, "collect").apply { mkdirs() }
    private fun file(ctx: Context) = File(dir(ctx), "parts.json")

    fun parts(ctx: Context): List<Part> = runCatching {
        val a = JSONArray(file(ctx).readText())
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Part(o.getInt("no"), o.getString("ru"), o.optString("thumb").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    private fun write(ctx: Context, list: List<Part>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("no", it.no).put("ru", it.ru).put("thumb", it.thumb ?: "")) }
        file(ctx).writeText(a.toString())
    }

    /** Parçayı ekler; küçük bir önizleme resmi de saklar (hangi ekran görüntüsü olduğunu görmek için). */
    fun add(ctx: Context, ru: String, image: Bitmap?): List<Part> {
        val list = parts(ctx).toMutableList()
        val no = (list.maxOfOrNull { it.no } ?: 0) + 1
        val thumb = image?.let { bmp ->
            val s = 240f / maxOf(bmp.width, bmp.height)
            val small = if (s < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true) else bmp
            val f = File(dir(ctx), "part-$no-${System.currentTimeMillis()}.jpg")
            f.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            f.path
        }
        list += Part(no, ru, thumb)
        write(ctx, list)
        return list
    }

    fun move(ctx: Context, index: Int, delta: Int): List<Part> {
        val list = parts(ctx).toMutableList()
        val j = index + delta
        if (index !in list.indices || j !in list.indices) return list
        val p = list.removeAt(index); list.add(j, p)
        write(ctx, list)
        return list
    }

    fun remove(ctx: Context, index: Int): List<Part> {
        val list = parts(ctx).toMutableList()
        if (index in list.indices) list.removeAt(index).thumb?.let { File(it).delete() }
        write(ctx, list)
        return list
    }

    fun clear(ctx: Context) {
        parts(ctx).forEach { p -> p.thumb?.let { File(it).delete() } }
        write(ctx, emptyList())
    }

    /** Parçaları tek metne birleştirir; satır sonu tiresiyle biten parçayı boşluksuz bağlar. */
    fun joined(list: List<Part>): String {
        val sb = StringBuilder()
        for (p in list) {
            val t = p.ru.trim()
            if (t.isEmpty()) continue
            if (sb.isNotEmpty()) {
                if (sb.endsWith("-") && t.first().isLetter()) sb.setLength(sb.length - 1)
                else {
                    // "…" ile bölünmüş cümle: araya boşluk, devam eden parçanın baş harfi küçük
                    if (sb.endsWith("…")) sb.setLength(sb.length - 1)
                    sb.append(' ')
                }
            }
            val cont = sb.isNotEmpty() && !sb.trimEnd().let { it.endsWith(".") || it.endsWith("!") || it.endsWith("?") }
            val piece = if (cont) t.trimStart('…', '.').trimStart().let { s -> if (s.length > 1 && s[1].isLowerCase()) s.replaceFirstChar { it.lowercase() } else s } else t
            sb.append(piece)
        }
        return sb.toString()
    }
}
