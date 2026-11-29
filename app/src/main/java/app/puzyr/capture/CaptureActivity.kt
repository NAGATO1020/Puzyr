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
import app.puzyr.ocr.Region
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
    // Pencere: kullanıcının tutamaçla verdiği boy (ekran oranı; null: içeriğe göre) ve gizli mi (baloncukta)
    var panelSize by remember { mutableStateOf<Float?>(null) }
    var hidden by remember { mutableStateOf(false) }
    // Tüm sayfa: seçim, çevrilmiş sayfa ve hafızası. [detail]: ayrıntısı açılan alanın kimliği
    val page = remember { PageSession(ctx, shot, scope) }
    var detail by remember { mutableStateOf<Int?>(null) }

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

    /** Çevrilmiş sayfada alana dokunuldu: ayrıntı penceresi (yapay zeka okumayı düzelttiyse düzeltilmiş metinle). */
    fun openDetail(r: Region) {
        detail = r.id
        hidden = false
        page.panelOpen = false
        val crop = page.crop(r)
        selection = crop to false
        val text = page.texts.getOrNull(page.regions.indexOf(r))?.fixed ?: r.ru
        if (text.isBlank()) { busy = null; reading = Reading("", "", null, emptyList(), 0, false, S("Yazı bulunamadı.")) }
        else process(crop, false, text)
    }

    fun closeDetail() { detail = null; reading = null; selection = null }

    LaunchedEffect(Unit) { page.open(lang) { start == null && reading == null && busy == null } }

    LaunchedEffect(lang) {
        page.setLang(lang)
        val s = selection; val r = reading
        if (s != null && r != null && r.ru.isNotBlank()) process(s.first, s.second, r.ru)
    }

    val phase = page.phase
    val idle = phase == Phase.IDLE
    val showPanel = idle || phase == Phase.CHOOSE || phase == Phase.CONFIRM ||
        (phase == Phase.TRANSLATED && (page.panelOpen || detail != null))
    val visible = showPanel && !hidden
    LaunchedEffect(phase) { hidden = false }

    Box(Modifier.fillMaxSize().background(Axon.Vide)) {
        Image(
            bitmap = shot.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize = it }
                .pointerInput(idle) {
                    if (idle) detectDragGestures(
                        onDragStart = { start = it; end = it; reading = null; selection = null },
                        onDrag = { change, _ -> end = change.position },
                        // kutu çizildi: "Çevir" düğmesi görünsün
                        onDragEnd = { hidden = false },
                    )
                },
        )
        if (idle) Canvas(Modifier.fillMaxSize()) {
            val s = start; val e = end
            if (s != null && e != null) {
                val rect = Rect(Offset(min(s.x, e.x), min(s.y, e.y)), Offset(max(s.x, e.x), max(s.y, e.y)))
                drawRect(Color(0x33D9C7A3), rect.topLeft, rect.size)
                drawRect(Axon.Halo, rect.topLeft, rect.size, style = Stroke(width = 3f))
            }
        }
        if (phase == Phase.SELECTING || phase == Phase.CONFIRM) {
            PageSelectLayer(shot.width, shot.height, page.selection, page.tool, page.auto, page.mode) { page.selection = it }
        }
        if (phase == Phase.TRANSLATED) {
            PageOverlayLayer(shot.width, shot.height, page.regions, page.texts) { openDetail(it) }
        }

        if (idle && start == null) {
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

        // Saklanmış panel: baloncuk (+ seçim araçları); iş sürerken üstte ince çizgi
        if (showPanel && hidden) FloatingBubble("П") { hidden = false }
        if (!showPanel) {
            if (page.status != null) {
                LinearProgressIndicator(
                    Modifier.align(Alignment.TopCenter).statusBarsPadding().fillMaxWidth(),
                    color = Axon.Halo, trackColor = Axon.Trait,
                )
            }
            if (phase == Phase.SELECTING) {
                ToolStrip(page.tool, onTool = { page.tool = it }, onUndo = { page.selection = page.selection.undo() })
                FloatingBubble("П ${page.selection.regions.size}") { page.toConfirm() }
            } else {
                FloatingBubble("П") { page.panelOpen = true }
            }
        }

        if (visible) BoxWithConstraints(
            Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.BottomCenter,
        ) {
            val maxPanel = maxHeight * 0.55f
            val screen = maxHeight
            val screenPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxHeight.toPx() }
            var panelPx by remember { mutableStateOf(0) }
            val hasPanel = !idle || busy != null || reading != null || parts.isNotEmpty()
            val fixed = panelSize.takeIf { hasPanel }
            Column(
                Modifier.fillMaxWidth()
                    .then(if (fixed != null) Modifier.height(screen * fixed) else Modifier)
                    .onSizeChanged { panelPx = it.height }
                    .background(Axon.Graphite, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .navigationBarsPadding(),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Axon.Trait))
                if (hasPanel) {
                    // Tutamaç: sürükle → boy ayarlanır; yukarı fırlat → tam ekran; aşağı fırlat → gizle; dokun → tam/normal
                    Box(
                        Modifier.fillMaxWidth()
                            .clickable { panelSize = if (panelSize == 1f) null else 1f }
                            .pointerInput(screenPx) {
                                val speed = androidx.compose.ui.input.pointer.util.VelocityTracker()
                                var moved = 0f
                                var size = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { speed.resetTracking(); moved = 0f; size = panelPx / screenPx },
                                    onDragEnd = {
                                        when (panelRelease(size, speed.calculateVelocity().y / density)) {
                                            PanelMove.FULL -> panelSize = 1f
                                            PanelMove.HIDE -> {
                                                panelSize = null
                                                // çevrilmiş sayfanın menüsü kendi baloncuğuna döner
                                                if (page.phase == Phase.TRANSLATED && detail == null) page.panelOpen = false
                                                else hidden = true
                                            }
                                            PanelMove.KEEP -> panelSize = size
                                        }
                                    },
                                ) { change, dy ->
                                    // tutamaç boyla birlikte hareket eder: hız, toplam kaymadan hesaplanır
                                    moved += dy
                                    speed.addPosition(change.uptimeMillis, Offset(0f, moved))
                                    size = (size - dy / screenPx).coerceIn(PANEL_MIN, 1f)
                                    panelSize = size
                                }
                            }
                            .padding(top = 14.dp, bottom = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.width(36.dp).height(4.dp).background(Axon.Trait, RoundedCornerShape(2.dp)))
                    }
                }
                if (hasPanel) {
                    Column(
                        Modifier.fillMaxWidth()
                            .then(if (fixed != null) Modifier.weight(1f) else Modifier.heightIn(max = maxPanel))
                            .verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                    ) {
                        if (phase == Phase.CHOOSE) ChoosePanel(page)
                        if (phase == Phase.CONFIRM) ConfirmPanel(page)
                        if (phase == Phase.TRANSLATED && detail == null) {
                            PageMenu(
                                page, lang,
                                onLang = { lang = it; Translator.setTargetLang(ctx, it) },
                                onCollectAll = {
                                    val list = page.regions.filter { it.ru.isNotBlank() }
                                    list.forEach { parts = Collector.add(ctx, it.ru, page.crop(it)) }
                                    Toast.makeText(ctx, S("%d baloncuk biriktirildi").format(list.size), Toast.LENGTH_SHORT).show()
                                },
                                onClose = onClose,
                            )
                        }
                        if (detail != null) {
                            Text(
                                S("← Sayfaya dön"), style = MaterialTheme.typography.labelLarge, color = Axon.Halo,
                                modifier = Modifier.clickable { closeDetail() }.padding(vertical = 6.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        if (idle || detail != null) {
                            if (idle && parts.isNotEmpty() && busy == null) {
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
                                            detail?.let { page.updateRegion(it, text) }
                                            process(s.first, s.second, text)
                                        }
                                    },
                                    // yapay zekanın düzeltmesi: eğitim örneği DEĞİL (insan doğrulamadı), sadece yeniden oku
                                    onUseFix = { text ->
                                        detail?.let { page.updateRegion(it, text) }
                                        selection?.let { s -> process(s.first, s.second, text) }
                                    },
                                    onCollect = { text ->
                                        if (text.isNotBlank()) {
                                            parts = Collector.add(ctx, text, selection?.first)
                                            reading = null; detail = null
                                            Toast.makeText(ctx, S("%d. parça saklandı. Sonraki sayfada baloncuğa dokun.").format(parts.size), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    speak = speak,
                                    page = detail?.let { id -> PageTranslator.pageTranslation(page.texts.getOrNull(page.regions.indexOfFirst { it.id == id })) },
                                )
                            }
                        }
                    }
                    if (idle) Hairline()
                }
                if (idle) Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GhostButton(S("Kapat"), onClick = onClose)
                    GhostButton(S("Tüm ekran"), onClick = {
                        start = null; end = null; reading = null; selection = null
                        page.choose()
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
    page: Pair<String, String?>? = null, // sayfaya yazılan yapay zeka çevirisi ve kaynağı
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
    // çevrilmiş sayfadan açıldıysa: sayfadaki yazının tamamı (sayfada "…" ile kesilmiş olabilir), altında makine çevirisi
    page?.let { (text, source) ->
        Text(text, style = t.bodyLarge, color = Axon.Encre, modifier = Modifier.fillMaxWidth().copyOnLongPress(S("Çeviri"), text))
        source?.let { Text(S("Uyarlanmış çeviri · %s").format(it), style = t.labelMedium, color = Axon.Halo) }
        Spacer(Modifier.height(10.dp))
    }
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
