package app.puzyr.ocr.paddle

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.system.measureTimeMillis

/**
 * Geçici hız ölçümü (motor yazılmadan önce): yazı bulma tam boyutta (928×2048), okuma 20 satır (48×480).
 * İşlem süresi görüntünün içeriğine bağlı değil; boş girdiyle ölçmek yeterli.
 */
suspend fun bench(ctx: Context): String = withContext(Dispatchers.Default) {
    val env = OrtEnvironment.getEnvironment()
    val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
    fun session(name: String): OrtSession = OrtSession.SessionOptions().use { o ->
        o.setIntraOpNumThreads(threads)
        env.createSession(ctx.assets.open("paddle/$name").use { it.readBytes() }, o)
    }
    fun OrtSession.run(shape: LongArray) {
        val data = FloatBuffer.allocate(shape.fold(1L) { a, b -> a * b }.toInt())
        OnnxTensor.createTensor(env, data, shape).use { t -> run(mapOf(inputNames.first() to t)).close() }
    }
    val det = session("det.onnx")
    val rec = session("rec.onnx")
    try {
        det.run(longArrayOf(1, 3, 320, 320)) // ısınma
        rec.run(longArrayOf(1, 3, 48, 480))
        val d = measureTimeMillis { det.run(longArrayOf(1, 3, 2048, 928)) }
        val r = measureTimeMillis { repeat(20) { rec.run(longArrayOf(1, 3, 48, 480)) } }
        "bul: $d ms · oku (20 satır): $r ms · $threads iş parçacığı"
    } finally {
        det.close(); rec.close()
    }
}
