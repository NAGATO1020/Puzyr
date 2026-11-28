package app.puzyr.ocr

/**
 * OCR çıktısını okunur hale getirir (yapay zeka değil, kurallar):
 * - satır sonu tirelerini birleştirir: "СЛО-\nВО" → "СЛОВО"
 * - baloncuk içi satırları tek cümleye bağlar
 * - Kiril kelimelerin içine karışan Latin benzerlerini düzeltir (A→А, 0→О…)
 * - TAMAMI BÜYÜK HARF ise cümle düzenine çevirir
 */
object TextCleaner {
    private val latinToCyr = mapOf(
        'A' to 'А', 'B' to 'В', 'C' to 'С', 'E' to 'Е', 'H' to 'Н', 'K' to 'К', 'M' to 'М',
        'O' to 'О', 'P' to 'Р', 'T' to 'Т', 'X' to 'Х', 'Y' to 'У', '0' to 'О', '3' to 'З', '6' to 'Б',
        'a' to 'а', 'c' to 'с', 'e' to 'е', 'o' to 'о', 'p' to 'р', 'x' to 'х', 'y' to 'у',
    )

    fun isCyr(c: Char) = c in 'А'..'я' || c == 'Ё' || c == 'ё'

    fun clean(raw: String): String {
        var t = raw.replace('\r', '\n')
        // satır sonu tiresi: harf + tire + satır sonu + harf
        t = Regex("(\\p{L})[-‐–]\\s*\\n\\s*(\\p{L})").replace(t) { it.groupValues[1] + it.groupValues[2] }
        // paragrafları koru, tek satır sonlarını boşluk yap
        t = t.split(Regex("\\n\\s*\\n")).joinToString("\n\n") { it.replace(Regex("\\s*\\n\\s*"), " ") }
        // Kiril metin: en az bir Kiril harf var ve Latin harflerin hepsi Kiril'e benzeyenlerden
        val cyrText = t.any { isCyr(it) } && t.filter { it in 'A'..'Z' || it in 'a'..'z' }.all { it in latinToCyr }
        t = t.split(Regex("(?<=\\s)|(?=\\s)")).joinToString("") { fixWord(it, cyrText) }
        t = t.replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" ([,.!?…:;»)])"), "$1")
            .replace(Regex("([«(]) "), "$1")
            .replace(Regex("\\.{3}"), "…")
            .trim()
        // tek başına kalmış çöp karakterleri at (halftone lekeleri)
        t = t.lines().filter { line -> line.count { isCyr(it) } >= 1 }.joinToString("\n")
        if (mostlyUpper(t)) t = sentenceCase(t)
        return t
    }

    /** Kelimede Kiril harf çoğunluktaysa Latin benzerlerini Kiril yap. */
    private fun fixWord(w: String, cyrText: Boolean): String {
        val cyr = w.count { isCyr(it) }
        val letters = w.filter { it.isLetterOrDigit() }
        // metin Kiril ise, tamamen Latin benzerlerinden oluşan kelime de (KTO → КТО) düzeltilir
        if (cyr == 0 && !(cyrText && letters.isNotEmpty() && letters.all { it in latinToCyr || it.isDigit() } && letters.any { it.isLetter() })) return w
        val lookalike = w.count { it in latinToCyr }
        if (lookalike == 0) return w
        return w.map { latinToCyr[it] ?: it }.joinToString("")
    }

    private fun mostlyUpper(t: String): Boolean {
        val letters = t.filter { it.isLetter() }
        if (letters.length < 3) return false
        return letters.count { it.isUpperCase() } * 10 >= letters.length * 7
    }

    fun sentenceCase(t: String): String {
        val sb = StringBuilder(t.length)
        var start = true
        for (c in t) {
            if (c.isLetter()) {
                sb.append(if (start) c.uppercaseChar() else c.lowercaseChar())
                start = false
            } else {
                sb.append(c)
                if (c == '.' || c == '!' || c == '?' || c == '…' || c == '\n') start = true
            }
        }
        return sb.toString()
    }

    /** Kelimelere ayırır (sadece Kiril harfler ve kelime içi tire). */
    fun words(t: String): List<String> =
        Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*").findAll(t).map { it.value }.toList()
}
