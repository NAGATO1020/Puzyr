package app.puzyr

import app.puzyr.ocr.paddle.validClasses
import app.puzyr.ocr.withFallback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {
    @Test fun fallbackOnFailure() = runBlocking {
        assertEquals("ana", withFallback({ "ana" }, { "yedek" }))
        assertEquals("yedek", withFallback({ error("model açılmadı") }, { "yedek" }))
        assertEquals("yedek", withFallback({ throw UnsatisfiedLinkError("kütüphane yok") }, { "yedek" }))
    }

    @Test fun cancellationIsNotSwallowed() {
        val e = runCatching { runBlocking { withFallback({ throw CancellationException("iptal") }, { "yedek" }) } }
        assertTrue(e.exceptionOrNull() is CancellationException)
    }

    // yüklenen okuma modeli: çıktı sınıfı = karakter listesi + boş + boşluk
    @Test fun classCountMustMatch() {
        assertTrue(validClasses(519, 517))
        assertFalse(validClasses(520, 517))
        assertFalse(validClasses(97, 517))
    }
}
