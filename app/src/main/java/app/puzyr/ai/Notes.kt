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

    fun prompt(ru: String, machine: String?, out: String): String {
        val l = langName[out] ?: "English"
        return buildString {
            append("Example\n")
            append("Russian: «Ни пуха нп пера!»\n")
            append("RUSSIAN: Ни пуха ни пера!\n")
            append("TRANSLATION: Break a leg!\n")
            append("NOTE: «ни пуха ни пера» = literally \"neither down nor feather\" → \"good luck\" (old hunters' saying)\n\n")
            append("Now translate this line\n")
            append("Russian: «").append(ru).append("»\n")
            if (!machine.isNullOrBlank()) append("Rough machine translation (may be wrong): «").append(machine).append("»\n")
            append("Answer in ").append(l).append(", in exactly this format:\n")
            append("RUSSIAN: <the same Russian line with only the OCR letter mistakes fixed; if nothing is wrong, copy it unchanged>\n")
            append("TRANSLATION: <one natural line in $l, same tone; slang stays slang>\n")
            append("NOTE: <only for an idiom, slang, proverb, cultural reference, wordplay, swear word or sound effect: ")
            append("«Russian words» = literally \"…\" → real meaning>\n")
            append("At most 2 NOTE lines. If there is nothing special, write exactly: NOTE: -")
        }
    }

    fun balloonPrompt(lines: List<String>, out: String): String {
        val l = langName[out] ?: "English"
        return buildString {
            append("Example\n")
            append("1: «Да ладно!»\n2: «Ну ты даёшъ…»\n")
            append("1: Да ладно! => No way!\n2: Ну ты даёшь… => You're something else…\n\n")
            append("Now these speech balloons from one comic page, in reading order. They are one conversation: ")
            append("use the context to choose the right meaning.\n")
            lines.forEachIndexed { i, s -> append(i + 1).append(": «").append(s).append("»\n") }
            append("\nAnswer in ").append(l).append(". One line per balloon, in exactly this format:\n")
            lines.indices.forEach { append(it + 1).append(": <Russian with only OCR letter mistakes fixed> => <natural $l translation>\n") }
        }
    }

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
     */
    private suspend fun <T> run(
        ctx: Context, lang: String, maxTokens: Int, onTry: (String) -> Unit,
        user: (out: String) -> String, accept: suspend (text: String, out: String, label: String) -> T?,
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
                val text = if (s == "local") LocalLlm.ask(ctx, SYSTEM, user(out), maxTokens)
                else Cloud.ask(ctx, Cloud.PROVIDERS.first { it.id == s }, SYSTEM,
                    (if (img != null) imageNote(page) else "") + user(out), maxTokens, img)
                accept(text, out, lb) ?: error("$lb anlamsız cevap verdi")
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
            accept = { text, out, lb ->
                validate(parse(text, lb))?.let { r0 ->
                    val r = r0.copy(fixed = guard(ru, r0.fixed))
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
            accept = { text, out, lb ->
                parseBalloonsFull(text, lines.size)?.let { list ->
                    val tr = list.map { it.second }
                    Balloons(
                        if (out == lang) tr else tr.map { Translator.fromEnglish(it, lang) },
                        list.mapIndexed { i, p -> guard(lines[i], p.first) },
                        lb,
                    )
                }
            },
        )
}
