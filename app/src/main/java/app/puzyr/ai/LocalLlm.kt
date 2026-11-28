package app.puzyr.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Telefonda çalışan dil modelleri (LiteRT-LM, internetsiz, ücretsiz). Biri seçilidir.
 * - Qwen3-4B: 2.5 GB, hızlı, İngilizcesi iyi Türkçesi zayıf → İngilizce yazar, ML Kit çevirir.
 * - Gemma 3n E4B (Google): 4.9 GB, daha yavaş, çok dilli → doğrudan hedef dilde yazar.
 *   Hugging Face'te izinli: kullanıcı lisansı kabul eder ve bir okuma anahtarı (token) girer.
 */
object LocalLlm {
    data class Model(
        val id: String,
        val name: String,
        val file: String,
        val url: String,
        val size: Long,
        val sizeLabel: String,
        /** Hedef dilde doğrudan yazabilir mi (yoksa İngilizce yazıp ML Kit çevirir). */
        val direct: Boolean,
        /** Hugging Face anahtarı gerekiyor mu (lisans kabulü). */
        val gated: Boolean,
        /** Ayrı "system" rolü yok: kurallar sorunun başına eklenir. */
        val systemInUser: Boolean,
        val page: String,
    )

    val QWEN = Model(
        "qwen", "Qwen3-4B (telefonda)", "qwen3_4b_instruct_2507_mixed_int4.litertlm",
        "https://huggingface.co/litert-community/Qwen3-4B-Instruct-2507/resolve/main/qwen3_4b_instruct_2507_mixed_int4.litertlm",
        2_659_057_664L, "2.5 GB", direct = false, gated = false, systemInUser = false,
        page = "https://huggingface.co/litert-community/Qwen3-4B-Instruct-2507",
    )
    val GEMMA = Model(
        "gemma", "Gemma 3n (telefonda)", "gemma-3n-E4B-it-int4.litertlm",
        "https://huggingface.co/google/gemma-3n-E4B-it-litert-lm/resolve/main/gemma-3n-E4B-it-int4.litertlm",
        4_919_541_760L, "4.9 GB", direct = true, gated = true, systemInUser = true,
        page = "https://huggingface.co/google/gemma-3n-E4B-it-litert-lm",
    )
    val MODELS = listOf(QWEN, GEMMA)
    const val TOKEN_URL = "https://huggingface.co/settings/tokens"

    private val lock = Mutex()
    private var engine: Engine? = null
    private var engineFor: String? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE)

    fun selected(ctx: Context): Model = MODELS.firstOrNull { it.id == prefs(ctx).getString("llmModel", "qwen") } ?: QWEN
    fun select(ctx: Context, m: Model) { prefs(ctx).edit().putString("llmModel", m.id).apply() }
    fun name(ctx: Context) = selected(ctx).name

    fun hfToken(ctx: Context) = SecretStore.get(ctx, "hf_token")?.takeIf { it.isNotBlank() }
    fun setHfToken(ctx: Context, v: String) = SecretStore.put(ctx, "hf_token", v.trim())

    fun modelFile(ctx: Context, m: Model = selected(ctx)) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "models/${m.file}")

    fun installed(ctx: Context, m: Model = selected(ctx)) = modelFile(ctx, m).let { it.exists() && it.length() == m.size }

    // Qwen için eski anahtar ("llmDownload") korunur, 0.6'dan süren indirme kaybolmasın
    private fun dlKey(m: Model) = if (m.id == "qwen") "llmDownload" else "llmDownload_${m.id}"

    /** Sistem indiricisiyle indirir (uygulama kapansa da sürer). [wifiOnly]: mobil veriyi kullanma. */
    fun startDownload(ctx: Context, wifiOnly: Boolean, m: Model = selected(ctx)): Long {
        val token = if (m.gated) hfToken(ctx) ?: error("Hugging Face anahtarı yok") else null
        val f = modelFile(ctx, m); f.parentFile?.mkdirs(); if (f.exists()) f.delete()
        val dm = ctx.getSystemService(DownloadManager::class.java)
        val req = DownloadManager.Request(Uri.parse(m.url))
            .setTitle("Puzyr yapay zeka modeli")
            .setDescription("${m.name} · ${m.sizeLabel}")
            .setDestinationUri(Uri.fromFile(f))
            .setAllowedOverMetered(!wifiOnly)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        if (token != null) req.addRequestHeader("Authorization", "Bearer $token")
        val id = dm.enqueue(req)
        prefs(ctx).edit().putLong(dlKey(m), id).apply()
        return id
    }

    /** İndirme durumu: null = indirme yok; aksi halde (inen bayt, toplam, durum, hata kodu). */
    fun progress(ctx: Context, m: Model = selected(ctx)): Triple<Long, Long, Int>? {
        val id = prefs(ctx).getLong(dlKey(m), -1L).takeIf { it >= 0 } ?: return null
        val dm = ctx.getSystemService(DownloadManager::class.java)
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return null
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 } ?: m.size
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            return Triple(done, total, status)
        }
    }

    /** Başarısız indirmenin sebebi (HTTP 401/403: anahtar ya da lisans sorunu). */
    fun failReason(ctx: Context, m: Model = selected(ctx)): Int? {
        val id = prefs(ctx).getLong(dlKey(m), -1L).takeIf { it >= 0 } ?: return null
        ctx.getSystemService(DownloadManager::class.java).query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return null
            return c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
        }
    }

    fun cancelDownload(ctx: Context, m: Model = selected(ctx)) {
        val id = prefs(ctx).getLong(dlKey(m), -1L)
        if (id >= 0) ctx.getSystemService(DownloadManager::class.java).remove(id)
        prefs(ctx).edit().remove(dlKey(m)).apply()
    }

    fun delete(ctx: Context, m: Model = selected(ctx)) {
        if (engineFor == m.id) close()
        modelFile(ctx, m).delete()
        prefs(ctx).edit().remove(dlKey(m)).apply()
    }

    private fun open(ctx: Context, m: Model): Engine {
        if (engineFor == m.id) engine?.let { return it }
        close()
        val path = modelFile(ctx, m).absolutePath
        val cache = File(ctx.cacheDir, "llm").apply { mkdirs() }.absolutePath
        // GPU daha hızlı ve az bellek kullanır; açılmazsa CPU
        val e = runCatching {
            Engine(EngineConfig(modelPath = path, backend = Backend.GPU(), maxNumTokens = 2048, cacheDir = cache)).also { it.initialize() }
        }.getOrElse {
            Engine(EngineConfig(modelPath = path, backend = Backend.CPU(), maxNumTokens = 2048, cacheDir = cache)).also { it.initialize() }
        }
        engine = e; engineFor = m.id
        return e
    }

    fun close() { runCatching { engine?.close() }; engine = null; engineFor = null }

    /** Tek seferlik soru-cevap, seçili modelle. İlk açılış 10-30 sn sürebilir; sonrakiler daha hızlı. */
    suspend fun ask(ctx: Context, system: String, user: String, maxTokens: Int = 320): String = withContext(Dispatchers.Default) {
        val m = selected(ctx)
        check(installed(ctx, m)) { "Model indirilmemiş" }
        lock.withLock {
            val e = open(ctx, m)
            val cfg = ConversationConfig(
                systemInstruction = if (m.systemInUser) null else Contents.of(system),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.3, seed = 0),
                maxOutputToken = maxTokens,
            )
            val text = if (m.systemInUser) "$system\n\n$user" else user
            e.createConversation(cfg).use { conv ->
                val reply = conv.sendMessage(Message.user(text))
                reply.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
            }
        }
    }
}
