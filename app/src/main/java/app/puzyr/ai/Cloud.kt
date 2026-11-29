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
        Provider("openrouter", "OpenRouter", "meta-llama/llama-3.3-70b-instruct:free", "https://openrouter.ai/keys"),
    )

    fun key(ctx: Context, p: Provider) = SecretStore.get(ctx, "key_${p.id}")
    fun setKey(ctx: Context, p: Provider, v: String) = SecretStore.put(ctx, "key_${p.id}", v)
    fun model(ctx: Context, p: Provider): String =
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).getString("model_${p.id}", null)?.ifBlank { null } ?: p.defaultModel
    fun setModel(ctx: Context, p: Provider, v: String) =
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).edit().putString("model_${p.id}", v.trim()).apply()

    suspend fun ask(ctx: Context, p: Provider, system: String, user: String, maxTokens: Int = 320): String =
        withContext(Dispatchers.IO) {
            val key = key(ctx, p) ?: error("anahtar yok")
            val m = model(ctx, p)
            when (p.id) {
                "gemini" -> gemini(key, m, system, user, maxTokens)
                "groq" -> openAi("https://api.groq.com/openai/v1/chat/completions", key, m, system, user, maxTokens)
                else -> openAi("https://openrouter.ai/api/v1/chat/completions", key, m, system, user, maxTokens)
            }
        }

    /**
     * Yeni Gemini modelleri (3.x, gemini-flash-latest) varsayılan olarak düşünür; düşünme tamamen kapatılamıyor ve
     * düşünme kelimeleri maxOutputTokens'tan düşüyor. Eskiden thinkingBudget: 0 gönderiliyordu: yeni modeller bunu
     * tanımıyor, düşünme 320 kelimelik hakkı yiyince cevap boş/yarım geliyor, uygulama Gemma'ya geçiyordu.
     * Şimdi: düşünme seviyesi "low" (en hızlı, bütün Flash modellerinde var) + düşünme için ayrıca pay.
     * Model düşünme seviyesini tanımıyorsa (eski 2.5) ayarsız bir kez daha denenir.
     */
    private fun gemini(key: String, model: String, system: String, user: String, maxTokens: Int): String {
        fun body(thinking: Boolean): JSONObject {
            val gen = JSONObject().put("temperature", 0.3).put("maxOutputTokens", maxTokens + THINK_ROOM)
            if (thinking) gen.put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
            return JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
                .put("generationConfig", gen)
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val headers = mapOf("x-goog-api-key" to key)
        val r = try {
            post(url, body(true), headers)
        } catch (e: IllegalStateException) {
            if (e.message?.startsWith("HTTP 400") == true && e.message!!.contains("think", ignoreCase = true)) post(url, body(false), headers)
            else throw e
        }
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

    private fun post(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 15_000; c.readTimeout = 45_000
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
