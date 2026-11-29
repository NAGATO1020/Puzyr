package app.puzyr.ocr.paddle

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.nio.FloatBuffer

/**
 * PaddleOCR'ın telefondaki hali: ONNX Runtime oturumları + [PaddlePipeline]. Okuma modeli: kullanıcının yüklediği
 * (filesDir/ocr-custom/rec.onnx) ya da uygulamadaki. Çağıran tek iş parçacığında kullanır (Ocr kilidi).
 */
object PaddleEngine {
    private class Open(val det: OrtSession, val rec: OrtSession, val pipeline: PaddlePipeline)

    private var open: Open? = null
    private val env by lazy { OrtEnvironment.getEnvironment() }

    fun customFile(ctx: Context) = File(ctx.filesDir, "ocr-custom/rec.onnx")

    private fun chars(ctx: Context) = ctx.assets.open("paddle/chars.txt").bufferedReader().use { it.readLines() }

    private fun session(model: Any): OrtSession = OrtSession.SessionOptions().use { o ->
        o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        o.addConfigEntry("session.intra_op.allow_spinning", "0") // boşta pil harcamasın
        if (model is File) env.createSession(model.absolutePath, o) else env.createSession(model as ByteArray, o)
    }

    private fun asset(ctx: Context, name: String) = ctx.assets.open("paddle/$name").use { it.readBytes() }

    private fun runner(s: OrtSession) = Runner { input, shape ->
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { t ->
            // çalışma sonrası ara bellek geri verilir (uygulama arka planda uzun süre açık kalıyor)
            OrtSession.RunOptions().use { options ->
                options.addRunConfigEntry("memory.enable_memory_arena_shrinkage", "cpu:0")
                s.run(mapOf(s.inputNames.first() to t), options).use { r ->
                    val o = r.get(0) as OnnxTensor
                    val buf = o.floatBuffer
                    FloatArray(buf.remaining()).also { buf.get(it) } to o.info.shape
                }
            }
        }
    }

    private fun minWidth(s: OrtSession) = s.metadata.customMetadata["puzyr.min_width"]?.toIntOrNull() ?: 480

    fun pipeline(ctx: Context): PaddlePipeline {
        open?.let { return it.pipeline }
        val det = session(asset(ctx, "det.onnx"))
        var rec: OrtSession? = null
        try {
            val custom = customFile(ctx)
            // bozuk kendi model: uygulamadakine dön
            val r = (if (custom.exists()) runCatching { session(custom) }.getOrNull() else null) ?: session(asset(ctx, "rec.onnx"))
            rec = r
            val p = PaddlePipeline(runner(det), runner(r), chars(ctx), minWidth(r))
            open = Open(det, r, p)
            return p
        } catch (e: Throwable) {
            // yarım kalan oturumlar sızmasın
            runCatching { rec?.close() }; runCatching { det.close() }
            throw e
        }
    }

    fun image(b: Bitmap): Img {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        for (i in px.indices) px[i] = px[i] and 0xFFFFFF
        return Img(b.width, b.height, px)
    }

    /** [file] bu uygulamaya uyan bir okuma modeli mi; değilse hata verir. */
    fun check(ctx: Context, file: File) {
        val n = chars(ctx).size
        session(file).use { s ->
            // gerçek kullanımdaki genişliklerde dene: sabit genişlikli model burada elenir
            for (width in listOf(minWidth(s), 960)) {
                val shape = longArrayOf(1, 3, Rec.HEIGHT.toLong(), width.toLong())
                val (_, out) = runner(s).run(FloatArray(3 * Rec.HEIGHT * width), shape)
                check(validClasses(out.last(), n)) { "Model bu uygulamanın karakter listesine uymuyor" }
            }
        }
    }

    fun close() {
        open?.let { runCatching { it.det.close() }; runCatching { it.rec.close() } }
        open = null
    }
}
