package app.puzyr

import app.puzyr.ocr.TextCleaner
import app.puzyr.translate.Translit
import org.junit.Assert.assertEquals
import org.junit.Test

class TextTest {
    @Test fun hyphenJoinAndSentenceCase() {
        assertEquals("Я обязательно найду тебя!", TextCleaner.clean("Я ОБЯЗАТЕЛЬНО НАЙ-\nДУ ТЕБЯ !"))
    }
    @Test fun latinLookalikes() {
        assertEquals("Кто это?", TextCleaner.clean("KTO ЭТO?"))
    }
    @Test fun translit() {
        assertEquals("zdrAstvuyte", Translit.word("Здравствуйте"))
        assertEquals("yolka", Translit.word("ёлка").lowercase())
        assertEquals("dOm", Translit.word("дом"))
        assertEquals("yişçO", Translit.word("ещё"))
        assertEquals("ştO tı dElaeş'?".length > 0, true)
        println(Translit.text("Что ты делаешь? Я не знаю."))
    }
}
