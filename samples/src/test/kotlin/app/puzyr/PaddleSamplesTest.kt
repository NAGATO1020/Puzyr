package app.puzyr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.puzyr.dict.Dictionary
import app.puzyr.ocr.PageText
import app.puzyr.ocr.TextCleaner
import app.puzyr.ocr.paddle.Img
import app.puzyr.ocr.paddle.PaddlePage
import app.puzyr.ocr.paddle.PaddlePipeline
import app.puzyr.ocr.paddle.Runner
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.FloatBuffer
import javax.imageio.ImageIO

/**
 * PaddleOCR yolunun bilgisayardaki ölçümü: telefondaki AYNI Kotlin boru hattı, ONNX Runtime ile.
 *   gradlew :samples:test --tests app.puzyr.PaddleSamplesTest -Psamples=1 -Pengine=paddle -Psplit=test
 *        [-PrecModel=ocr-train/paddle/export/rec-puzyr.onnx]
 * Her sonrası adımı ayrı sütun olarak ölçer (ocr-samples/report-paddle[-model].tsv).
 */
class PaddleSamplesTest {
    private companion object { const val PHONE = "telefon" }

    private val root = File(System.getProperty("puzyr.root") ?: "..")
    private val dir = File(root, "ocr-samples")
    private val env = OrtEnvironment.getEnvironment()

    private fun session(f: File): OrtSession = env.createSession(f.absolutePath, OrtSession.SessionOptions())

    private fun runner(s: OrtSession) = Runner { input, shape ->
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { t ->
            s.run(mapOf(s.inputNames.first() to t)).use { r ->
                val o = r.get(0) as OnnxTensor
                val buf = o.floatBuffer
                FloatArray(buf.remaining()).also { buf.get(it) } to o.info.shape
            }
        }
    }

    private fun load(f: File): Img {
        val i = ImageIO.read(f) ?: error("okunamadı: $f")
        val px = i.getRGB(0, 0, i.width, i.height, null, 0, i.width)
        for (k in px.indices) px[k] = px[k] and 0xFFFFFF
        return Img(i.width, i.height, px)
    }

    private val known: (String) -> Boolean = { Dictionary.known(it) }

    /** Sonrası adımlarının aday birleşimleri; hepsi aynı satırlardan hesaplanır. */
    private val variants: List<Pair<String, (List<PaddlePipeline.Line>) -> String>> = listOf(
        "ham" to { l -> l.joinToString("\n") { it.text } },
        "temizle" to { l -> TextCleaner.clean(l.joinToString("\n") { it.text }) },
        "temizle+düzelt" to { l -> PageText.correct(TextCleaner.clean(l.joinToString("\n") { it.text }), known) },
        "balon+temizle" to { l -> balloons(l).joinToString("\n") { TextCleaner.clean(it) } },
        "balon+temizle+düzelt" to { l -> balloons(l).joinToString("\n") { PageText.correct(TextCleaner.clean(it), known) } },
        // telefondaki yol (en iyi)
        PHONE to { l -> PaddlePage.balloons(l, known).joinToString("\n") { it.second.first } },
    )

    private fun balloons(lines: List<PaddlePipeline.Line>): List<String> {
        val groups = PageText.group(lines.map { it.box })
        return PageText.order(groups).map { g ->
            val box = groups[g]
            lines.filter { (it.box.l + it.box.r) / 2 in box.l..box.r && (it.box.t + it.box.b) / 2 in box.t..box.b }
                .joinToString("\n") { it.text }
        }
    }

