package app.puzyr

import app.puzyr.ui.I18n
import app.puzyr.ui.S
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class I18nTest {
    private val keys = listOf(
        "%d alan seçildi", "Alanları sırayla çiz, sonra baloncuğa dokun.", "Dön: sürükle = yeni alan, uzun bas = sil.",
        "Elle · ben seçeyim", "Geri dön", "Onayla", "Otomatik · uygulama bulsun", "Sayfaya dön", "Sil",
        "Yazı bulunamadı. Kutuyu sen çizebilirsin.", "Yazılar nasıl seçilsin?", "Yeniden çevir", "kutu", "serbest",
        "Çeviri yapılamadı ya da yazı bulunamadı.", "Çevrilmiş sayfa · ayrıntı için alana dokun", "← Sayfaya dön",
        "Kayıtlı sayfalar", "Çevirmek istediğin yazının etrafını çiz", "OCR motoru",
        "Yazıyı hangi motor okusun? PaddleOCR (Apache 2.0) daha doğru okur; sorun çıkarsa Tesseract.",
        "Eğitilmiş bir PaddleOCR okuma modeli (.onnx) yükleyebilirsin.", "Çevrilen sayfalar telefonda saklanır; son açılışından 10 gün sonra kendiliğinden silinir.",
        "%d sayfa kayıtlı.", "Hepsini sil", "Silmek için bir daha dokun",
    )

    @After fun reset() { I18n.lang.value = "tr" }

    @Test fun newStringsTranslated() {
        for (lang in listOf("en", "fr")) {
            I18n.lang.value = lang
            assertEquals(lang, emptyList<String>(), keys.filter { S(it) == it })
        }
    }
}
