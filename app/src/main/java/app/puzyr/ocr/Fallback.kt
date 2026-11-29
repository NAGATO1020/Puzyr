package app.puzyr.ocr

import kotlinx.coroutines.CancellationException

/** [primary] hata verirse (model açılamadı, bellek, kütüphane) [secondary]; iptal yutulmaz. */
suspend fun <T> withFallback(primary: suspend () -> T, secondary: suspend () -> T): T = try {
    primary()
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    secondary()
}
