package app.puzyr.ai

import android.content.Context
import app.puzyr.dict.Dictionary
import app.puzyr.ocr.PageText
import app.puzyr.ocr.TextCleaner
import app.puzyr.translate.Translator

/**
 * Uyarlanmış (kelime kelime olmayan) çeviri + deyim, argo, atasözü, kültürel gönderme, ses efekti notları.
 * Sıra: telefondaki model → Gemini → Groq → OpenRouter (anahtarı girilmiş olanlar).
 *
 * Telefondaki küçük model Qwen3-4B en iyi İngilizce yazar; Türkçe/Fransızca yazınca saçmalıyor.
 * Bu yüzden ona İngilizce yazdırılır, sonra ML Kit İngilizce → hedef dil çevirir. Gemma 3n doğrudan hedef dilde yazar.
 * Cevap kalıba uymazsa (format yok, Rusça yazmış…) kabul edilmez, sıradaki kaynak denenir.
 */
object Notes {
    /** [fixed]: yapay zekanın OCR harf hatalarını düzelttiği Rusça (sözlük kontrolünden geçtiyse), yoksa null. */
    data class Result(val natural: String?, val notes: List<String>, val source: String, val fixed: String? = null)

    /** Tüm ekran cevabı: baloncuk çevirileri, (varsa) düzeltilmiş Rusçalar, kaynak. */
    data class Balloons(val tr: List<String>, val fixed: List<String?>, val source: String)

    /** Sözlük kontrollü düzeltme (sözlük yüklü değilse düzeltme kabul edilmez). */
    private fun guard(orig: String, fixed: String?): String? =
        if (!Dictionary.ready) null else PageText.acceptFix(orig, fixed) { Dictionary.lookup(it).isNotEmpty() }

    private val langName = mapOf("tr" to "Turkish", "en" to "English", "fr" to "French")

    /** Bütün modellere (telefondaki ve buluttaki) aynı kurallar öğretilir. */
    private const val SYSTEM =
        "You are a professional comic book translator from Russian.\n" +
            "Rules:\n" +
            "1. Translate the MEANING, never word by word. The line must sound like something a native speaker " +
            "would really say in a comic.\n" +
            "2. Keep the tone: slang stays slang, a swear word becomes an equivalent swear word, polite stays polite.\n" +
            "3. Russian idioms become an equivalent idiom of the target language, or plain words with the same meaning.\n" +
            "4. Names of people and places stay as they are; do not translate them.\n" +
            "5. A sound effect becomes the sound effect a reader of the target language would expect.\n" +
            "6. Never write in Russian, except in the corrected Russian text and when quoting Russian words inside a note.\n" +
            "7. Never invent idioms or meanings. If a line is plain, give no note.\n" +
            "8. Follow the answer format exactly. Write nothing before or after it.\n" +
            "9. The Russian text was read from a comic by OCR and may contain letter mistakes " +
            "(Ш/Щ, И/Й, Н/П, Ь/Ъ/Б, З/Э, two words glued together). Fix only such letter mistakes, " +
            "using the meaning of the sentence. Never rephrase, never add or remove words."

    /** Tek kelimelik baloncuk (isim, ünlem…) için yapay zekaya gerek yok: sözlük ve çeviri yeter. */
    fun worthAsking(ru: String) = TextCleaner.words(ru).size >= 2

    /** Örnekler hedef dilde: İngilizce örnek görünce model notları İngilizce yazıyordu. */
    private class Example(val literally: String, val tr: String, val note: String, val b1: String, val b2: String)

    private val examples = mapOf(
        "en" to Example("literally", "Break a leg!", "\"neither down nor feather\" → \"good luck\" (old hunters' saying)",
            "No way!", "You're something else…"),
        "fr" to Example("littéralement", "Bonne chance !", "\"ni duvet ni plume\" → \"bonne chance\" (vieux dicton de chasseurs)",
            "Sans blague !", "T'es vraiment incroyable…"),
        "tr" to Example("kelimesi kelimesine", "Bol şans!", "\"ne hav ne tüy\" → \"bol şans\" (eski avcı sözü)",
            "Hadi canım!", "Sen de amma adamsın…"),
    )

    /** Dil kuralı: bütün kelimeler hedef dilde, başka dil karışmaz. */
    private fun onlyRule(l: String) =
        "Write every word of the translations and notes in $l. Never mix in words from Spanish, Italian, Portuguese, " +
            "German, English, Turkish or any other language (except the Russian quoted inside «»).\n"

