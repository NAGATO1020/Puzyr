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

    private fun gemini(key: String, model: String, system: String, user: String, maxTokens: Int): String {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
            .put("generationConfig", JSONObject().put("temperature", 0.3).put("maxOutputTokens", maxTokens)
                .put("thinkingConfig", JSONObject().put("thinkingBudget", 0)))
        val r = post("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", body, mapOf("x-goog-api-key" to key))
        val parts = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        return (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }.trim()
    }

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
