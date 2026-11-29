package app.puzyr.ocr.paddle

import app.puzyr.ocr.PageText
import app.puzyr.ocr.TextCleaner
import kotlin.math.roundToInt

/**
 * Tüm sayfa: satırlar baloncuklara birleştirilir, okuma sırasına konur, temizlenir; Rusça olmayanlar (efekt,
 * saat, reklam) elenir. Bilgisayar ölçümünde en iyi birleşim (93 sayfa, eğitilmiş model: ham 84.0 → 88.4;
 * sözlük düzeltmesi puanı düşürdüğü için yok).
 */
object PaddlePage {
    /** Dönüş: (baloncuk kutusu, (metin, güven 0..100)), okuma sırasıyla. [known]: sözlük sorgusu. */
    fun balloons(lines: List<PaddlePipeline.Line>, known: (String) -> Boolean): List<Pair<PageText.Box, Pair<String, Int>>> {
        val groups = PageText.group(lines.map { it.box })
        return PageText.order(groups).mapNotNull { g ->
            val box = groups[g]
            val mine = lines.filter { (it.box.l + it.box.r) / 2 in box.l..box.r && (it.box.t + it.box.b) / 2 in box.t..box.b }
            val text = TextCleaner.clean(mine.joinToString("\n") { it.text })
            if (!PageText.isRussian(text, known)) null
            else box to (text to (mine.map { it.confidence }.average() * 100).roundToInt())
        }
    }
}
