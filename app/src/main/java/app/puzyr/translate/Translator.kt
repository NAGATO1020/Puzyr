package app.puzyr.translate

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await

/**
 * Çevrimdışı çeviri: Google ML Kit (telefonda çalışır, internet sadece dil paketini indirirken).
 * Rusça → Türkçe / İngilizce / Fransızca.
 */
object Translator {
    val LANGS = listOf("tr" to "Türkçe", "en" to "English", "fr" to "Français")

    private val clients = mutableMapOf<String, com.google.mlkit.nl.translate.Translator>()

    private fun mlLang(code: String) = when (code) {
        "en" -> TranslateLanguage.ENGLISH
        "fr" -> TranslateLanguage.FRENCH
        else -> TranslateLanguage.TURKISH
    }

    private fun client(code: String) = clients.getOrPut(code) {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.RUSSIAN)
                .setTargetLanguage(mlLang(code))
                .build(),
        )
    }

    fun targetLang(ctx: Context): String =
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).getString("lang", "tr") ?: "tr"

    fun setTargetLang(ctx: Context, code: String) {
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).edit().putString("lang", code).apply()
    }

    suspend fun ensureModel(code: String) {
        client(code).downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
    }

    suspend fun downloadAll() { LANGS.forEach { ensureModel(it.first) } }

    suspend fun translate(text: String, code: String): String {
        if (text.isBlank()) return ""
        ensureModel(code)
        return client(code).translate(text).await()
    }

    private val fromEn = mutableMapOf<String, com.google.mlkit.nl.translate.Translator>()

    /** İngilizce → hedef dil. Telefondaki yapay zeka İngilizce yazar (en iyi olduğu dil), sonra buradan çevrilir. */
    suspend fun fromEnglish(text: String, code: String): String {
        if (text.isBlank() || code == "en") return text
        val c = fromEn.getOrPut(code) {
            Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.ENGLISH).setTargetLanguage(mlLang(code)).build(),
            )
        }
        c.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        return c.translate(text).await()
    }
}
