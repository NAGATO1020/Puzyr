package app.puzyr.translate

/**
 * Rusçayı Türkçe harflerle yazar: Rusça → IPA ([Phonetics], kural tabanlı, yapay zeka yok) → Türkçe harf.
 * Vurgulu hece BÜYÜK harf: "zdrAstvuyte". Vurgu bilgisi sözlükten gelir; "ё" ve tek heceli kelimeler kendiliğinden.
 */
object Translit {
    /** IPA sesi → Türkçe yazım; uzun olanlar önce eşleşir. */
    private val sounds = listOf(
        "t͡s" to "ts", "t͡ɕ" to "ç", "ɕː" to "şç",
        "ʲa" to "ya", "ʲə" to "ya", "ʲo" to "yo", "ʲu" to "yu", "ʲ" to "'",
        "b" to "b", "v" to "v", "ɡ" to "g", "d" to "d", "ʐ" to "j", "z" to "z", "j" to "y", "k" to "k",
        "ɫ" to "l", "m" to "m", "n" to "n", "p" to "p", "r" to "r", "s" to "s", "t" to "t", "f" to "f",
        "x" to "h", "ʂ" to "ş",
        "a" to "a", "ɐ" to "a", "ə" to "a", "o" to "o", "u" to "u", "i" to "i", "ɪ" to "i", "ɨ" to "ı",
        "ɛ" to "e", "e" to "e",
    )

    /** [knownStress]: sözlükten gelen vurgu konumu (-1 = bilinmiyor). */
    fun word(w: String, knownStress: Int = -1): String = fromIpa(Phonetics.ipa(w, knownStress))

    private fun fromIpa(ipa: String): String {
        val out = StringBuilder()
        var i = 0
        var stress = false
        while (i < ipa.length) {
            if (ipa.startsWith(Phonetics.STRESS, i)) { stress = true; i++; continue }
            val m = sounds.firstOrNull { ipa.startsWith(it.first, i) }
            if (m == null) { out.append(ipa[i]); i++; continue }
            var s = m.second
            // vurgu işaretinden sonraki ilk sesli büyük harf
            val v = s.indexOfLast { it in "aeiouı" }
            if (stress && v >= 0) {
                val up = when (s[v]) { 'ı' -> 'I'; 'i' -> 'İ'; else -> s[v].uppercaseChar() }
                s = s.substring(0, v) + up + s.substring(v + 1)
                stress = false
            }
            out.append(s)
            i += m.first.length
        }
        return out.toString()
    }

    /** Bütün metni çevirir; noktalama ve boşluklar korunur. */
    fun text(t: String, stressOf: (String) -> Int = { -1 }): String =
        Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*").replace(t) { word(it.value, stressOf(it.value)) }
}
