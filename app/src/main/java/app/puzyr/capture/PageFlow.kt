package app.puzyr.capture

import app.puzyr.ai.AiCache
import app.puzyr.ai.Notes
import app.puzyr.ocr.Region
import app.puzyr.store.RegionText
import kotlinx.coroutines.CancellationException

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
        if (!force) for (i in todo) deps.cache.get(rs[i].ru, lang)?.let {
            texts[i] = RegionText(null, it.tr, it.source, it.fixed)
        }
        emit()
        for (i in todo) {
            texts[i] = texts[i].copy(machine = attempt { deps.machine(rs[i].ru, lang) })
            emit()
        }

        val ai = deps.ai ?: return
        if (lines.none { Notes.worthAsking(it) }) return
        if (!force && deps.cache.all(lines, lang) != null) return
        val b = try {
            ai(lines, lang)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e); return
        }
        attempt { deps.cache.put(lines, lang, b) }
        todo.forEachIndexed { k, i ->
            val tr = b.tr.getOrNull(k) ?: return@forEachIndexed
            texts[i] = texts[i].copy(ai = tr, source = b.source, fixed = b.fixed.getOrNull(k))
        }
        emit()
    }

    /** Sayfaya yazılacak metin; null → alan boyanmaz, asıl yazı görünür kalır. */
    fun shown(t: RegionText): String? = t.ai ?: t.machine

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
