package app.puzyr.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.puzyr.bubble.BubbleService
import app.puzyr.dict.Dictionary
import app.puzyr.dict.Grammar
import app.puzyr.store.Collector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.puzyr.ocr.Ocr
import app.puzyr.ocr.Balloon
import app.puzyr.ocr.TextFinder
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import app.puzyr.ocr.TextCleaner
import app.puzyr.store.History
import app.puzyr.translate.Translator
import app.puzyr.translate.Translit
import app.puzyr.ui.Axon
import app.puzyr.ui.S
import app.puzyr.ui.AxonTheme
import app.puzyr.ui.GhostButton
import app.puzyr.ui.Hairline
import app.puzyr.ui.PrimaryButton
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Sonuç: OCR → temizlik → okunuş → çeviri → kelimeler. Hepsi telefonda. */
data class Reading(
    val ru: String,
    val translit: String,
    val translation: String?,
    val words: List<WordInfo>,
    val confidence: Int,
    val fromCache: Boolean,
    val error: String? = null,
)

/** Kelime kartı: metindeki biçim → sözlük biçimi, okunuş, sade dilbilgisi, anlam. */
data class WordInfo(
    val form: String,
    val translit: String,
    val lemma: String?,      // vurgulu sözlük biçimi (найти)
    val grammar: String?,    // "fiil · ben · gelecek zaman (-acak) · …"
    val meaning: String?,
)

class CaptureActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        val shot = BitmapFactory.decodeFile(BubbleService.captureFile(this).path)
        if (shot == null) { finish(); return }
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS &&
                (tts?.setLanguage(Locale("ru", "RU")) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE
        }
        setContent {
            AxonTheme { CaptureScreen(shot, onClose = { finish() }, speak = ::speak) }
        }
    }

    // Uygulama zaten açıkken baloncuğa yeniden dokunuldu: yeni ekran görüntüsüyle baştan aç
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        recreate()
    }

    private fun speak(text: String) {
        if (!ttsReady) {
            Toast.makeText(this, S("Rusça ses paketi yok: Ayarlar › Metin okuma › Rusça indir"), Toast.LENGTH_LONG).show()
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "puzyr")
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun CaptureScreen(shot: Bitmap, onClose: () -> Unit, speak: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }
    var selection by remember { mutableStateOf<Pair<Bitmap, Boolean>?>(null) } // görüntü, tüm ekran mı
    var busy by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<Reading?>(null) }
    var lang by remember { mutableStateOf(Translator.targetLang(ctx)) }
    var parts by remember { mutableStateOf(Collector.parts(ctx)) }
    var expanded by remember { mutableStateOf(false) }
    // Tüm ekran: bulunan baloncuklar ①②③, çevirileri, seçili olan
    var balloons by remember { mutableStateOf<List<Balloon>?>(null) }
    var balloonTr by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var active by remember { mutableStateOf<Int?>(null) }
    // Sıra: otomatik / sağdan sola / elle (elle: kullanıcı dokunarak numaralar)
    var orderMode by remember { mutableStateOf(TextFinder.loadMode(ctx)) }
    var manualOrder by remember { mutableStateOf<List<Int>>(emptyList()) }
    var numbering by remember { mutableStateOf(false) }
    val ordered: List<Balloon> = balloons?.let { list ->
        when (orderMode) {
            TextFinder.OrderMode.AUTO -> TextFinder.autoOrder(list, rtl = false)
            TextFinder.OrderMode.AUTO_RTL -> TextFinder.autoOrder(list, rtl = true)
            TextFinder.OrderMode.MANUAL -> manualOrder.mapNotNull { id -> list.firstOrNull { it.no == id } }
        }
    } ?: emptyList()
    fun shownNo(b: Balloon): Int = ordered.indexOfFirst { it.no == b.no } + 1

    fun cropFromView(): Bitmap? {
        val s = start ?: return null
        val e = end ?: return null
        if (viewSize.width == 0) return null
        val sx = shot.width.toFloat() / viewSize.width
        val sy = shot.height.toFloat() / viewSize.height
        val l = (min(s.x, e.x) * sx).toInt().coerceIn(0, shot.width - 1)
        val t = (min(s.y, e.y) * sy).toInt().coerceIn(0, shot.height - 1)
        val r = (max(s.x, e.x) * sx).toInt().coerceIn(l + 1, shot.width)
        val b = (max(s.y, e.y) * sy).toInt().coerceIn(t + 1, shot.height)
        if (r - l < 20 || b - t < 20) return null
        return Bitmap.createBitmap(shot, l, t, r - l, b - t)
    }

    /** Metin elde → ё düzeltme + okunuş + çeviri + kelimeler (sözlük + dilbilgisi). */
    suspend fun explain(text: String, conf: Int, hash: Long, fromCache: Boolean): Reading {
        withContext(Dispatchers.IO) { runCatching { Dictionary.load(ctx) } }
        // ё geri getir: sözlük kesin biliyorsa "еще" → "ещё"
        val ru = Regex("[А-Яа-яЁё]+").replace(text) { Dictionary.restoreYo(it.value, Dictionary.lookup(it.value)) }
        val translit = Translit.text(ru) { Dictionary.stressOf(Dictionary.lookup(it)) }
        val translation = runCatching {
            History.findTranslation(ctx, ru, lang) ?: run {
                busy = S("Çevriliyor…")
                Translator.translate(ru, lang)
            }
        }
        val words = TextCleaner.words(ru).map { it.lowercase() }.distinct().take(40)
        val glosses = words.map { w ->
            val a = Dictionary.lookup(w)
            val first = a.firstOrNull()
            val lemmaBare = first?.lemma?.bare
            val key = lemmaBare ?: w
            val meaning = History.findWord(ctx, key, lang)
                ?: (if (lang == "en") first?.lemma?.en?.substringBefore(';')?.takeIf { it.isNotBlank() } else null)
                ?: runCatching { Translator.translate(key, lang) }.getOrNull()
                    // sözlükte yok ve çeviri aynısını döndürdü: büyük ihtimalle bir isim
                    ?.let { if (a.isEmpty() && it.trim().trimEnd('.', '!', '?').equals(w, true)) S("sözlükte yok · muhtemelen isim") else it }
            WordInfo(
                form = w,
                translit = Translit.word(w, Dictionary.stressOf(a)),
                lemma = first?.lemma?.takeIf { it.bare != w || first.tag != "lemma" }?.accented
                    ?.let { acc -> Translit.word(acc.replace("'", ""), acc.indexOf('\'') - 1).let { "${acc.replace("'", "")} · $it" } },
                grammar = a.map { Grammar.explain(it) }.filter { it.isNotBlank() }.distinct().take(2)
                    .joinToString("\n").ifBlank { null },
                meaning = meaning,
            )
        }
        val entry = History.findByImage(ctx, hash)?.takeIf { it.ru == ru }
            ?: History.Entry(System.currentTimeMillis(), hash, ru, conf).also { History.add(ctx, it) }
        translation.getOrNull()?.let { entry.translations[lang] = it }
        glosses.forEach { g ->
            val k = Dictionary.lookup(g.form).firstOrNull()?.lemma?.bare ?: g.form
            if (g.meaning != null) entry.words["$k|$lang"] = g.meaning
        }
        runCatching { History.save(ctx) }
        return Reading(
            ru, translit, translation.getOrNull(), glosses, conf, fromCache,
            error = translation.exceptionOrNull()?.let {
                S("Çeviri yapılamadı. İlk kullanımda dil paketi için internet gerekir. (%s)").format(it.message)
            },
        )
    }

    fun process(bmp: Bitmap, full: Boolean, overrideText: String? = null) {
        scope.launch {
            reading = null
            busy = S("Okunuyor…")
            val hash = History.dHash(bmp)
            val r = runCatching {
                if (overrideText != null) {
                    explain(overrideText, 100, hash, false)
                } else {
                    val cached = History.findByImage(ctx, hash)
                    if (cached != null) explain(cached.ru, cached.confidence, hash, true)
                    else {
                        val o = Ocr.read(ctx, bmp, full)
                        withContext(Dispatchers.IO) { runCatching { Dictionary.load(ctx) } }
                        val ru = if (full) Ocr.cleanFull(o.raw) else Ocr.cleanBlock(o.raw)
                        if (ru.isBlank()) Reading("", "", null, emptyList(), o.confidence, false,
                            S("Yazı bulunamadı. Kutuyu sadece yazının etrafına çiz."))
                        else explain(ru, o.confidence, hash, false)
                    }
                }
            }.getOrElse { Reading("", "", null, emptyList(), 0, false, S("Hata: %s").format(it.message)) }
            reading = r
            busy = null
        }
    }

    /** Baloncuk listesinin çevirileri (önbellekten ya da ML Kit ile), sırayla dolar. */
    suspend fun translateBalloons(list: List<Balloon>) {
        val m = mutableMapOf<Int, String>()
        for (b in list) {
            val tr = History.findTranslation(ctx, b.ru, lang) ?: runCatching { Translator.translate(b.ru, lang) }.getOrNull()
            if (tr != null) {
                m[b.no] = tr
                // geçmişe yaz (görüntü parmak izi yok: 0)
                History.add(ctx, History.Entry(System.currentTimeMillis(), 0L, b.ru, b.confidence).also { it.translations[lang] = tr })
            }
            balloonTr = m.toMap()
        }
        runCatching { History.save(ctx) }
    }

    /** Tüm ekran: baloncukları bul, numarala, çevir. Hiç bulunamazsa eski yöntemle tüm ekranı oku. */
    fun findAll() {
        scope.launch {
            reading = null; active = null; balloons = null; balloonTr = emptyMap()
            busy = S("Yazılar aranıyor…")
            val found = runCatching {
                TextFinder.find(ctx, shot) { i, n -> busy = S("Okunuyor %d/%d…").format(i, n) }
            }.getOrElse { emptyList() }
            busy = null
            if (found.isEmpty()) { selection = shot to true; process(shot, true); return@launch }
            balloons = found
            manualOrder = emptyList()
            numbering = orderMode == TextFinder.OrderMode.MANUAL
            translateBalloons(found)
        }
    }

    fun openBalloon(b: Balloon) {
        active = b.no
        val crop = Bitmap.createBitmap(shot, b.rect.left, b.rect.top, b.rect.width(), b.rect.height())
        selection = crop to false
        process(crop, false, b.ru)
    }

    /** Elle numaralama sırasında: dokunulan baloncuk sıradaki numarayı alır, tekrar dokununca geri alınır. */
    fun tapBalloon(b: Balloon) {
        if (orderMode == TextFinder.OrderMode.MANUAL && numbering) {
            manualOrder = if (b.no in manualOrder) manualOrder - b.no else manualOrder + b.no
            if (manualOrder.size == (balloons?.size ?: 0)) numbering = false
        } else openBalloon(b)
    }

    // Tüm ekran: sıra belli olunca bütün baloncuklar yapay zekayla, tek konuşma olarak uyarlanır
    var aiTr by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var aiFix by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var aiState by remember { mutableStateOf<String?>(null) }
    var aiRunning by remember { mutableStateOf(false) }
    val orderKey = ordered.map { it.no to it.ru }
    LaunchedEffect(orderKey, numbering, lang) {
        aiTr = emptyMap(); aiFix = emptyMap(); aiState = null; aiRunning = false
        if (numbering || ordered.isEmpty()) return@LaunchedEffect
        if (ordered.none { app.puzyr.ai.Notes.worthAsking(it.ru) }) return@LaunchedEffect
        if (app.puzyr.ai.Notes.sources(ctx).isEmpty()) return@LaunchedEffect
        val todo = ordered
        val key = lang + "\u001F" + todo.joinToString("\u001F") { it.ru }
        val hit = balloonAiCache[key] ?: run {
            aiRunning = true; aiState = S("Hazırlanıyor…")
            runCatching {
                // sayfanın resmi de gider (Gemini harfleri resimden kontrol eder; tek resim, istek sayısı artmaz)
                val img = if (app.puzyr.ai.Notes.sendImage(ctx)) withContext(Dispatchers.Default) { runCatching { app.puzyr.ai.Notes.jpeg(shot) }.getOrNull() } else null
                app.puzyr.ai.Notes.askBalloons(ctx, todo.map { it.ru }, lang, img) { aiState = S("%s uyarlıyor…").format(it) }
            }.onFailure { aiState = S("Yapay zeka çevirisi alınamadı: %s").format(it.message) }
                .getOrNull()?.also { balloonAiCache[key] = it }
        }
        aiRunning = false
        if (hit != null) {
            aiTr = todo.zip(hit.tr).associate { (b, s) -> b.no to s }
            aiFix = todo.zip(hit.fixed).mapNotNull { (b, f) -> f?.let { b.no to it } }.toMap()
            aiState = S("Uyarlanmış çeviri · %s").format(hit.source)
        }
    }

    LaunchedEffect(lang) {
        val s = selection; val r = reading
        if (s != null && r != null && r.ru.isNotBlank()) process(s.first, s.second, r.ru)
        balloons?.let { translateBalloons(it) }
    }

    Box(Modifier.fillMaxSize().background(Axon.Vide)) {
        Image(
            bitmap = shot.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            start = it; end = it; reading = null; selection = null
                            balloons = null; active = null
                        },
                        onDrag = { change, _ -> end = change.position },
                    )
                }
                .pointerInput(balloons, orderMode, numbering) {
                    // baloncuğa dokun → o baloncuğun ayrıntısı
                    detectTapGestures { p ->
                        val list = balloons ?: return@detectTapGestures
                        if (viewSize.width == 0) return@detectTapGestures
                        val x = p.x * shot.width / viewSize.width; val y = p.y * shot.height / viewSize.height
                        list.firstOrNull { it.rect.contains(x.toInt(), y.toInt()) }?.let { tapBalloon(it) }
                    }
                },
        )
        Canvas(Modifier.fillMaxSize()) {
            balloons?.let { list ->
                if (viewSize.width == 0) return@let
                val sx = size.width / shot.width; val sy = size.height / shot.height
                for (b in list) {
                    val tl = Offset(b.rect.left * sx, b.rect.top * sy)
                    val sz = androidx.compose.ui.geometry.Size(b.rect.width() * sx, b.rect.height() * sy)
                    val on = b.no == active
                    if (on) drawRect(Color(0x33D9C7A3), tl, sz)
                    drawRect(if (on) Axon.Halo else Color(0xCCD9C7A3), tl, sz, style = Stroke(width = if (on) 4f else 2f))
                }
            }
            val s = start; val e = end
            if (s != null && e != null) {
                val rect = Rect(Offset(min(s.x, e.x), min(s.y, e.y)), Offset(max(s.x, e.x), max(s.y, e.y)))
                drawRect(Color(0x33D9C7A3), rect.topLeft, rect.size)
                drawRect(Axon.Halo, rect.topLeft, rect.size, style = Stroke(width = 3f))
            }
        }

        // Numara rozetleri ①②③ (kutunun sol üst köşesinde)
        balloons?.let { list ->
            val density = androidx.compose.ui.platform.LocalDensity.current
            if (viewSize.width > 0) for (b in list) {
                val x = b.rect.left.toFloat() * viewSize.width / shot.width
                val y = b.rect.top.toFloat() * viewSize.height / shot.height
                val on = b.no == active
                Text(
                    shownNo(b).let { if (it > 0) it.toString() else "·" },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (on) Axon.Vide else Axon.Halo,
                    modifier = Modifier
                        .offset { androidx.compose.ui.unit.IntOffset((x - with(density) { 10.dp.toPx() }).toInt().coerceAtLeast(0), (y - with(density) { 10.dp.toPx() }).toInt().coerceAtLeast(0)) }
                        .background(if (on) Axon.Halo else Axon.Graphite, androidx.compose.foundation.shape.CircleShape)
                        .border(1.dp, Axon.Halo, androidx.compose.foundation.shape.CircleShape)
                        .clickable { tapBalloon(b) }
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }

        if (start == null && balloons == null) {
            Text(
                S("Çevirmek istediğin yazının etrafına bir kutu çiz"),
                style = MaterialTheme.typography.bodyMedium,
                color = Axon.Encre,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 16.dp, start = 20.dp, end = 20.dp)
                    .background(Axon.Graphite, RoundedCornerShape(8.dp))
                    .border(1.dp, Axon.Trait, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            val maxPanel = maxHeight * (if (expanded) 0.88f else 0.55f)
            val hasPanel = busy != null || reading != null || parts.isNotEmpty() || balloons != null
            Column(
                Modifier.fillMaxWidth()
                    .background(Axon.Graphite, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .navigationBarsPadding(),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Axon.Trait))
                if (hasPanel) {
                    // Tutamaç: dokun ya da yukarı/aşağı çek → panel büyür/küçülür
                    Box(
                        Modifier.fillMaxWidth()
                            .clickable { expanded = !expanded }
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { _, dy ->
                                    if (dy < -8) expanded = true else if (dy > 8) expanded = false
                                }
                            }
                            .padding(top = 10.dp, bottom = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.width(36.dp).height(4.dp).background(Axon.Trait, RoundedCornerShape(2.dp)))
                    }
                }
                if (hasPanel) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = maxPanel).verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                    ) {
                        if (parts.isNotEmpty() && busy == null) {
                            CollectedPanel(
                                parts,
                                onMove = { i, d -> parts = Collector.move(ctx, i, d) },
                                onRemove = { i -> parts = Collector.remove(ctx, i) },
                                onTranslate = {
                                    val text = Collector.joined(parts)
                                    val img = selection?.first ?: shot
                                    selection = img to false
                                    process(img, false, text)
                                },
                                onClear = { Collector.clear(ctx); parts = emptyList() },
                            )
                            if (reading != null) { Spacer(Modifier.height(18.dp)); Hairline(); Spacer(Modifier.height(16.dp)) }
                        }
                        val list = balloons
                        if (list != null && busy == null) {
                            if (active == null) {
                                OrderBar(
                                    mode = orderMode,
                                    numbering = numbering,
                                    done = manualOrder.size, total = list.size,
                                    onMode = { m ->
                                        orderMode = m; TextFinder.saveMode(ctx, m)
                                        if (m == TextFinder.OrderMode.MANUAL) { manualOrder = emptyList(); numbering = true } else numbering = false
                                    },
                                    onFinish = {
                                        // dokunulmayanlar otomatik sırayla sona eklenir
                                        val rest = TextFinder.autoOrder(list, rtl = false).map { it.no }.filter { it !in manualOrder }
                                        manualOrder = manualOrder + rest; numbering = false
                                    },
                                    onReset = { manualOrder = emptyList(); numbering = true },
                                )
                                Spacer(Modifier.height(12.dp))
                                if (!numbering) BalloonList(
                                    ordered, balloonTr, aiTr, aiFix, aiState, aiRunning,
                                    // yapay zeka okumayı düzelttiyse ayrıntı düzeltilmiş metinle açılır
                                    onOpen = { b -> openBalloon(aiFix[b.no]?.let { b.copy(ru = it) } ?: b) },
                                    onCollectAll = {
                                        ordered.forEach { b -> parts = Collector.add(ctx, b.ru, Bitmap.createBitmap(shot, b.rect.left, b.rect.top, b.rect.width(), b.rect.height())) }
                                        Toast.makeText(ctx, S("%d baloncuk biriktirildi").format(ordered.size), Toast.LENGTH_SHORT).show()
                                    },
                                )
                            } else {
                                Text(
                                    S("← Bütün baloncuklar"), style = MaterialTheme.typography.labelLarge, color = Axon.Halo,
                                    modifier = Modifier.clickable { active = null; reading = null }.padding(vertical = 6.dp),
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                        busy?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = Axon.Cendre)
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Axon.Halo, trackColor = Axon.Trait)
                        }
                        reading?.let { r ->
                            ResultPanel(
                                r, lang, selection?.first,
                                onLang = { lang = it; Translator.setTargetLang(ctx, it) },
                                onRetranslate = { text ->
                                    selection?.let { s ->
                                        // düzeltme = OCR eğitim örneği (1.0 için)
                                        if (!s.second) runCatching { app.puzyr.store.Training.save(ctx, s.first, r.ru, text) }
                                        process(s.first, s.second, text)
                                    }
                                },
                                // yapay zekanın düzeltmesi: eğitim örneği DEĞİL (insan doğrulamadı), sadece yeniden oku
                                onUseFix = { text -> selection?.let { s -> process(s.first, s.second, text) } },
                                onCollect = { text ->
                                    if (text.isNotBlank()) {
                                        parts = Collector.add(ctx, text, selection?.first)
                                        reading = null
                                        Toast.makeText(ctx, S("%d. parça saklandı. Sonraki sayfada baloncuğa dokun.").format(parts.size), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                speak = speak,
                            )
                        }
                    }
                    Hairline()
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GhostButton(S("Kapat"), onClick = onClose)
                    GhostButton(S("Tüm ekran"), onClick = {
                        start = null; end = null
                        findAll()
                    }, enabled = busy == null)
                    PrimaryButton(S("Çevir"), onClick = {
                        cropFromView()?.let { selection = it to false; process(it, false) }
                    }, enabled = start != null && busy == null, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ResultPanel(
    r: Reading,
    lang: String,
    image: Bitmap?,
    onLang: (String) -> Unit,
    onRetranslate: (String) -> Unit,
    onUseFix: (String) -> Unit,
    onCollect: (String) -> Unit,
    speak: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var edited by remember(r.ru) { mutableStateOf(r.ru) }
    val prefs = remember { ctx.getSharedPreferences("puzyr", android.content.Context.MODE_PRIVATE) }
    var wordsOpen by remember { mutableStateOf(prefs.getBoolean("wordsOpen", true)) }
    val t = MaterialTheme.typography

    fun copy(label: String, text: String) {
        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        Toast.makeText(ctx, S("%s kopyalandı").format(label), Toast.LENGTH_SHORT).show()
    }
    fun Modifier.copyOnLongPress(label: String, text: String) =
        combinedClickable(onClick = {}, onLongClick = { copy(label, text) })

    if (r.ru.isBlank()) {
        Text(r.error ?: S("Yazı bulunamadı."), style = t.bodyMedium, color = Axon.Cendre)
        return
    }

    // 1) Çeviri en üstte: en çok bakılan şey
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(S("Çeviri"), Modifier.weight(1f))
        Translator.LANGS.forEach { (code, _) ->
            val sel = code == lang
            Text(
                code.uppercase(), style = t.labelMedium,
                color = if (sel) Axon.Halo else Axon.Cendre,
                modifier = Modifier.clickable { onLang(code) }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        r.translation ?: r.error ?: "", style = t.bodyLarge,
        color = if (r.translation != null) Axon.Encre else Axon.Cendre,
        modifier = Modifier.fillMaxWidth().copyOnLongPress(S("Çeviri"), r.translation ?: ""),
    )

    // 1b) Yapay zeka notu: deyim/argo/atasözü + doğal çeviri (önbellekten ya da istek üzerine)
    // tek kelime (isim, ünlem…): yapay zekaya gerek yok, anlamı Kelimeler'de
    if (app.puzyr.ai.Notes.worthAsking(r.ru)) {
        Spacer(Modifier.height(14.dp))
        AiNotes(r.ru, r.translation, lang, image, onUseFix)
    }

    // 2) Rusça (düzeltilebilir; uzun basınca seçip kopyalanır)
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(S("Rusça"), Modifier.weight(1f))
        if (r.fromCache) { Text(S("önbellekten"), style = t.labelMedium, color = Axon.Cendre); Spacer(Modifier.width(12.dp)) }
        Text(
            S("Kopyala"), style = t.labelLarge, color = Axon.Cendre,
            modifier = Modifier.clickable { copy(S("Rusça"), edited) }.padding(vertical = 4.dp, horizontal = 6.dp),
        )
        Text(
            S("Dinle"), style = t.labelLarge, color = Axon.Halo,
            modifier = Modifier.clickable { speak(edited) }.padding(vertical = 4.dp, horizontal = 6.dp),
        )
    }
    Spacer(Modifier.height(6.dp))
    BasicTextField(
        value = edited,
        onValueChange = { edited = it },
        textStyle = t.bodyLarge.copy(color = Axon.Encre),
        cursorBrush = SolidColor(Axon.Halo),
        modifier = Modifier.fillMaxWidth(),
    )
    if (r.confidence in 1..59) {
        Spacer(Modifier.height(6.dp))
        Text(S("Okuma emin değil (%%%d). Yanlış harf varsa yukarıda düzelt.").format(r.confidence), style = t.bodySmall, color = Axon.Cendre)
    }
    if (edited != r.ru) {
        Spacer(Modifier.height(8.dp))
        GhostButton(S("Düzeltilmiş metni çevir"), onClick = { onRetranslate(edited.trim()) })
    }

    // 3) Okunuş
    Spacer(Modifier.height(18.dp))
    Label(S("Okunuş · vurgulu hece büyük harf"))
    Spacer(Modifier.height(4.dp))
    Text(r.translit, style = t.bodyMedium, color = Axon.Encre, modifier = Modifier.fillMaxWidth().copyOnLongPress(S("Okunuş"), r.translit))

    // 4) Kelimeler (açılır/kapanır)
    if (r.words.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().clickable {
                wordsOpen = !wordsOpen; prefs.edit().putBoolean("wordsOpen", wordsOpen).apply()
            }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(S("Kelimeler · %d").format(r.words.size), Modifier.weight(1f))
            Text(if (wordsOpen) S("Gizle") else S("Göster"), style = t.labelMedium, color = Axon.Halo)
        }
        if (wordsOpen) {
            Spacer(Modifier.height(4.dp))
            r.words.forEachIndexed { i, w ->
                if (i > 0) Hairline()
                val all = listOfNotNull(w.form, w.translit, w.meaning, w.lemma?.let { "sözlükte: $it" }, w.grammar).joinToString("\n")
                Column(
                    Modifier.fillMaxWidth().copyOnLongPress(S("Kelime"), all).padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(w.form, style = t.bodyMedium, color = Axon.Encre)
                            Text(w.translit, style = t.bodySmall, color = Axon.Cendre)
                        }
                        Text(w.meaning ?: "—", style = t.bodyMedium, color = Axon.Encre, modifier = Modifier.weight(1f))
                    }
                    w.lemma?.let { Text(S("sözlükte: %s").format(it), style = t.bodySmall, color = Axon.Halo) }
                    w.grammar?.let { Text(it, style = t.bodySmall, color = Axon.Cendre) }
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    GhostButton(S("Biriktir · cümle sonraki sayfada devam ediyor"), onClick = { onCollect(edited.trim()) }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))
    Text(
        S("Uzun bas: kopyala. Sözlük: OpenRussian.org (CC BY-SA)."),
        style = t.bodySmall, color = Axon.Cendre,
    )
}

/** Biriktirilen parçalar: ①②③ sırası, önizleme, yukarı/aşağı, sil, birlikte çevir. */
@Composable
private fun CollectedPanel(
    parts: List<Collector.Part>,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onTranslate: () -> Unit,
    onClear: () -> Unit,
) {
    val t = MaterialTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(S("Biriken parçalar · %d").format(parts.size), Modifier.weight(1f))
        Text(
            S("Temizle"), style = t.labelMedium, color = Axon.Cendre,
            modifier = Modifier.clickable(onClick = onClear).padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
    Spacer(Modifier.height(6.dp))
    parts.forEachIndexed { i, p ->
        if (i > 0) Hairline()
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(circled(i + 1), style = t.titleMedium, color = Axon.Halo)
            val thumb = remember(p.thumb) { p.thumb?.let { BitmapFactory.decodeFile(it) } }
            thumb?.let {
                Image(
                    it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.width(44.dp).height(44.dp).border(1.dp, Axon.Trait),
                )
            }
            Text(p.ru, style = t.bodySmall, color = Axon.Encre, maxLines = 3, modifier = Modifier.weight(1f))
            Column {
                SmallAction("↑", enabled = i > 0) { onMove(i, -1) }
                SmallAction("↓", enabled = i < parts.size - 1) { onMove(i, 1) }
            }
            SmallAction("✕", enabled = true) { onRemove(i) }
        }
    }
    Spacer(Modifier.height(10.dp))
    PrimaryButton(S("Birlikte çevir"), onClick = onTranslate, enabled = parts.isNotEmpty(), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun SmallAction(s: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        s, style = MaterialTheme.typography.titleMedium,
        color = if (enabled) Axon.Encre else Axon.Trait,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

private fun circled(n: Int): String = if (n in 1..20) ('①'.code + n - 1).toChar().toString() else "($n)"

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Axon.Cendre, modifier = modifier)
}

/** Aynı sayfa tekrar açılınca yapay zekaya yeniden sorulmasın (dil + baloncuklar → çeviriler, kaynak). */
private val balloonAiCache = mutableMapOf<String, app.puzyr.ai.Notes.Balloons>()

/** Tüm ekranda bulunan baloncuklar: numara, Rusça, çeviri. Dokun → ayrıntı. */
@Composable
private fun BalloonList(
    list: List<Balloon>,
    tr: Map<Int, String>,
    ai: Map<Int, String>,
    fix: Map<Int, String>,
    aiState: String?,
    aiRunning: Boolean,
    onOpen: (Balloon) -> Unit,
    onCollectAll: () -> Unit,
) {
    val t = MaterialTheme.typography
    Label(S("Bulunan baloncuklar · %d · ayrıntı için dokun").format(list.size))
    aiState?.let {
        Spacer(Modifier.height(4.dp))
        Text(it, style = t.labelMedium, color = if (ai.isNotEmpty()) Axon.Halo else Axon.Cendre)
        if (aiRunning) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Axon.Halo, trackColor = Axon.Trait)
        }
    }
    Spacer(Modifier.height(6.dp))
    list.forEachIndexed { i, b ->
        if (i > 0) Hairline()
        Row(
            Modifier.fillMaxWidth().clickable { onOpen(b) }.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text((i + 1).toString(), style = t.titleMedium, color = Axon.Halo, modifier = Modifier.width(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val line = ai[b.no] ?: tr[b.no]
                Text(line ?: S("Çevriliyor…"), style = t.bodyMedium, color = if (line != null) Axon.Encre else Axon.Cendre)
                // yapay zeka uyarladıysa makine çevirisi küçük, altta
                if (ai[b.no] != null && tr[b.no] != null && tr[b.no] != ai[b.no])
                    Text(S("Makine: %s").format(tr[b.no]), style = t.bodySmall, color = Axon.Cendre)
                val f = fix[b.no]
                if (f != null) {
                    Text(f, style = t.bodySmall, color = Axon.Encre, maxLines = 3)
                    Text(S("Okunan: %s · yapay zeka düzeltti").format(b.ru), style = t.bodySmall, color = Axon.Cendre, maxLines = 3)
                } else Text(b.ru, style = t.bodySmall, color = Axon.Cendre, maxLines = 3)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    GhostButton(S("Hepsini sırayla biriktir"), onClick = onCollectAll, modifier = Modifier.fillMaxWidth())
}

/** Sıra seçimi: Otomatik · Sağdan sola · Elle. Elle seçilince kullanıcı baloncuklara dokunarak numaralar. */
@Composable
private fun OrderBar(
    mode: TextFinder.OrderMode,
    numbering: Boolean,
    done: Int,
    total: Int,
    onMode: (TextFinder.OrderMode) -> Unit,
    onFinish: () -> Unit,
    onReset: () -> Unit,
) {
    val t = MaterialTheme.typography
    Label(S("Sıra numaraları"))
    Spacer(Modifier.height(6.dp))
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextFinder.OrderMode.entries.forEach { m ->
            val sel = m == mode
            val shape = RoundedCornerShape(8.dp)
            Text(
                S(m.label), style = t.labelLarge,
                color = if (sel) Axon.Vide else Axon.Encre,
                modifier = Modifier
                    .background(if (sel) Axon.Halo else Axon.Graphite, shape)
                    .border(1.dp, if (sel) Axon.Halo else Axon.Trait, shape)
                    .clickable { onMode(m) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
    if (mode == TextFinder.OrderMode.MANUAL) {
        Spacer(Modifier.height(10.dp))
        if (numbering) {
            Text(
                S("Okuma sırasına göre ekrandaki baloncuklara dokun (%d/%d). Yanlış dokunduysan aynı baloncuğa tekrar dokun.").format(done, total),
                style = t.bodySmall, color = Axon.Cendre,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(S("Sıfırla"), onClick = onReset)
                PrimaryButton(S("Bitti"), onClick = onFinish, modifier = Modifier.weight(1f))
            }
        } else {
            GhostButton(S("Yeniden numarala"), onClick = onReset)
        }
    }
}

/** Notlar kutusu: önce geçmişe bakar (token harcamaz), yoksa düğmeyle ya da otomatik ister. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AiNotes(ru: String, machine: String?, lang: String, image: Bitmap?, onUseFix: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = MaterialTheme.typography
    var result by remember(ru, lang) {
        // eski sürümlerden kalan bozuk notlar (Rusça yazılmış vb.) kabul edilmez, yeniden sorulur
        // dil karışık kayıtlar da (Fransızca içinde "pequeño") kabul edilmez
        mutableStateOf(History.findNotes(ctx, ru, lang)?.let { (s, n, l) ->
            app.puzyr.ai.Notes.checkedCache(app.puzyr.ai.Notes.validate(app.puzyr.ai.Notes.Result(n, l, s)), lang) })
    }
    var status by remember(ru, lang) { mutableStateOf<String?>(null) }
    var running by remember(ru, lang) { mutableStateOf(false) }
    val available = remember { app.puzyr.ai.Notes.sources(ctx).isNotEmpty() }
    fun request() {
        if (running) return
        running = true; status = S("Hazırlanıyor…")
        scope.launch {
            runCatching {
                // baloncuğun resmi de gider (ayar açıksa, sadece Gemini'ye)
                val img = if (image != null && app.puzyr.ai.Notes.sendImage(ctx))
                    withContext(Dispatchers.Default) { runCatching { app.puzyr.ai.Notes.jpeg(image) }.getOrNull() } else null
                app.puzyr.ai.Notes.ask(ctx, ru, machine, lang, img) { status = S("%s düşünüyor…").format(it) }
            }
                .onSuccess { r ->
                    result = r; status = null
                    History.saveNotes(ctx, ru, lang, r.source, r.natural, r.notes)
                }
                .onFailure { status = S("Not alınamadı: %s").format(it.message) }
            running = false
        }
    }

    LaunchedEffect(ru, lang) {
        if (result == null && available && app.puzyr.ai.Notes.auto(ctx)) request()
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(S("Notlar"), Modifier.weight(1f))
        result?.let { Text(it.source, style = t.labelMedium, color = Axon.Cendre) }
    }
    Spacer(Modifier.height(4.dp))
    val r = result
    when {
        r != null -> {
            // yapay zeka OCR harf hatası buldu (sözlük kontrolünden geçti): göster, istenirse onunla yeniden oku
            r.fixed?.let { f ->
                Text(S("Yapay zeka okumayı düzeltti"), style = t.bodySmall, color = Axon.Cendre)
                Text(f, style = t.bodyLarge, color = Axon.Halo)
                Spacer(Modifier.height(4.dp))
                GhostButton(S("Düzeltilmiş metni kullan"), onClick = { onUseFix(f) })
                Spacer(Modifier.height(8.dp))
            }
            r.natural?.let {
                Text(S("Doğal çeviri"), style = t.bodySmall, color = Axon.Cendre)
                Text(it, style = t.bodyLarge, color = Axon.Encre,
                    modifier = Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = {
                        ctx.getSystemService(android.content.ClipboardManager::class.java)
                            .setPrimaryClip(android.content.ClipData.newPlainText(S("Çeviri"), it))
                        Toast.makeText(ctx, S("Kopyalandı"), Toast.LENGTH_SHORT).show()
                    }))
                Spacer(Modifier.height(6.dp))
            }
            if (r.notes.isEmpty()) Text(S("Özel bir ifade yok."), style = t.bodySmall, color = Axon.Cendre)
            r.notes.forEach { Text("• $it", style = t.bodyMedium, color = Axon.Encre) }
        }
        running -> {
            Text(status ?: "", style = t.bodySmall, color = Axon.Cendre)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Axon.Halo, trackColor = Axon.Trait)
        }
        !available -> Text(
            S("Yapay zeka kurulmadı. Ana ekran › Yapay zeka ayarları: modeli indir ya da ücretsiz bir anahtar gir."),
            style = t.bodySmall, color = Axon.Cendre,
        )
        else -> {
            status?.let { Text(it, style = t.bodySmall, color = Axon.Cendre); Spacer(Modifier.height(6.dp)) }
            GhostButton(S("Deyim / argo notu iste"), onClick = { request() })
        }
    }
}
