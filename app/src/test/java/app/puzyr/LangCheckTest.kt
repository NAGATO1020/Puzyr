package app.puzyr

import app.puzyr.ai.LangCheck
import app.puzyr.ai.Notes
import app.puzyr.ai.WrongLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LangCheckTest {
    @Test fun catchesSpanishInFrench() {
        // telefondaki gerçek hata (2026-11-29)
        assertEquals(listOf("pequeño"), LangCheck.foreign("Tu ferais mieux de te faire tout pequeño ces prochains jours.", "fr"))
        assertEquals(listOf("pequeno"), LangCheck.foreign("Tu ferais mieux de te faire tout pequeno ces prochains jours.", "fr"))
        assertEquals(listOf("muy"), LangCheck.foreign("C'est muy bien, non ?", "fr"))
    }

    @Test fun cleanTextsPass() {
        assertTrue(LangCheck.foreign("Tu ferais mieux de te faire tout petit ces prochains jours.", "fr").isEmpty())
        assertTrue(LangCheck.foreign("Ça va, t'es où ? Écoute-moi bien, c'est pas fini !", "fr").isEmpty())
        assertTrue(LangCheck.foreign("Birkaç gün ortalıkta görünmesen iyi olur. İyi misin?", "tr").isEmpty())
        assertTrue(LangCheck.foreign("You'd better keep your head down for a couple of days.", "en").isEmpty())
        // «…» içi (Rusça alıntı) atlanır
        assertTrue(LangCheck.foreign("«не высовываться» = littéralement \"ne pas sortir la tête\" → se faire discret", "fr").isEmpty())
    }

    @Test fun catchesOtherLanguages() {
        assertEquals(listOf("literally", "the"), LangCheck.foreign("literally the head", "fr").take(2))
        assertTrue("ş" in LangCheck.foreign("Bol şans!", "fr").joinToString())
        assertTrue(LangCheck.foreign("Это ты?", "en").isNotEmpty())
        assertTrue(LangCheck.foreign("C'est pas grave, vous savez.", "en").isNotEmpty())
        assertTrue(LangCheck.foreign("Bu çok iyi bir fikir değil.", "en").isNotEmpty())
        assertTrue(LangCheck.foreign("Bu iyi, but not the end.", "tr").isNotEmpty())
        assertTrue(LangCheck.foreign("Danke, das ist gut.", "fr").isNotEmpty())
    }

    @Test fun notesRetryThenDropped() {
        val r = Notes.parse("TRANSLATION: Fais-toi discret quelques jours.\nNOTE: «не высовываться» = literally \"not to stick one's head out\"", "x")
        // ilk deneme: model düzeltsin
        val e = runCatching { Notes.checkLanguage(r, "fr", last = false) }.exceptionOrNull()
        assertTrue(e is WrongLanguage)
        // son deneme: çeviri kalır, yabancı not atılır
        val ok = Notes.checkLanguage(r, "fr", last = true)
        assertEquals("Fais-toi discret quelques jours.", ok.natural)
        assertEquals(0, ok.notes.size)
        // çeviri yabancıysa son denemede de reddedilir
        val bad = Notes.parse("TRANSLATION: Tu ferais mieux de te faire tout pequeño.", "x")
        assertTrue(runCatching { Notes.checkLanguage(bad, "fr", last = true) }.exceptionOrNull() is WrongLanguage)
        // geçmişteki bozuk kayıt kullanılmaz
        assertEquals(null, Notes.checkedCache(bad, "fr"))
    }
}
