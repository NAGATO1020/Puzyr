package app.puzyr.translate

/**
 * Rusça yazım + vurgu → IPA (standart Moskova telaffuzu, kural tabanlı). IPA kullanıcıya gösterilmez:
 * Türkçe harfli okunuş [Translit] tarafından bundan yazılır.
 *
 * Kurallar: vurgusuz seslilerin zayıflaması (akanye/ikanye), kelime sonunda sertleşme, ünsüz benzeşmesi,
 * -ого/-его → "ва", -тся/-ться → "ца", ж/ш/ц sonrası ы, okunmayan harfler, sık düzensiz kelimeler.
 * Vurgu bilinmiyorsa sesliler zayıflatılmaz.
 */
object Phonetics {
    const val STRESS = "ˈ"
    /** Vurgusu olmayan kelime (edat, ek): bütün sesliler zayıflar. */
    const val UNSTRESSED = -2
    private const val VOWELS = "аеёиоуыэюя"
    private val VOICED = mapOf('б' to 'п', 'в' to 'ф', 'г' to 'к', 'д' to 'т', 'ж' to 'ш', 'з' to 'с')
    private val VOICELESS = VOICED.entries.associate { it.value to it.key }
    private const val ALWAYS_VOICELESS = "хцчщ"

    private val consonants = mapOf(
        'б' to "b", 'в' to "v", 'г' to "ɡ", 'д' to "d", 'ж' to "ʐ", 'з' to "z", 'й' to "j", 'к' to "k", 'л' to "ɫ",
        'м' to "m", 'н' to "n", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'ф' to "f", 'х' to "x",
        'ц' to "t͡s", 'ч' to "t͡ɕ", 'ш' to "ʂ", 'щ' to "ɕː",
    )

    /** Yazımı okunuşundan ayrılan kelimeler: okunduğu gibi yazılmış hali (vurgu ' ile). */
    private val irregular = mapOf(
        "что" to "што'", "чтобы" to "што'бы", "что-то" to "што'-та", "конечно" to "канэ'шна", "скучно" to "ску'шна",
        "нарочно" to "наро'шна", "яичница" to "яи'шница", "сегодня" to "сиво'дня", "его" to "ево'",
        "здравствуйте" to "здра'ствуйтэ", "здравствуй" to "здра'ствуй", "пожалуйста" to "пажа'луста",
        "сейчас" to "сича'с", "сердце" to "сэ'рцы", "солнце" to "со'нцы",
    )

    /** -ого/-его ile bitip "г" okunan kelimeler. */
    private val hardG = setOf("много", "немного", "дорого", "недорого", "строго", "убого", "ого", "лего", "полого")

    private class Letter(var c: Char, val stressed: Boolean)

    /** [word]: Rusça kelime; [stress]: vurgulu seslinin konumu (-1: bilinmiyor). */
    fun ipa(word: String, stress: Int = -1): String {
        val lower = word.lowercase()
        irregular[lower]?.let { spelled ->
            // yazıldığı gibi okunur: ayrıca düzensizlik arama
            return fromLetters(letters(spelled.replace("'", ""), spelled.indexOf('\'') - 1), reduceFinalE = false, known = true)
        }
        val at = when {
            stress == UNSTRESSED -> -1
            'ё' in lower -> lower.indexOf('ё') // ё her zaman vurgulu
            stress in lower.indices && lower[stress] in VOWELS -> stress
            else -> lower.indices.filter { lower[it] in VOWELS }.singleOrNull() ?: -1
        }
        val l = letters(lower, at)
        spelling(lower, l)
        return fromLetters(l, reduceFinalE = stress != UNSTRESSED, known = stress == UNSTRESSED || l.any { it.stressed })
    }

    private fun letters(w: String, stress: Int) = w.mapIndexed { i, c -> Letter(c, i == stress) }.toMutableList()

