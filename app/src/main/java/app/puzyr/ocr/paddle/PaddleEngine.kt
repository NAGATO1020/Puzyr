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
        if (model is File) env.createSession(model.absolutePath, o) else env.createSession(model as ByteArray, o)
    }

    private fun asset(ctx: Context, name: String) = ctx.assets.open("paddle/$name").use { it.readBytes() }

    private fun runner(s: OrtSession) = Runner { input, shape ->
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { t ->
            s.run(mapOf(s.inputNames.first() to t)).use { r ->
                val o = r.get(0) as OnnxTensor
                val buf = o.floatBuffer
                FloatArray(buf.remaining()).also { buf.get(it) } to o.info.shape
            }
        }
    }

    private fun minWidth(s: OrtSession) = s.metadata.customMetadata["puzyr.min_width"]?.toIntOrNull() ?: 480

    fun pipeline(ctx: Context): PaddlePipeline {
        open?.let { return it.pipeline }
        val det = session(asset(ctx, "det.onnx"))
        val custom = customFile(ctx)
        // bozuk kendi model: uygulamadakine dön
        val rec = (if (custom.exists()) runCatching { session(custom) }.getOrNull() else null) ?: session(asset(ctx, "rec.onnx"))
        val p = PaddlePipeline(runner(det), runner(rec), chars(ctx), minWidth(rec))
        open = Open(det, rec, p)
        return p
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
            val shape = longArrayOf(1, 3, Rec.HEIGHT.toLong(), 320)
            val (_, out) = runner(s).run(FloatArray(3 * Rec.HEIGHT * 320), shape)
            check(validClasses(out.last(), n)) { "Model bu uygulamanın karakter listesine uymuyor" }
        }
    }

    fun close() {
        open?.let { runCatching { it.det.close() }; runCatching { it.rec.close() } }
        open = null
    }
}