    /**
     * -Pengine=paddle: bütün adımlar yan yana. Yalnız -Psamples=1 / baseline (yayın kontrolü): hazır model, telefon
     * yolu, ölçüm sayfaları; baseline-paddle.tsv'ye göre ortalama 2, tek sayfa 15 puandan fazla düşerse başarısız.
     */
    @Test fun paddle() {
        val mode = System.getProperty("puzyr.samples").orEmpty()
        val explore = System.getProperty("puzyr.engine") == "paddle"
        val gate = !explore && (mode == "1" || mode == "baseline") &&
            System.getProperty("puzyr.split").orEmpty().isBlank() && System.getProperty("puzyr.tessdata").orEmpty().isBlank()
        assumeTrue("PaddleOCR ölçümü istenmedi", explore || gate)
        val variants = if (gate) variants.filter { it.first == PHONE } else variants
        Dictionary.loadFrom(File(root, "app/src/main/assets/dict"))
        val assets = File(root, "app/src/main/assets/paddle")
        val custom = System.getProperty("puzyr.recmodel").orEmpty().let { if (it.isBlank()) null else File(it).let { f -> if (f.isAbsolute) f else File(root, it) } }
        val rec = session(custom ?: File(assets, "rec.onnx"))
        val minWidth = rec.metadata.customMetadata["puzyr.min_width"]?.toInt() ?: 480
        val chars = File(assets, "chars.txt").readLines()
        val pipeline = PaddlePipeline(runner(session(File(assets, "det.onnx"))), runner(rec), chars, minWidth)

        val s = SamplesTest()
        val truth = s.parseTranscripts(File(dir, "transcripts.txt").readText())
        val split = if (gate) "test" else System.getProperty("puzyr.split").orEmpty()
        val parts = Split.load(dir, truth.keys)
        val files = s.mapFiles(truth.keys.toList()).filter { split.isBlank() || parts[it.first] == split }
        println("PaddleOCR: ${files.size} sayfa, okuma modeli ${custom?.name ?: "rec.onnx"}, en küçük genişlik $minWidth")

        val started = System.currentTimeMillis()
        val scores = files.map { (name, file) ->
            val lines = pipeline.lines(load(file))
            name to variants.map { SamplesTest.score(name, truth.getValue(name), it.second(lines)) }
        }
        val report = buildString {
            append("görüntü\t").append(variants.joinToString("\t") { it.first }).append('\n')
            scores.forEach { (n, v) -> append(n).append('\t').append(v.joinToString("\t") { pct(it.f1) }).append('\n') }
        }
        val tag = (if (custom == null) "" else "-model") + (if (split.isBlank()) "" else "-$split")
        File(dir, "report-paddle${if (gate) "-gate" else tag}.tsv").writeText(report)
        println("%-24s %7s %7s %7s".format("adım", "bulma", "isabet", "F1"))
        variants.forEachIndexed { i, v ->
            println("%-24s %7s %7s %7s".format(v.first, pct(scores.map { it.second[i].recall }.average()),
                pct(scores.map { it.second[i].precision }.average()), pct(scores.map { it.second[i].f1 }.average())))
        }
        println("Süre: ${(System.currentTimeMillis() - started) / 1000} sn")
        if (gate) compare(File(dir, "baseline-paddle.tsv"), report, scores.map { it.first to it.second[0].f1 }, mode)
    }

    private fun compare(baseFile: File, report: String, now: List<Pair<String, Double>>, mode: String) {
        if (mode == "baseline" || !baseFile.exists()) {
            baseFile.writeText(report)
            println("PaddleOCR karşılaştırma noktası kaydedildi: $baseFile")
            return
        }
        val base = baseFile.readLines().drop(1).associate { l -> l.split('\t').let { it[0] to it[1].toDouble() / 100 } }
        val common = now.filter { it.first in base }
        val before = common.map { base.getValue(it.first) }.average()
        val after = common.map { it.second }.average()
        val worse = common.filter { it.second < base.getValue(it.first) - 0.15 }
        println("PaddleOCR önceki ortalama F1 ${pct(before)} → şimdi ${pct(after)} (${common.size} sayfa)")
        worse.forEach { println("  KÖTÜLEŞTİ: ${it.first} ${pct(base.getValue(it.first))} → ${pct(it.second)}") }
        if (after < before - 0.02 || worse.isNotEmpty()) fail("PaddleOCR okuma kalitesi düştü: ${pct(before)} → ${pct(after)}")
    }

    private fun pct(d: Double) = "%.1f".format(java.util.Locale.ROOT, d * 100)
}
