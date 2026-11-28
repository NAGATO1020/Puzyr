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
 * Telefonda çalışan dil modeli: Qwen3-4B-Instruct-2507 (LiteRT-LM, ~2.5 GB, Apache 2.0, ücretsiz).
 * İnternetsiz çalışır. Model bir kez indirilir (Wi-Fi önerilir). Önce ekran kartı (GPU), olmazsa işlemci (CPU).
 */
object LocalLlm {
    const val NAME = "Qwen3-4B (telefonda)"
    private const val FILE = "qwen3_4b_instruct_2507_mixed_int4.litertlm"
    private const val URL = "https://huggingface.co/litert-community/Qwen3-4B-Instruct-2507/resolve/main/$FILE"
    const val SIZE_BYTES = 2_659_057_664L

    private val lock = Mutex()
    private var engine: Engine? = null

    fun modelFile(ctx: Context) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "models/$FILE")

    fun installed(ctx: Context) = modelFile(ctx).let { it.exists() && it.length() == SIZE_BYTES }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE)

    /** Sistem indiricisiyle indirir (uygulama kapansa da sürer). [wifiOnly]: mobil veriyi kullanma. */
    fun startDownload(ctx: Context, wifiOnly: Boolean): Long {
        val f = modelFile(ctx); f.parentFile?.mkdirs(); if (f.exists()) f.delete()
        val dm = ctx.getSystemService(DownloadManager::class.java)
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(URL))
                .setTitle("Puzyr yapay zeka modeli")
                .setDescription("Qwen3-4B · 2.5 GB")
                .setDestinationUri(Uri.fromFile(f))
                .setAllowedOverMetered(!wifiOnly)
                .setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED),
        )
        prefs(ctx).edit().putLong("llmDownload", id).apply()
        return id
    }

    /** İndirme durumu: null = indirme yok; aksi halde (inen bayt, toplam, durum). */
    fun progress(ctx: Context): Triple<Long, Long, Int>? {
        val id = prefs(ctx).getLong("llmDownload", -1L).takeIf { it >= 0 } ?: return null
        val dm = ctx.getSystemService(DownloadManager::class.java)
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return null
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 } ?: SIZE_BYTES
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            return Triple(done, total, status)
        }
    }

    fun cancelDownload(ctx: Context) {
        val id = prefs(ctx).getLong("llmDownload", -1L)
        if (id >= 0) ctx.getSystemService(DownloadManager::class.java).remove(id)
        prefs(ctx).edit().remove("llmDownload").apply()
    }

    fun delete(ctx: Context) {
        close()
        modelFile(ctx).delete()
        prefs(ctx).edit().remove("llmDownload").apply()
    }

    private fun open(ctx: Context): Engine {
        engine?.let { return it }
        val path = modelFile(ctx).absolutePath
        val cache = File(ctx.cacheDir, "llm").apply { mkdirs() }.absolutePath
        // GPU daha hızlı ve az bellek kullanır; açılmazsa CPU
        val e = runCatching {
            Engine(EngineConfig(modelPath = path, backend = Backend.GPU(), maxNumTokens = 2048, cacheDir = cache)).also { it.initialize() }
        }.getOrElse {
            Engine(EngineConfig(modelPath = path, backend = Backend.CPU(), maxNumTokens = 2048, cacheDir = cache)).also { it.initialize() }
        }
        engine = e
        return e
    }

    fun close() { runCatching { engine?.close() }; engine = null }

    /** Tek seferlik soru-cevap. İlk açılış 10-20 sn sürebilir; sonrakiler hızlı. */
    suspend fun ask(ctx: Context, system: String, user: String, maxTokens: Int = 320): String = withContext(Dispatchers.Default) {
        check(installed(ctx)) { "Model indirilmemiş" }
        lock.withLock {
            val e = open(ctx)
            val cfg = ConversationConfig(
                systemInstruction = Contents.of(system),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.3, seed = 0),
                maxOutputToken = maxTokens,
            )
            e.createConversation(cfg).use { conv ->
                val reply = conv.sendMessage(Message.user(user))
                reply.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
            }
        }
    }
}