    /** Dil kontrolünden geçemeyen cevaptan sonra aynı modele giden düzeltme isteği. */
    fun retryNote(words: List<String>, out: String): String {
        val l = langName[out] ?: "English"
        return "\n\nYour previous answer was rejected: these words are not $l: ${words.take(6).joinToString(", ")}. " +
            "Write the whole answer again in exactly the same format, every word in $l."
    }

    fun prompt(ru: String, machine: String?, out: String): String {
        val l = langName[out] ?: "English"
        val ex = examples[out] ?: examples.getValue("en")
        return buildString {
            append("Example\n")
            append("Russian: «Ни пуха нп пера!»\n")
            append("RUSSIAN: Ни пуха ни пера!\n")
            append("TRANSLATION: ").append(ex.tr).append("\n")
            append("NOTE: «ни пуха ни пера» = ").append(ex.literally).append(" ").append(ex.note).append("\n\n")
            append("Now translate this line\n")
            append("Russian: «").append(ru).append("»\n")
            if (!machine.isNullOrBlank()) append("Rough machine translation (may be wrong): «").append(machine).append("»\n")
            append("Answer in ").append(l).append(", in exactly this format:\n")
            append("RUSSIAN: <the same Russian line with only the OCR letter mistakes fixed; if nothing is wrong, copy it unchanged>\n")
            append("TRANSLATION: <one natural line in $l, same tone; slang stays slang>\n")
            append("NOTE: <only for an idiom, slang, proverb, cultural reference, wordplay, swear word or sound effect: ")
            append("«Russian words» = ").append(ex.literally).append(" \"…\" → real meaning, written in $l>\n")
            append("At most 2 NOTE lines. If there is nothing special, write exactly: NOTE: -\n")
            append(onlyRule(l))
        }
    }

    fun balloonPrompt(lines: List<String>, out: String): String {
        val l = langName[out] ?: "English"
        val ex = examples[out] ?: examples.getValue("en")
        return buildString {
            append("Example\n")
            append("1: «Да ладно!»\n2: «Ну ты даёшъ…»\n")
            append("1: Да ладно! => ").append(ex.b1).append("\n2: Ну ты даёшь… => ").append(ex.b2).append("\n\n")
            append("Now these speech balloons from one comic page, in reading order. They are one conversation: ")
            append("use the context to choose the right meaning.\n")
            lines.forEachIndexed { i, s -> append(i + 1).append(": «").append(s).append("»\n") }
            append("\nAnswer in ").append(l).append(". One line per balloon, in exactly this format:\n")
            lines.indices.forEach { append(it + 1).append(": <Russian with only OCR letter mistakes fixed> => <natural $l translation>\n") }
            append(onlyRule(l))
        }
    }

    /**
     * Dil kontrolü (tek cümle). Çeviride yabancı kelime varsa [WrongLanguage]. Notlarda varsa: [last] değilse
     * yine [WrongLanguage] (model düzeltsin), son denemede o notlar atılır (asıl iş çeviri).
     */
    fun checkLanguage(r: Result, lang: String, last: Boolean): Result {
        val bad = LangCheck.foreign(r.natural.orEmpty(), lang)
        if (bad.isNotEmpty()) throw WrongLanguage(bad)
        val noteBad = r.notes.flatMap { LangCheck.foreign(it, lang) }.distinct()
        if (noteBad.isEmpty()) return r
        if (!last) throw WrongLanguage(noteBad)
        return r.copy(notes = r.notes.filter { LangCheck.foreign(it, lang).isEmpty() })
    }

    /** Geçmişten gelen kayıt: çevirisi başka dil karışıksa kullanılmaz (yeniden sorulur), yabancı notlar atılır. */
    fun checkedCache(r: Result?, lang: String): Result? =
        r?.let { runCatching { checkLanguage(it, lang, last = true) }.getOrNull() }

    /** Kiril harf oranı: modelin Rusça yazıp yazmadığını anlamak için. */
    fun cyrRatio(s: String): Double {
        val letters = s.count { it.isLetter() }
        if (letters == 0) return 0.0
        return s.count { it in 'А'..'я' || it == 'Ё' || it == 'ё' }.toDouble() / letters
    }

    fun parse(text: String, source: String): Result {
        var natural: String? = null
        var fixed: String? = null
        val notes = mutableListOf<String>()
        for (raw in text.lines()) {
            val line = raw.trim().trimStart('*', '-', '•', ' ').trim()
            when {
                line.startsWith("RUSSIAN:", true) -> fixed = line.substringAfter(':').trim().trim('«', '»', '"').ifBlank { null }
                line.startsWith("TRANSLATION:", true) -> natural = line.substringAfter(':').trim().trim('«', '»', '"').ifBlank { null }
                line.startsWith("NOTE:", true) -> line.substringAfter(':').trim().let { if (it.isNotBlank() && it != "-") notes += it }
                natural != null && line.isNotBlank() && notes.isNotEmpty() -> notes[notes.size - 1] = notes.last() + " " + line
            }
        }
        return Result(natural, notes.take(3), source, fixed)
    }

