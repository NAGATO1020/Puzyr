package app.puzyr

import app.puzyr.ai.Notes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NotesTest {
    @Test fun parseFormat() {
        val r = Notes.parse("TRANSLATION: Bol şans!\nNOTE: \"Ne tüy ne kalem\" kelimesi kelimesine; gerçek anlamı: iyi şanslar.\nNOTE: Cevabı \"К чёрту!\" olur.", "x")
        assertEquals("Bol şans!", r.natural)
        assertEquals(2, r.notes.size)
        val n = Notes.parse("TRANSLATION: Merhaba.\nNOTE: -", "x")
        assertEquals(0, n.notes.size)
    }

    @Test fun rejectsRussianAnswer() {
        // 0.6'da Qwen'in "Земина" için verdiği türden cevap: not Rusça yazılmış
        val bad = Notes.parse("TRANSLATION: Zemina.\nNOTE: \"Zemina\" — буквально \"земля\", но в русском языке может означать начало.", "x")
        assertEquals(0, Notes.validate(bad)!!.notes.size)
        assertNull(Notes.validate(Notes.parse("Земина — это имя.", "x")))
        assertNull(Notes.validate(Notes.parse("TRANSLATION: Не действуй мне на нервы.", "x")))
        assertNotNull(Notes.validate(Notes.parse("TRANSLATION: Stop getting on my nerves.\nNOTE: «действовать на нервы» = literally \"act on nerves\" → annoy", "x")))
    }

    @Test fun balloons() {
        val list = Notes.parseBalloons("1: Stop getting on my nerves.\n2. It was just one of the breaks.\n**3:** Is that so?", 3)
        assertEquals(listOf("Stop getting on my nerves.", "It was just one of the breaks.", "Is that so?"), list)
        assertNull(Notes.parseBalloons("1: Hi", 2))
        assertNull(Notes.parseBalloons("1: Привет\n2: Hi", 2))
    }

    @Test fun oneWord() {
        assertEquals(false, Notes.worthAsking("Земина."))
        assertEquals(true, Notes.worthAsking("Вот как?"))
    }
}
