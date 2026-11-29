package app.puzyr.capture

import app.puzyr.ai.AiCache
import app.puzyr.ai.Notes
import app.puzyr.ocr.Region
import app.puzyr.store.RegionText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tüm sayfa akışının aşamaları. */
enum class Phase { IDLE, CHOOSE, SELECTING, CONFIRM, TRANSLATED }

/** Sayfa çevirisinin dış işleri (testte taklit edilir). [ai] null: yapay zeka kaynağı yok. */
class PageDeps(
    val read: suspend (Region) -> Pair<String, Int>,
    val machine: suspend (ru: String, lang: String) -> String?,
    val ai: (suspend (lines: List<String>, lang: String) -> Notes.Balloons)?,
    val cache: AiCache,
)

object PageTranslator {
    /**
     * Okur, hızlı çevirir, sonra yapay zekaya (tek istek, bütün satırlar) uyarlatır; her adımda [onUpdate].
     * Bütün satırlar önbellekteyse istek gitmez; [force] önbelleği atlar. Yapay zeka hatası [onError]'a gider,
     * elde olan çeviriler kalır.
     */
    suspend fun run(
        regions: List<Region>, lang: String, deps: PageDeps, force: Boolean,
        onError: (Throwable) -> Unit = {},
        onUpdate: (List<Region>, List<RegionText>) -> Unit,
    ) {
        val rs = regions.toMutableList()
        val texts = MutableList(rs.size) { RegionText(null, null, null) }
        fun emit() = onUpdate(rs.toList(), texts.toList())

        for (i in rs.indices) if (rs[i].ru.isBlank()) {
            val (ru, conf) = attempt { deps.read(rs[i]) } ?: ("" to 0)
            rs[i] = rs[i].copy(ru = ru, confidence = conf)
        }
        val todo = rs.indices.filter { rs[it].ru.isNotBlank() }
        val lines = todo.map { rs[it].ru }
        // önbellek dosyası ana iş parçacığı dışında okunur/yazılır
        val hits = if (force) emptyList() else withContext(Dispatchers.IO) { todo.map { deps.cache.get(rs[it].ru, lang) } }
        hits.forEachIndexed { k, h ->
            if (h != null) texts[todo[k]] = RegionText(null, h.tr, h.source, h.fixed)
        }
        emit()
        for (i in todo) {
            texts[i] = texts[i].copy(machine = attempt { deps.machine(rs[i].ru, lang) })
            emit()
        }

        val ai = deps.ai ?: return
        if (lines.none { Notes.worthAsking(it) }) return
        if (!force && withContext(Dispatchers.IO) { deps.cache.all(lines, lang) } != null) return
        val b = try {
            ai(lines, lang)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e); return
        }
        attempt { withContext(Dispatchers.IO) { deps.cache.put(lines, lang, b) } }
        todo.forEachIndexed { k, i ->
            val tr = b.tr.getOrNull(k) ?: return@forEachIndexed
            texts[i] = texts[i].copy(ai = tr, source = b.source, fixed = b.fixed.getOrNull(k))
        }
        emit()
    }

    /** Sayfaya yazılacak metin; null → alan boyanmaz, asıl yazı görünür kalır. */
    fun shown(t: RegionText): String? = t.ai ?: t.machine

    /** Ayrıntı penceresinde en üstte gösterilecek sayfa çevirisi (yapay zeka): çeviri ve kaynağı. */
    fun pageTranslation(t: RegionText?): Pair<String, String?>? = t?.ai?.let { it to t.source }

    /** Kayıtlı [saved] metinler eksikse (ya da hiç yoksa) yeniden çevirmek gerekir. */
    fun needsRun(regions: List<Region>, saved: List<RegionText>?, aiAvailable: Boolean): Boolean {
        if (saved == null || saved.size != regions.size) return true
        val askAi = aiAvailable && regions.any { Notes.worthAsking(it.ru) }
        return regions.indices.any { i ->
            val t = saved[i]
            regions[i].ru.isNotBlank() && t.ai == null && (askAi || t.machine == null)
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