    /** Kalıba uyuyor mu? Çeviri yoksa ya da Rusça yazılmışsa reddedilir; Rusça not satırları atılır. */
    fun validate(r: Result): Result? {
        val n = r.natural ?: return null
        if (cyrRatio(n) > 0.3) return null
        return r.copy(notes = r.notes.filter { cyrRatio(it) < 0.5 }.take(2))
    }

    fun parseBalloons(text: String, count: Int): List<String>? = parseBalloonsFull(text, count)?.map { it.second }

    /**
     * "N: <düzeltilmiş Rusça> => <çeviri>" satırları. Model "=>" yazmadıysa satırın tamamı çeviri sayılır
     * (düzeltme yok). Dönüş: (düzeltilmiş Rusça ya da null, çeviri) — her baloncuk için, sırayla.
     */
    fun parseBalloonsFull(text: String, count: Int): List<Pair<String?, String>>? {
        val m = mutableMapOf<Int, Pair<String?, String>>()
        fun clean(s: String) = s.trim().trim('*', ' ', '«', '»', '"').trim()
        for (raw in text.lines()) {
            val g = Regex("""^\s*\**(\d+)\**\s*[:.)\-]\s*(.+)$""").find(raw) ?: continue
            val i = g.groupValues[1].toInt()
            val body = g.groupValues[2]
            val k = body.indexOf("=>")
            val pair = if (k >= 0) clean(body.substring(0, k)).ifBlank { null } to clean(body.substring(k + 2))
            else null to clean(body)
            if (i in 1..count && pair.second.isNotBlank() && i !in m) m[i] = pair
        }
        if (m.size < count) return null
        val list = (1..count).map { m.getValue(it) }
        if (list.any { cyrRatio(it.second) > 0.3 }) return null
        return list
    }

    /**
     * Kullanılabilir kaynaklar, denenecek sırayla.
     * İnternet varsa (ve "önce bulut" açıksa) bulut başta: Gemini çok daha iyi çevirir.
     * İnternet yoksa telefondaki model başta; bulut sona kalır (zaten çalışmaz).
     */
    fun sources(ctx: Context): List<String> {
        val local = if (LocalLlm.installed(ctx) && useLocal(ctx)) listOf("local") else emptyList()
        val cloud = if (useCloud(ctx)) Cloud.PROVIDERS.filter { Cloud.key(ctx, it) != null }.map { it.id } else emptyList()
        return if (cloudFirst(ctx) && online(ctx)) cloud + local else local + cloud
    }

    /** Gerçekten internete çıkabilen bir bağlantı var mı. */
    fun online(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    fun cloudFirst(ctx: Context) = prefs(ctx).getBoolean("aiCloudFirst", true)
    fun sendImage(ctx: Context) = prefs(ctx).getBoolean("aiImage", true)

    /** Gemini'ye gidecek resim: uzun kenar en çok [maxSide] px, JPEG %80 (istek küçük kalsın). */
    fun jpeg(b: android.graphics.Bitmap, maxSide: Int = 1280): ByteArray {
        val k = maxSide.toFloat() / maxOf(b.width, b.height)
        val s = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b
        val out = java.io.ByteArrayOutputStream()
        s.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
        if (s !== b) s.recycle()
        return out.toByteArray()
    }

    /** Resim varken isteğe eklenen satır: OCR metnini resimle karşılaştır. */
    private fun imageNote(page: Boolean) =
        if (page) "The comic page image is attached. The numbered lines are what OCR read from its balloons. " +
            "Check every word against the image and fix the letters OCR got wrong.\n\n"
        else "The image of this speech balloon is attached. Check every word OCR read against the image " +
            "and fix the letters OCR got wrong.\n\n"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE)
    fun useLocal(ctx: Context) = prefs(ctx).getBoolean("aiLocal", true)
    fun useCloud(ctx: Context) = prefs(ctx).getBoolean("aiCloud", true)
    fun auto(ctx: Context) = prefs(ctx).getBoolean("aiAuto", false)
    fun set(ctx: Context, k: String, v: Boolean) = prefs(ctx).edit().putBoolean(k, v).apply()

    private fun label(ctx: Context, s: String) = if (s == "local") LocalLlm.name(ctx) else Cloud.PROVIDERS.first { it.id == s }.label

