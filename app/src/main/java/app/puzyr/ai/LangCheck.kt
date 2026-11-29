package app.puzyr.ai

import java.text.Normalizer

/**
 * Yapay zeka cevabı gerçekten seçilen dilde mi? (Gemini Fransızca çeviriye "pequeño" karıştırdı, 2026-11.)
 * İnternetsiz ve hızlı iki kontrol, bütün kaynaklar için aynı:
 *  1. Harfler: hedef dilin alfabesinde olmayan harf (ñ, ß, ã, ğ/ş/ı Fransızcada, Kiril, Çince…) → yabancı kelime.
 *  2. İşaret kelimeler: başka bir dilde çok sık geçen, hedef dilde olmayan kelimeler (muy, pero, the, vous, değil…).
 * «…» içi atlanır: notlarda Rusça (Fransızcada alıntı da) orada durur.
 * Tek kelimeye dayanır: aksansız tek bir yabancı kelimeyi (listede yoksa) kaçırabilir.
 */
object LangCheck {
    /** Hedef dilde a–z dışında izin verilen küçük harfler. */
    private val EXTRA = mapOf(
        "en" to "éèêëïçàâôü",          // café, naïve, façade… (ödünç kelimeler)
        "fr" to "àâæçéèêëîïôœùûüÿ",
        "tr" to "çğıöşüâîûi",
    )

    // Her dilin sık ve ayırt edici kelimeleri (küçük harf, aksansız yazılmış). Başka bir dilde de kelime olanlar
    // listeye alınmadı: pour (en), bu (fr: içti), ben (fr argo, en isim), hasta (tr), nada (en argo), ciao, ama, sen, var.
    private val MARKERS = mapOf(
        "en" to setOf("the", "you", "your", "with", "what", "this", "that", "were", "have", "literally", "meaning",
            "would", "should", "they", "there", "about", "just", "doesn't", "don't", "it's", "i'm", "you're"),
        "fr" to setOf("vous", "nous", "avec", "mais", "tres", "etre", "c'est", "quoi", "alors", "jamais",
            "toujours", "rien", "litteralement", "beaucoup", "aujourd'hui"),
        "tr" to setOf("bir", "degil", "icin", "cok", "gibi", "yok", "kelimesi", "simdi", "neden", "sey", "misin", "musun"),
        "es" to setOf("pequeno", "muy", "pero", "ahora", "bueno", "tambien", "porque", "siempre", "mucho", "cosa",
            "nunca", "estoy", "eres", "tengo", "quiero", "gracias", "hola", "aqui", "donde", "esta", "estas", "usted"),
        "it" to setOf("molto", "perche", "anche", "sono", "questo", "sempre", "niente", "grazie", "ragazzo", "adesso",
            "allora", "piccolo", "bene"),
        "pt" to setOf("nao", "voce", "obrigado", "muito", "agora"),
        "de" to setOf("nicht", "ich", "und", "das", "ist", "aber", "auch", "sehr", "danke"),
    )

    private val QUOTED = Regex("«[^»]*»")
    private val WORD = Regex("[\\p{L}'’]+")

    /** Hedef dilde olmayan kelimeler (boşsa metin temiz). [lang]: tr, en, fr. */
    fun foreign(text: String, lang: String): List<String> {
        val extra = EXTRA[lang] ?: return emptyList()
        val markers = MARKERS.filterKeys { it != lang }.values.flatten().toSet()
        val bad = LinkedHashSet<String>()
        for (m in WORD.findAll(QUOTED.replace(text, " "))) {
            val w = m.value.trim('\'', '’')
            if (w.isEmpty()) continue
            val letters = w.filter { it.isLetter() }
            if (letters.any { c -> val l = c.lowercaseChar(); l !in 'a'..'z' && l !in extra }) { bad += w; continue }
            if (norm(w) in markers) bad += w
        }
        return bad.toList()
    }

    /** küçük harf, aksansız, ı→i, ’→' */
    private fun norm(w: String): String =
        Normalizer.normalize(w.map { it.lowercaseChar() }.joinToString("").replace('’', '\'').replace('ı', 'i'), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
}

/** Cevap seçilen dilde değil; [words]: yabancı kelimeler (modele düzeltmesi için geri söylenir). */
class WrongLanguage(val words: List<String>) : IllegalStateException("istenen dilde yazmadı: ${words.take(4).joinToString(", ")}")
