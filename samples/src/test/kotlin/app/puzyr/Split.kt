package app.puzyr

import java.io.File
import java.util.zip.CRC32

/**
 * ocr-samples sayfalarının eğitim / ölçüm bölmesi. Aynı sayfa hem eğitimde hem ölçümde olamaz.
 *
 * Kural: CRC32(sayfa adı) % 10 < 7 → eğitim (~%70), aksi halde ölçüm (~%30). Sonuç ocr-samples/split.tsv'ye yazılır
 * ve oradan okunur: listedeki sayfaların yeri bir daha değişmez, yeni sayfa eklenince sadece o sayfaya kural uygulanır.
 */
object Split {
    const val TRAIN = "train"
    const val TEST = "test"

    fun of(name: String): String {
        val c = CRC32(); c.update(name.toByteArray(Charsets.UTF_8))
        return if (c.value % 10 < 7) TRAIN else TEST
    }

    /** split.tsv'yi okur, eksik sayfaları kurala göre ekler. Dönüş: sayfa → train/test. */
    fun load(dir: File, names: Collection<String>): Map<String, String> {
        val f = File(dir, "split.tsv")
        val m = linkedMapOf<String, String>()
        if (f.exists()) f.readLines().filter { '\t' in it && !it.startsWith("#") }.forEach { l -> l.split('\t').let { m[it[0]] = it[1] } }
        val added = names.filter { it !in m }
        if (added.isNotEmpty() || !f.exists()) {
            added.forEach { m[it] = of(it) }
            f.writeText("# sayfa\tbölme (train: eğitim, test: ölçüm). Kural: Split.kt. Var olan satırları değiştirme.\n" +
                m.entries.joinToString("") { "${it.key}\t${it.value}\n" })
            println("split.tsv: ${added.size} yeni sayfa eklendi")
        }
        return m
    }
}
