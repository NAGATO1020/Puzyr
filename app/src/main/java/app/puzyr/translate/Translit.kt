package app.puzyr.translate

/**
 * Rusçayı Türkçe harflerle yazar (kural tabanlı, yapay zeka yok).
 * Vurgulu hece BÜYÜK harf: "zdrAstvuyte". Vurgusuz "o" → "a" (akanye) sadece vurgu biliniyorsa.
 * Vurgu bilgisi: "ё" her zaman vurguludur, tek heceli kelimeler, ve küçük bir sık kelime listesi.
 * Tam vurgu sözlüğü 0.3 sürümünde gelecek.
 */
object Translit {
    private const val VOWELS = "аеёиоуыэюя"

    /** Sık kelimelerin hazır okunuşu (vurgu + akanye + düzensiz okunuşlar). */
    private val common = mapOf(
        "здравствуйте" to "zdrAstvuyte", "здравствуй" to "zdrAstvuy", "привет" to "privyEt",
        "спасибо" to "spasİba", "пожалуйста" to "pajAlusta", "хорошо" to "haraşO", "конечно" to "kanyEşna",
        "что" to "ştO", "чтобы" to "ştObı", "что-то" to "ştO-ta", "его" to "yevO", "сегодня" to "sivOdnya",
        "ничего" to "niçevO", "кого" to "kavO", "него" to "nivO", "моего" to "mayevO", "твоего" to "tvayevO",
        "тебя" to "tibyA", "меня" to "minyA", "себя" to "sibyA", "она" to "anA", "оно" to "anO", "они" to "anİ",
        "очень" to "Oçin'", "можно" to "mOjna", "нужно" to "nUjna", "сейчас" to "siçAs", "теперь" to "tipyEr'",
        "почему" to "paçimU", "потому" to "patamU", "тоже" to "tOje", "только" to "tOl'ka", "когда" to "kagdA",
        "тогда" to "tagdA", "всегда" to "fsigdA", "никогда" to "nikagdA", "здесь" to "zdyes'", "это" to "Eta",
        "этого" to "Etava", "было" to "bIla", "была" to "bılA", "были" to "bIli", "может" to "mOjet",
        "хочу" to "haçU", "хочешь" to "hOçeş", "давай" to "davAy", "человек" to "çilavyEk", "люди" to "lyUdi",
        "время" to "vryEmya", "один" to "adİn", "одна" to "adnA", "много" to "mnOga", "ладно" to "lAdna",
        "просто" to "prOsta", "вообще" to "vaapşçe", "сколько" to "skOl'ka", "говорит" to "gavarİt",
        "говорю" to "gavaryU", "понимаю" to "panimAyu", "понял" to "pOnyal", "знаю" to "znAyu",
        "извините" to "izvinİte", "прости" to "prastİ", "да" to "da", "нет" to "nyet", "мама" to "mAma",
        "папа" to "pApa", "господи" to "gOspadi", "боже" to "bOje", "сразу" to "srAzu", "снова" to "snOva",
        "лучше" to "lUçşe", "хорошая" to "harOşaya", "хороший" to "harOşiy", "плохо" to "plOha",
    )

    /** [knownStress]: sözlükten gelen vurgu konumu (-1 = bilinmiyor). */
    fun word(w: String, knownStress: Int = -1): String {
        val lower = w.lowercase()
        common[lower]?.let { return it }
        val stress = if (knownStress in lower.indices && lower[knownStress] in VOWELS) knownStress else stressIndex(lower)
        val sb = StringBuilder()
        for (i in lower.indices) {
            val c = lower[i]
            val prev = if (i > 0) lower[i - 1] else ' '
            val afterVowelOrStart = i == 0 || prev in VOWELS || prev == 'ъ' || prev == 'ь'
            var s = when (c) {
                'а' -> "a"; 'б' -> "b"; 'в' -> "v"; 'г' -> "g"; 'д' -> "d"
                // vurgudan önceki vurgusuz е → i (ikanye): тебя → tibyA
                'е' -> (if (afterVowelOrStart) "y" else "") + (if (stress in 0..Int.MAX_VALUE && i < stress) "i" else "e")
                'ё' -> if (prev in "жшчщ") "o" else "yo"
                'ж' -> "j"; 'з' -> "z"; 'и' -> "i"; 'й' -> "y"; 'к' -> "k"; 'л' -> "l"; 'м' -> "m"; 'н' -> "n"
                'о' -> if (stress >= 0 && i != stress) "a" else "o"
                'п' -> "p"; 'р' -> "r"; 'с' -> "s"; 'т' -> "t"; 'у' -> "u"; 'ф' -> "f"; 'х' -> "h"
                'ц' -> "ts"; 'ч' -> "ç"; 'ш' -> "ş"; 'щ' -> "şç"; 'ъ' -> ""; 'ы' -> "ı"
                'ь' -> "'"; 'э' -> "e"; 'ю' -> "yu"; 'я' -> "ya"
                '-' -> "-"
                else -> c.toString()
            }
            if (i == stress) s = upperVowel(s)
            sb.append(s)
        }
        return sb.toString()
    }

    /** Vurgulu sesli harfin konumu; bilinmiyorsa -1. */
    private fun stressIndex(w: String): Int {
        val yo = w.indexOf('ё')
        if (yo >= 0) return yo
        val vowels = w.indices.filter { w[it] in VOWELS }
        return if (vowels.size == 1) vowels[0] else -1
    }

    /** "ya" → "yA", "o" → "O": sadece sesli harfi büyüt. */
    private fun upperVowel(s: String): String {
        val i = s.indexOfLast { it in "aeiouı" }
        if (i < 0) return s
        val up = if (s[i] == 'ı') 'I' else if (s[i] == 'i') 'İ' else s[i].uppercaseChar()
        return s.substring(0, i) + up + s.substring(i + 1)
    }

    /** Bütün metni çevirir; noktalama ve boşluklar korunur. */
    fun text(t: String, stressOf: (String) -> Int = { -1 }): String =
        Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*").replace(t) { word(it.value, stressOf(it.value)) }
}