    /**
     * Kaynakları sırayla dener. [out]: modelin yazacağı dil (telefondaki model: hep İngilizce).
     * [accept] cevabı kabul ederse sonucu döndürür; etmezse sıradaki kaynak.
     * Dil kontrolü ([WrongLanguage]): aynı kaynağa yabancı kelimeler söylenip bir kez daha sorulur
     * ([accept]'in last=true denemesi); yine olmazsa sıradaki kaynak. Kontrolsüz cevap gösterilmez.
     */
    private suspend fun <T> run(
        ctx: Context, lang: String, maxTokens: Int, onTry: (String) -> Unit,
        user: (out: String) -> String, accept: suspend (text: String, out: String, label: String, last: Boolean) -> T?,
        image: ByteArray? = null, page: Boolean = false,
    ): T {
        val list = sources(ctx)
        if (list.isEmpty()) error("Yapay zeka kaynağı yok. Ana ekran › Yapay zeka: modeli indir ya da bir anahtar gir.")
        var last: Throwable? = null
        var lastLabel: String? = null
        for (s in list) {
            val lb = label(ctx, s)
            // önceki kaynak olmadıysa nedeni de görünsün ("Gemma 3n · Google Gemini olmadı: …")
            onTry(if (last != null && lastLabel != null) "$lb · $lastLabel olmadı: ${last.message.orEmpty().take(60)}" else lb)
            lastLabel = lb
            // Qwen İngilizce yazar (ML Kit çevirir); Gemma ve bulut modelleri doğrudan hedef dilde
            val out = if (s == "local" && !LocalLlm.selected(ctx).direct) "en" else lang
            val r = runCatching {
                // resim sadece Gemini'ye (ayar açıksa); diğerleri yalnız metin
                val img = image?.takeIf { s == "gemini" && sendImage(ctx) }
                suspend fun call(extra: String) = if (s == "local") LocalLlm.ask(ctx, SYSTEM, user(out) + extra, maxTokens)
                else Cloud.ask(ctx, Cloud.PROVIDERS.first { it.id == s }, SYSTEM,
                    (if (img != null) imageNote(page) else "") + user(out) + extra, maxTokens, img)
                val first = try {
                    accept(call(""), out, lb, false)
                } catch (e: WrongLanguage) {
                    onTry("$lb · ${e.message}")
                    try {
                        accept(call(retryNote(e.words, out)), out, lb, true)
                    } catch (e2: WrongLanguage) {
                        throw IllegalStateException("$lb ${e2.message}")
                    }
                }
                first ?: error("$lb anlamsız cevap verdi")
            }
            r.onSuccess { return it }
            last = r.exceptionOrNull() ?: last
        }
        throw last ?: IllegalStateException("Boş cevap")
    }

    /** Tek cümle: uyarlanmış çeviri + notlar. */
    suspend fun ask(ctx: Context, ru: String, machine: String?, lang: String, image: ByteArray? = null, onTry: (String) -> Unit = {}): Result =
        run(ctx, lang, 320, onTry, image = image, page = false,
            user = { out -> prompt(ru, machine?.takeIf { out == lang }, out) },
            accept = { text, out, lb, last ->
                validate(parse(text, lb))?.let { r0 ->
                    val r = checkLanguage(r0, out, last).copy(fixed = guard(ru, r0.fixed))
                    if (out == lang) r
                    else r.copy(
                        natural = r.natural?.let { Translator.fromEnglish(it, lang) },
                        notes = r.notes.map { Translator.fromEnglish(it, lang) },
                    )
                }
            },
        )

    /** Tüm ekran: bütün baloncuklar tek konuşma olarak, bağlama göre uyarlanmış çeviri (+ OCR düzeltmesi). */
    suspend fun askBalloons(ctx: Context, lines: List<String>, lang: String, image: ByteArray? = null, onTry: (String) -> Unit = {}): Balloons =
        run(ctx, lang, (lines.size * 110 + 40).coerceAtMost(1600), onTry, image = image, page = true,
            user = { out -> balloonPrompt(lines, out) },
            accept = { text, out, lb, _ ->
                parseBalloonsFull(text, lines.size)?.let { list ->
                    val tr = list.map { it.second }
                    val bad = tr.flatMap { LangCheck.foreign(it, out) }.distinct()
                    if (bad.isNotEmpty()) throw WrongLanguage(bad)
                    Balloons(
                        if (out == lang) tr else tr.map { Translator.fromEnglish(it, lang) },
                        list.mapIndexed { i, p -> guard(lines[i], p.first) },
                        lb,
                    )
                }
            },
        )
}