    /** Yazım kuralları: ekler ve okunmayan/birleşen harfler. */
    private fun spelling(word: String, l: MutableList<Letter>) {
        // -ого / -его (ve -огося): г → в
        val stem = word.removeSuffix("ся")
        if ((stem.endsWith("ого") || stem.endsWith("его")) && stem !in hardG) l[stem.length - 2].c = 'в'
        // -тся / -ться → ца
        for (end in listOf("ться", "тся")) if (word.endsWith(end)) {
            val from = word.length - end.length
            val a = l[l.size - 1]
            while (l.size > from) l.removeAt(l.size - 1)
            l += Letter('ц', false); l += Letter('а', a.stressed)
            break
        }
        fun replace(old: String, new: String) {
            while (true) {
                val i = l.joinToString("") { it.c.toString() }.indexOf(old)
                if (i < 0) return
                repeat(old.length - new.length) { l.removeAt(i) }
                new.forEachIndexed { k, c -> l[i + k].c = c }
            }
        }
        replace("стн", "сн"); replace("здн", "зн"); replace("стл", "сл"); replace("вств", "ств")
        replace("рдц", "рц"); replace("лнц", "нц"); replace("сч", "щ"); replace("зч", "щ"); replace("жч", "щ")
        replace("дц", "ц"); replace("тц", "ц"); replace("гк", "хк"); replace("гч", "хч")
    }

    private fun fromLetters(l: List<Letter>, reduceFinalE: Boolean, known: Boolean): String {
        voicing(l)
        // vurgulu ses yoksa (UNSTRESSED) bütün sesliler vurgudan önce sayılır
        val first = l.indexOfFirst { it.stressed }.let { if (it < 0) l.size else it }
        val out = StringBuilder()
        // vurgu işareti hecenin başına: son ünlüden sonraki ilk sesten önce
        var syllable = 0
        for (i in l.indices) {
            val c = l[i].c
            val prev = if (i > 0) l[i - 1].c else ' '
            if (c !in VOWELS) {
                if (c == 'ь') { if (prev !in "жшчщ") out.append('ʲ') }
                else if (c != 'ъ') out.append(consonants[c] ?: c.toString())
                continue
            }
            val stressed = l[i].stressed
            if (stressed) out.insert(syllable, STRESS)
            val reduce = known && !stressed
            val hard = prev in "жшц"
            val soft = prev in "чщ"
            val iotated = c in "еёюя" && (i == 0 || prev in VOWELS || prev == 'ь' || prev == 'ъ')
            val afterConsonant = !iotated && i > 0
            val final = i == l.lastIndex
            if (iotated) out.append('j')
            val sound = when (c) {
                'а' -> if (!reduce) "a" else if (soft && !final) "ɪ" else if (i < first && first - i <= 2) "ɐ" else "ə"
                'о' -> if (!reduce) "o" else if (i == 0 || (i < first && l.subList(i + 1, first).none { it.c in VOWELS })) "ɐ" else "ə"
                'у' -> "u"
                'ы' -> "ɨ"
                'э' -> "ɛ"
                'и' -> if (hard) "ɨ" else "i"
                'ю' -> if (afterConsonant && !hard) "ʲu" else "u"
                'ё' -> if (afterConsonant && !hard && !soft) "ʲo" else "o"
                'е' -> when {
                    !reduce -> "ɛ"
                    hard -> "ɨ"
                    final && reduceFinalE -> "e"
                    else -> "ɪ"
                }
                'я' -> when {
                    !reduce -> if (afterConsonant && !soft) "ʲa" else "a"
                    final -> if (afterConsonant) "ʲə" else "ə"
                    else -> "ɪ"
                }
                else -> c.toString()
            }
            out.append(sound)
            syllable = out.length
        }
        return out.toString()
    }

    /** Sağdan sola: kelime sonunda sertleşme ve ünsüz benzeşmesi. Tek harfli edatlar (в, к, с) olduğu gibi kalır. */
    private fun voicing(l: List<Letter>) {
        if (l.size < 2) return
        var next = ' ' // bir sonraki ünsüz; ' ': kelime sonu, sesli ya da yumuşak ses
        var end = true
        for (i in l.indices.reversed()) {
            val c = l[i].c
            if (c == 'ь' || c == 'ъ') continue
            if (end && c in VOICED) l[i].c = VOICED.getValue(c)
            else if (c in VOICED && next != ' ' && (next in VOICELESS || next in ALWAYS_VOICELESS)) l[i].c = VOICED.getValue(c)
            else if (c in VOICELESS && next != 'в' && next in VOICED) l[i].c = VOICELESS.getValue(c)
            next = if (c in VOWELS) ' ' else l[i].c
            end = false
        }
    }
}
