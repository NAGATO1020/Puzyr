package app.puzyr.store

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * OCR eğitim verisi (1.0 için): kullanıcı yanlış okunan metni düzeltince
 * baloncuk görüntüsü + doğru metin + OCR'ın okuduğu saklanır. Tesseract ince ayarı bu çiftlerle yapılır.
 * Biçim: training/<zaman>.png ve <zaman>.gt.txt (Tesseract "ground truth" adlandırması) + <zaman>.json
 */
object Training {
    fun dir(ctx: Context) = File(ctx.filesDir, "training").apply { mkdirs() }

    fun save(ctx: Context, image: Bitmap, ocr: String, corrected: String) {
        if (corrected.isBlank() || corrected == ocr) return
        val base = "s" + System.currentTimeMillis()
        val d = dir(ctx)
        File(d, "$base.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(d, "$base.gt.txt").writeText(corrected.trim() + "\n")
        File(d, "$base.json").writeText(JSONObject().put("ocr", ocr).put("corrected", corrected).toString())
    }

    fun count(ctx: Context) = dir(ctx).listFiles { f -> f.name.endsWith(".gt.txt") }?.size ?: 0

    /** Hepsini tek zip dosyasına koyar (paylaşmak için). */
    fun zip(ctx: Context, out: File): File {
        out.parentFile?.mkdirs()
        ZipOutputStream(out.outputStream()).use { z ->
            dir(ctx).listFiles()?.sortedBy { it.name }?.forEach { f ->
                z.putNextEntry(ZipEntry("puzyr-ocr/" + f.name))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
        return out
    }
}
