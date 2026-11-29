package app.puzyr

import app.puzyr.ai.AiCache
import app.puzyr.ai.Notes
import app.puzyr.capture.PageDeps
import app.puzyr.capture.PageTranslator
import app.puzyr.ocr.PageText.Box
import app.puzyr.ocr.Region
import app.puzyr.ocr.RegionKind
import app.puzyr.store.RegionText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PageFlowTest {
    @get:Rule val tmp = TemporaryFolder()
    private val sent = mutableListOf<List<String>>()
    private var texts: List<RegionText> = emptyList()
    private var regions: List<Region> = emptyList()
    private var errors = 0
    private val lines = listOf("Да ладно тебе", "Ну ты даёшь", "Не может быть")

    private fun region(id: Int, ru: String = "") = Region(id, RegionKind.BOX, Box(0, 0, 50, 50), ru = ru)
    private fun cache() = AiCache(File(tmp.root, "ai.json"))
    private fun deps(
        cache: AiCache = cache(), read: Map<Int, String> = emptyMap(), noAi: Boolean = false,
        fail: Boolean = false, noMachine: Boolean = false,
    ) = PageDeps(
        read = { (read[it.id] ?: "") to 90 },
        machine = { ru, _ -> if (noMachine) null else "m:$ru" },
        ai = if (noAi) null else { l, _ ->
            sent += l
            if (fail) error("HTTP 503")
            Notes.Balloons(l.indices.map { "ia $it" }, l.map { null }, "Gemini")
        },
        cache = cache,
    )

    private fun run(r: List<Region>, d: PageDeps, force: Boolean = false) = runBlocking {
        PageTranslator.run(r, "fr", d, force, { errors++ }) { a, b -> regions = a; texts = b }
    }

    private fun filled(vararg n: Int) = cache().also { c ->
        val l = n.map { lines[it] }
        c.put(l, "fr", Notes.Balloons(l.map { "cache" }, l.map { null }, "Gemini"))
    }

    private val three = lines.mapIndexed { i, s -> region(i + 1, s) }

    @Test fun cachedPageSendsNoRequest() {
        run(three, deps(filled(0, 1, 2)))
        assertEquals(0, sent.size)
        assertEquals(listOf("cache", "cache", "cache"), texts.map { PageTranslator.shown(it) })
    }

    @Test fun oneNewLineSendsOneRequestWithAllLines() {
        run(three, deps(filled(0, 1)))
        assertEquals(listOf(lines), sent)
        assertEquals("ia 2", texts[2].ai)
    }

    @Test fun forceAsksAgain() {
        run(three, deps(filled(0, 1, 2)), force = true)
        assertEquals(1, sent.size); assertEquals("ia 0", texts[0].ai)
    }

    @Test fun blankRegionNotPaintedNotSent() {
        run(listOf(region(1), region(2)), deps(read = mapOf(2 to lines[0])))
        assertNull(PageTranslator.shown(texts[0]))
        assertEquals(listOf(listOf(lines[0])), sent)
        assertEquals(lines[0], regions[1].ru); assertEquals("ia 0", texts[1].ai)
    }

    @Test fun readOnlyRegionsWithoutText() {
        run(listOf(region(1, lines[1])), deps(read = mapOf(1 to lines[0]), noAi = true))
        assertEquals(lines[1], regions[0].ru)
    }

    @Test fun aiFailureKeepsMachine() {
        run(three, deps(fail = true))
        assertEquals("m:${lines[0]}", PageTranslator.shown(texts[0])); assertEquals(1, errors)
    }

    @Test fun machineFailureAndNoAi() {
        run(three, deps(noAi = true, noMachine = true))
        assertNull(PageTranslator.shown(texts[0])); assertEquals(3, texts.size)
    }

    @Test fun singleWordsDoNotCallAi() {
        run(listOf(region(1, "Земина")), deps())
        assertEquals(0, sent.size)
    }
}
