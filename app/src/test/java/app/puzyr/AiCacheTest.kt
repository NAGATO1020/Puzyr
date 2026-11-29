package app.puzyr

import app.puzyr.ai.AiCache
import app.puzyr.ai.Notes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AiCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun file() = File(tmp.root, "ai.json")
    private fun one(ru: String, tr: String, lang: String = "fr", fixed: String? = null, c: AiCache = AiCache(file())) =
        c.also { it.put(listOf(ru), lang, Notes.Balloons(listOf(tr), listOf(fixed), "Gemini")) }

    @Test fun roundTripAcrossInstances() {
        one("Да ладно!", "Sans blague !", fixed = "Да ладно?")
        assertEquals(AiCache.Hit("Sans blague !", "Да ладно?", "Gemini"), AiCache(file()).get("Да ладно!", "fr"))
    }

    @Test fun allIsNullIfOneLineMissing() {
        val c = one("Да", "Oui")
        assertNull(c.all(listOf("Да", "Нет"), "fr"))
        assertEquals(listOf("Oui"), c.all(listOf("Да"), "fr")!!.map { it.tr })
    }

    @Test fun otherLanguageIsSeparate() {
        val c = one("Да", "Oui")
        assertNull(c.get("Да", "en")); assertNotNull(c.get("Да", "fr"))
    }

    @Test fun corruptFileIsEmpty() {
        file().writeText("{oops")
        val c = AiCache(file())
        assertNull(c.get("Да", "fr"))
        one("Да", "Oui", c = c)
        assertEquals("Oui", AiCache(file()).get("Да", "fr")!!.tr)
    }

    @Test fun foreignTextIgnored() {
        val c = one("Тихо", "Fais-toi tout pequeño.")
        assertNull(c.get("Тихо", "fr"))
    }

    @Test fun oldestDropped() {
        val c = AiCache(file(), max = 2)
        one("а", "Un", c = c); one("б", "Deux", c = c); one("в", "Trois", c = c)
        assertNull(AiCache(file()).get("а", "fr")); assertNotNull(AiCache(file()).get("в", "fr"))
    }
}
