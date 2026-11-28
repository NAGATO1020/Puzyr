package app.puzyr

import app.puzyr.dict.Dictionary
import app.puzyr.dict.Grammar
import app.puzyr.store.Collector
import app.puzyr.translate.Translit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class DictTest {
    companion object {
        @BeforeClass @JvmStatic fun load() {
            // testler app/ klasöründen çalışır
            Dictionary.loadFrom(File("src/main/assets/dict"))
        }
    }

    private fun tr(w: String) = Translit.word(w, Dictionary.stressOf(Dictionary.lookup(w)))

    @Test fun lemmaAndGrammar() {
        val a = Dictionary.lookup("найду")
        assertEquals("найти", a.first().lemma.bare)
        val g = Grammar.explain(a.first())
        println("найду: $g")
        assertTrue(g.contains("ben") && g.contains("gelecek"))
        val t = Grammar.explain(Dictionary.lookup("тебя").first { it.lemma.pos == 'p' })
        println("тебя: $t")
        assertTrue(t.contains("seni"))
        Dictionary.lookup("доме").forEach { println("доме: " + Grammar.explain(it)) }
    }

    @Test fun yoRestore() {
        assertEquals("ещё", Dictionary.restoreYo("еще", Dictionary.lookup("еще")))
        assertEquals("ёлка", Dictionary.restoreYo("елка", Dictionary.lookup("елка")))
        // все / всё belirsiz: dokunma
        assertEquals("все", Dictionary.restoreYo("все", Dictionary.lookup("все")))
    }

    @Test fun stressTranslit() {
        for (w in listOf("сказал", "найду", "тебя", "говорить", "молоко", "девушка", "понимаешь")) println("$w → ${tr(w)}")
        assertEquals("skazAl", tr("сказал"))
        assertEquals("tibyA", tr("тебя"))
    }

    @Test fun russianFilter() {
        assertTrue(app.puzyr.ocr.TextFinder.isRussian("Я обязательно найду тебя!"))
        assertTrue(!app.puzyr.ocr.TextFinder.isRussian("12:45"))
        assertTrue(!app.puzyr.ocr.TextFinder.isRussian("ВЖЖХЪ ЩЫРК"))
    }

    @Test fun joinParts() {
        val p = listOf(Collector.Part(1, "Я обязательно…", null), Collector.Part(2, "…найду тебя!", null))
        assertEquals("Я обязательно найду тебя!", Collector.joined(p))
        val q = listOf(Collector.Part(1, "Я обязательно най-", null), Collector.Part(2, "ду тебя!", null))
        assertEquals("Я обязательно найду тебя!", Collector.joined(q))
    }
}
