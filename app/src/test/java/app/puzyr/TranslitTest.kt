package app.puzyr

import app.puzyr.translate.Phonetics
import app.puzyr.translate.Translit
import org.junit.Assert.assertEquals
import org.junit.Test

/** Rusça → IPA → Türkçe harfli okunuş. Beklenen okunuşlar standart (Moskova) Rusça telaffuz kurallarıdır. */
class TranslitTest {
    /** [word] içinde ' işareti vurgulu seslinin ardında: "го'род". İşaret yoksa vurgu bilinmiyor. */
    private fun check(vararg cases: Pair<String, String>) {
        val wrong = cases.mapNotNull { (marked, want) ->
            val got = Translit.word(marked.replace("'", ""), marked.indexOf('\'') - 1)
            if (got == want) null else "$marked: $got ≠ $want"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun finalDevoicing() = check(
        "го'род" to "gOrat", "дру'г" to "drUk", "но'ж" to "nOş", "любо'вь" to "lyubOf'", "гла'з" to "glAs",
    )

    @Test fun voicingAssimilation() = check(
        "вокза'л" to "vagzAl", "ло'жка" to "lOşka", "сде'лать" to "zdElat'", "всегда'" to "fsigdA",
        "про'сьба" to "prOz'ba", "тво'й" to "tvOy", "отдава'ть" to "addavAt'",
    )

    @Test fun silentAndMergedLetters() = check(
        "по'здно" to "pOzna", "че'стный" to "çEsnıy", "се'рдце" to "sErtsı", "со'лнце" to "sOntsı",
        "сча'стье" to "şçAst'ye", "два'дцать" to "dvAtsat'", "мя'гкий" to "myAhkiy", "легко'" to "lihkO",
    )

    @Test fun endings() = check(
        "кра'сного" to "krAsnava", "моего'" to "mayivO", "того'" to "tavO", "мно'го" to "mnOga",
        "нра'вится" to "nrAvitsa", "боя'ться" to "bayAtsa",
    )

    @Test fun hardAndSoftConsonants() = check(
        "жи'ть" to "jIt'", "маши'на" to "maşIna", "жена'" to "jınA", "часы'" to "çisI", "но'чь" to "nOç",
        "мы'шь" to "mIş", "семья'" to "sim'yA", "парашю'т" to "paraşUt",
    )

    @Test fun reduction() = check(
        "молоко'" to "malakO", "пятно'" to "pitnO", "язы'к" to "yizIk", "ещё" to "yişçO", "ме'сяц" to "mEsits",
        "по'ле" to "pOle", "вре'мя" to "vrEmya", "ёлка" to "yOlka", "до'м" to "dOm",
    )

    @Test fun irregularWords() = check(
        "что'" to "ştO", "коне'чно" to "kanEşna", "сего'дня" to "sivOdnya", "его'" to "yivO",
        "здра'вствуйте" to "zdrAstvuyte", "пожа'луйста" to "pajAlusta", "сейча'с" to "siçAs",
    )

    // vurgu bilinmiyorsa sesliler zayıflatılmaz
    @Test fun unknownStress() = check("молоко" to "moloko", "в" to "v", "к" to "k")

    @Test fun ipaIsTheMiddleStep() {
        assertEquals("ˈɡorət", Phonetics.ipa("город", 1))
        assertEquals("vɐˈɡzaɫ", Phonetics.ipa("вокзал", 4))
    }

    // Wiktionary'den eklenen kelimeler okunuş/anlam için var, ama OCR'ın çöp satır elemesinde sayılmaz
    @Test fun extraWordsDoNotCountForOcrFilter() {
        app.puzyr.dict.Dictionary.loadFrom(java.io.File("src/main/assets/dict"))
        val d = app.puzyr.dict.Dictionary
        org.junit.Assert.assertTrue(d.lookup("кринж").isNotEmpty())
        org.junit.Assert.assertFalse(d.known("кринж"))
        org.junit.Assert.assertTrue(d.known("город"))
    }

    @Test fun sentenceKeepsPunctuation() =
        assertEquals("ştO, drUk?", Translit.text("Что, друг?") { -1 })
}
