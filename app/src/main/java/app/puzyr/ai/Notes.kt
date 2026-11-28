package app.puzyr.ai

import android.content.Context

/**
 * Deyim, argo, atasözü, kültürel gönderme ve ses efekti notları + daha doğal çeviri.
 * Az token: kısa sistem mesajı, tek cümle, en fazla ~300 çıktı tokenı; sonuç geçmişte saklanır, aynı cümle tekrar sorulmaz.
 * Sıra: telefondaki model → Gemini → Groq → OpenRouter (anahtarı girilmiş olanlar).
 */
object Notes {
    data class Result(val natural: String?, val notes: List<String>, val source: String)

    private val langName = mapOf("tr" to "Türkçe", "en" to "English", "fr" to "Français")

    private const val SYSTEM =
        "You help a Turkish speaker learn Russian from comics. Be short and accurate. Never invent idioms. " +
            "Answer only in the requested language and only in the requested format."

    fun prompt(ru: String, machine: String?, lang: String): String {
        val l = langName[lang] ?: "Türkçe"
        return buildString {
            append("Russian (comic speech balloon): «").append(ru).append("»\n")
            if (!machine.isNullOrBlank()) append("Machine translation: «").append(machine).append("»\n")
            append("Language for your answer: ").append(l).append("\n")
            append("Format, exactly:\n")
            append("TRANSLATION: <natural, fluent translation in $l, keep the tone (slang stays slang)>\n")
            append("NOTE: <short note> (0 to 3 lines, only for an idiom, slang, proverb, cultural reference, wordplay, ")
            append("swear word, sound effect or a word with a meaning different from the dictionary; say literal meaning → real meaning)\n")
            append("If there is nothing special, write exactly: NOTE: -")
        }
    }

    fun parse(text: String, source: String): Result {
        var natural: String? = null
        val notes = mutableListOf<String>()
        for (raw in text.lines()) {
            val line = raw.trim().trimStart('*', '-', '•', ' ').trim()
            when {
                line.startsWith("TRANSLATION:", true) -> natural = line.substringAfter(':').trim().trim('«', '»', '"').ifBlank { null }
                line.startsWith("NOTE:", true) -> line.substringAfter(':').trim().let { if (it.isNotBlank() && it != "-") notes += it }
                natural != null && line.isNotBlank() && notes.isNotEmpty() -> notes[notes.size - 1] = notes.last() + " " + line
            }
        }
        if (natural == null && notes.isEmpty() && text.isNotBlank()) notes += text.trim().take(400)
        return Result(natural, notes.take(3), source)
    }

    /** Kullanılabilir kaynaklar, denenecek sırayla. */
    fun sources(ctx: Context): List<String> = buildList {
        if (LocalLlm.installed(ctx) && useLocal(ctx)) add("local")
        if (useCloud(ctx)) Cloud.PROVIDERS.forEach { if (Cloud.key(ctx, it) != null) add(it.id) }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE)
    fun useLocal(ctx: Context) = prefs(ctx).getBoolean("aiLocal", true)
    fun useCloud(ctx: Context) = prefs(ctx).getBoolean("aiCloud", true)
    fun auto(ctx: Context) = prefs(ctx).getBoolean("aiAuto", false)
    fun set(ctx: Context, k: String, v: Boolean) = prefs(ctx).edit().putBoolean(k, v).apply()

    /** Sırayla dener; ilk başarılı cevabı döndürür. Hepsi başarısızsa son hatayı fırlatır. */
    suspend fun ask(ctx: Context, ru: String, machine: String?, lang: String, onTry: (String) -> Unit = {}): Result {
        val list = sources(ctx)
        if (list.isEmpty()) error("Yapay zeka kaynağı yok. Ana ekran › Yapay zeka: modeli indir ya da bir anahtar gir.")
        val user = prompt(ru, machine, lang)
        var last: Throwable? = null
        for (s in list) {
            val label = if (s == "local") LocalLlm.NAME else Cloud.PROVIDERS.first { it.id == s }.label
            onTry(label)
            val r = runCatching {
                if (s == "local") LocalLlm.ask(ctx, SYSTEM, user)
                else Cloud.ask(ctx, Cloud.PROVIDERS.first { it.id == s }, SYSTEM, user)
            }
            r.onSuccess { if (it.isNotBlank()) return parse(it, label) }
            last = r.exceptionOrNull() ?: last
        }
        throw last ?: IllegalStateException("Boş cevap")
    }
}
