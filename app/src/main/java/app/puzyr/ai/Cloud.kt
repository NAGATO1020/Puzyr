package app.puzyr.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bulut yedeği (sadece telefondaki model yoksa ya da başarısız olursa). Her kullanıcı kendi ücretsiz anahtarını girer.
 * Sıra: Gemini → Groq → OpenRouter. Model adları ayarlardan değiştirilebilir (servisler adları zamanla değiştiriyor).
 */
object Cloud {
    data class Provider(val id: String, val label: String, val defaultModel: String, val keyUrl: String)

    val PROVIDERS = listOf(
        Provider("gemini", "Google Gemini", "gemini-flash-latest", "https://aistudio.google.com/apikey"),
        Provider("groq", "Groq", "llama-3.3-70b-versatile", "https://console.groq.com/keys"),
        // ":free" modeller ücretsiz (0 $), ama OpenRouter onları zamanla kaldırıyor (llama-3.3-70b:free kalktı, 2026-11).
        Provider("openrouter", "OpenRouter", "google/gemma-4-31b-it:free", "https://openrouter.ai/keys"),
    )

    fun key(ctx: Context, p: Provider) = SecretStore.get(ctx, "key_${p.id}")
    fun setKey(ctx: Context, p: Provider, v: String) = SecretStore.put(ctx, "key_${p.id}", v)
    fun model(ctx: Context, p: Provider): String =
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).getString("model_${p.id}", null)?.ifBlank { null } ?: p.defaultModel
    fun setModel(ctx: Context, p: Provider, v: String) =
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).edit().putString("model_${p.id}", v.trim()).apply()

    /** [image]: JPEG (sadece Gemini'ye gider; diğer servisler yalnız metin alır). */
    suspend fun ask(ctx: Context, p: Provider, system: String, user: String, maxTokens: Int = 320, image: ByteArray? = null): String =
        withContext(Dispatchers.IO) {
            val key = key(ctx, p) ?: error("anahtar yok")
            val m = model(ctx, p)
            when (p.id) {
                "gemini" -> gemini(key, m, system, user, maxTokens, image)
                "groq" -> openAi("https://api.groq.com/openai/v1/chat/completions", key, m, system, user, maxTokens)
                else -> openRouter(key, m, system, user, maxTokens)
            }
        }

    /** Model kaldırılmışsa (400/404) OpenRouter'ın ücretsiz yönlendiricisi: o an çalışan bir ücretsiz modeli seçer, 0 $. */
    private const val OPENROUTER_FREE = "openrouter/free"

    private fun openRouter(key: String, model: String, system: String, user: String, maxTokens: Int): String {
        val url = "https://openrouter.ai/api/v1/chat/completions"
        return try {
            openAi(url, key, model, system, user, maxTokens)
        } catch (e: IllegalStateException) {
            val m = e.message.orEmpty()
            val gone = (m.startsWith("HTTP 404") || m.startsWith("HTTP 400")) && m.contains("model", ignoreCase = true)
            if (!gone || model == OPENROUTER_FREE) throw e
            openAi(url, key, OPENROUTER_FREE, system, user, maxTokens)
        }
    }

    /**
     * Yeni Gemini modelleri (3.x, gemini-flash-latest) varsayılan olarak düşünür; düşünme tamamen kapatılamıyor ve
     * düşünme kelimeleri maxOutputTokens'tan düşüyor. Eskiden thinkingBudget: 0 gönderiliyordu: yeni modeller bunu
     * tanımıyor, düşünme 320 kelimelik hakkı yiyince cevap boş/yarım geliyor, uygulama Gemma'ya geçiyordu.
     * Şimdi: düşünme seviyesi "minimal" (Google: neredeyse kapalı, en hızlı; tanımayan modelde "low") + düşünme için ayrıca pay.
     * Model düşünme seviyesini tanımıyorsa (eski 2.5) ayarsız bir kez daha denenir.
     */
    /**
     * HTTP 503 ("UNAVAILABLE", Google tarafı geçici olarak dolu) ve 500/502/504: anahtar ya da kota sorunu değil.
     * Önce kısa bir beklemeyle aynı model bir kez daha denenir, olmazsa daha hafif yedek model.
     * 429 (ücretsiz kota doldu): kota model başına sayıldığı için doğrudan hafif modele geçilir.
     */
    private fun gemini(key: String, model: String, system: String, user: String, maxTokens: Int, image: ByteArray?): String {
        val models = if (model == GEMINI_FALLBACK) listOf(model) else listOf(model, GEMINI_FALLBACK)
        var last = ""
        for ((i, m) in models.withIndex()) {
            var tries = if (i == 0) 2 else 1
            while (tries-- > 0) {
                try {
                    return geminiOnce(key, m, system, user, maxTokens, image)
                } catch (e: java.net.SocketTimeoutException) {
                    // 25 sn'de cevap yok: aynı modeli tekrar bekleme, hemen hafif modele geç
                    last = "zaman aşımı"; tries = 0
                } catch (e: IllegalStateException) {
                    val msg = e.message.orEmpty()
                    if (msg.startsWith("HTTP 429")) {
                        // ücretsiz kota doldu; kota model başına sayılıyor: aynı modeli tekrar deneme, hafif modele geç
                        last = "ücretsiz kota doldu"; tries = 0
                    } else {
                        if (!busy(msg)) throw e
                        last = msg.take(60)
                        if (tries > 0) Thread.sleep(1500)
                    }
                }
            }
        }
        error("Gemini olmadı: $last (yedek model de olmadı)")
    }

    /** Gemini cevabı için beklenen en uzun süre (ms). Aşılırsa yedek modele geçilir. */
    private const val GEMINI_READ_TIMEOUT = 25_000

    private fun busy(m: String) = listOf("HTTP 500", "HTTP 502", "HTTP 503", "HTTP 504").any { m.startsWith(it) }

    /** Ana model meşgulken denenen daha hafif Gemini modeli. */
    private const val GEMINI_FALLBACK = "gemini-flash-lite-latest"

    private fun geminiOnce(key: String, model: String, system: String, user: String, maxTokens: Int, image: ByteArray?): String {
        // Google belgesi: yeni modeller temperature'ı yok sayıyor ve ileride 400 verecek; gönderilmiyor.
        // Düşünme: "minimal" (neredeyse kapalı, en hızlı). Model tanımazsa "low", o da olmazsa ayarsız.
        val levels = listOf("minimal", "low", null)
        fun body(level: Int, withImage: Boolean): JSONObject {
            val gen = JSONObject().put("maxOutputTokens", maxTokens + THINK_ROOM)
            levels[level]?.let { gen.put("thinkingConfig", JSONObject().put("thinkingLevel", it)) }
            val parts = JSONArray()
            // resim önce, metin sonra (Google'ın önerdiği sıra)
            if (withImage && image != null) parts.put(JSONObject().put("inlineData",
                JSONObject().put("mimeType", "image/jpeg").put("data", android.util.Base64.encodeToString(image, android.util.Base64.NO_WRAP))))
            parts.put(JSONObject().put("text", user))
            return JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", gen)
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val headers = mapOf("x-goog-api-key" to key)
        var level = 0; var withImage = image != null
        var r: JSONObject? = null
        // 400 gelirse sebebe göre bir ayarı bırakıp tekrar dene: düşünme seviyesi (tanımayan model), resim (resim almayan model)
        repeat(4) {
            if (r != null) return@repeat
            try {
                r = post(url, body(level, withImage), headers, GEMINI_READ_TIMEOUT)
            } catch (e: IllegalStateException) {
                val m = e.message.orEmpty()
                when {
                    !m.startsWith("HTTP 400") -> throw e
                    level < levels.lastIndex && m.contains("think", ignoreCase = true) -> level++
                    withImage && (m.contains("image", ignoreCase = true) || m.contains("inline", ignoreCase = true)) -> withImage = false
                    else -> throw e
                }
            }
        }
        val res = r ?: error("Gemini cevap vermedi")
        return text(res)
    }

    private fun text(r: JSONObject): String {
        val cand = r.getJSONArray("candidates").getJSONObject(0)
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        // düşünce parçaları ("thought": true) cevaba karışmasın
        val text = if (parts == null) "" else (0 until parts.length()).map { parts.getJSONObject(it) }
            .filterNot { it.optBoolean("thought") }.joinToString("") { it.optString("text") }.trim()
        if (text.isBlank()) error("Gemini boş cevap verdi (${cand.optString("finishReason", "?")})")
        return text
    }

    /** Gemini'nin düşünmesi için cevap hakkına eklenen pay (düşünme kelimeleri de maxOutputTokens'tan düşer). */
    private const val THINK_ROOM = 2048

    private fun openAi(url: String, key: String, model: String, system: String, user: String, maxTokens: Int): String {
        val body = JSONObject().put("model", model).put("temperature", 0.3).put("max_tokens", maxTokens)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", user)))
        val r = post(url, body, mapOf("Authorization" to "Bearer $key", "X-Title" to "Puzyr"))
        return r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>, readTimeout: Int = 45_000): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 15_000; c.readTimeout = readTimeout
        c.setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        c.disconnect()
        if (code !in 200..299) error("HTTP $code ${text.take(160)}")
        return JSONObject(text)
    }
}
