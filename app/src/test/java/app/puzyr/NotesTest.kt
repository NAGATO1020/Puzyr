package app.puzyr

import app.puzyr.ai.Notes
import org.junit.Assert.assertEquals
import org.junit.Test

class NotesTest {
    @Test fun parseFormat() {
        val r = Notes.parse("TRANSLATION: Bol şans!\nNOTE: \"Ne tüy ne kalem\" kelimesi kelimesine; gerçek anlamı: iyi şanslar.\nNOTE: Cevabı \"К чёрту!\" olur.", "x")
        assertEquals("Bol şans!", r.natural)
        assertEquals(2, r.notes.size)
        val n = Notes.parse("TRANSLATION: Merhaba.\nNOTE: -", "x")
        assertEquals(0, n.notes.size)
    }
}
