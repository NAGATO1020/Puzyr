package app.puzyr.dict

import app.puzyr.dict.Dictionary.Analysis

/**
 * Dilbilgisini Türkçe eklerle benzeterek, sade anlatır. Yapay zeka yok: etiket → hazır cümle.
 * Örnek: тебя = "seni" (ты'nın -i hâli), найду = "bulacağım" (найти, ben, gelecek zaman).
 */
object Grammar {

    private val caseTr = mapOf(
        "nom" to "yalın hâl · özne (ev)",
        "gen" to "-in hâli · \"…nin\", \"yok\", sayı ve miktardan sonra (evin)",
        "dat" to "-e hâli · kime, nereye (eve)",
        "acc" to "-i hâli · nesne (evi)",
        "inst" to "ile hâli · araç, birlikte (evle)",
        "prep" to "-de hâli · в/на/о ile: içinde, üstünde, hakkında (evde)",
    )

    private val pronTr = mapOf(
        "я" to listOf("ben", "benim / beni", "bana", "beni", "benimle", "bende"),
        "ты" to listOf("sen", "senin / seni", "sana", "seni", "seninle", "sende"),
        "он" to listOf("o (erkek)", "onun / onu", "ona", "onu", "onunla", "onda"),
        "она" to listOf("o (kadın)", "onun / onu", "ona", "onu", "onunla", "onda"),
        "оно" to listOf("o (nesne)", "onun / onu", "ona", "onu", "onunla", "onda"),
        "мы" to listOf("biz", "bizim / bizi", "bize", "bizi", "bizimle", "bizde"),
        "вы" to listOf("siz", "sizin / sizi", "size", "sizi", "sizinle", "sizde"),
        "они" to listOf("onlar", "onların / onları", "onlara", "onları", "onlarla", "onlarda"),
        "себя" to listOf("kendi", "kendinin / kendini", "kendine", "kendini", "kendiyle", "kendinde"),
    )
    private val caseOrder = listOf("nom", "gen", "dat", "acc", "inst", "prep")

    private val genderTr = mapOf("m" to "eril", "f" to "dişil", "n" to "nötr", "pl" to "çoğul")
    private val personTr = mapOf(
        "sg1" to "ben", "sg2" to "sen", "sg3" to "o", "pl1" to "biz", "pl2" to "siz", "pl3" to "onlar",
    )

    /** Tek satırlık sade açıklama. */
    fun explain(a: Analysis): String {
        val l = a.lemma
        val t = a.tag
        return when (l.pos) {
            'p' -> pron(l.bare, t)
            'n' -> noun(l, t)
            'v' -> verb(l, t)
            'a' -> adj(t)
            else -> if (t == "lemma") "değişmeyen kelime" else ""
        }
    }

    private fun pron(lemma: String, t: String): String {
        val k = t.substringAfter('_')
        val i = caseOrder.indexOf(k)
        val tr = pronTr[lemma]?.getOrNull(i)
        val c = caseTr[k]?.substringBefore(" ·") ?: ""
        return if (tr != null) "\"$tr\" · $lemma, $c" else "zamir"
    }

    private fun noun(l: Dictionary.Lemma, t: String): String {
        val info = l.info.split(',')
        val g = genderTr[info.getOrNull(0)] ?: ""
        val gender = if (g.isNotEmpty()) "$g isim" else "isim"
        if (info.getOrNull(2) == "1") return "$gender · çekimsiz (hiç değişmez)"
        if (t == "lemma") return "$gender · sözlük biçimi (tekil, yalın)"
        val (num, k) = t.split('_').let { it[0] to it.getOrElse(1) { "" } }
        val n = if (num == "pl") "çoğul (-ler)" else "tekil"
        return "$gender · $n · ${caseTr[k] ?: k}"
    }

    private fun verb(l: Dictionary.Lemma, t: String): String {
        val info = l.info.split(',')
        val perf = info.getOrNull(0) == "perfective"
        val asp = if (perf) "bitmiş/tek sefer (perfektif)" else "süren/tekrarlanan (imperfektif)"
        val partner = info.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { " · çifti: $it" } ?: ""
        val form = when {
            t == "lemma" -> "mastar (-mak/-mek)"
            t.startsWith("presfut_") -> {
                val who = personTr[t.removePrefix("presfut_")] ?: ""
                if (perf) "$who · gelecek zaman (-acak)" else "$who · şimdiki zaman (-iyor)"
            }
            t == "past_m" -> "geçmiş zaman (-dı) · erkek tekil (o/ben/sen)"
            t == "past_f" -> "geçmiş zaman (-dı) · kadın tekil (o/ben/sen)"
            t == "past_n" -> "geçmiş zaman (-dı) · nötr tekil"
            t == "past_pl" -> "geçmiş zaman (-dı) · çoğul (biz/siz/onlar)"
            t == "imperative_sg" -> "emir · sen (yap!)"
            t == "imperative_pl" -> "emir · siz / kibar (yapın!)"
            else -> t
        }
        return "fiil · $form · $asp$partner"
    }

    private fun adj(t: String): String = when {
        t == "lemma" -> "sıfat · sözlük biçimi (eril, yalın)"
        t == "comparative" -> "sıfat · karşılaştırma (daha …)"
        t == "superlative" -> "sıfat · en … (üstünlük)"
        t.startsWith("short_") -> "sıfat · kısa biçim, yüklem olarak (… -dir) · ${genderTr[t.removePrefix("short_")] ?: ""}"
        t.startsWith("decl_") -> {
            val p = t.split('_')
            "sıfat · ${genderTr[p[1]] ?: p[1]} · ${caseTr[p.getOrElse(2) { "" }]?.substringBefore(" ·") ?: ""}"
        }
        else -> "sıfat"
    }
}
