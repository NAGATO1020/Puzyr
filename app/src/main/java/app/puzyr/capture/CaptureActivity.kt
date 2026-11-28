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
import app.puzyr.ocr.Ocr
import app.puzyr.ocr.TextCleaner
import app.puzyr.store.History
import app.puzyr.translate.Translator
import app.puzyr.translate.Translit
import app.puzyr.ui.Axon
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
    val words: List<Triple<String, String, String?>>, // kelime, okunuş, anlam
    val confidence: Int,
    val fromCache: Boolean,
    val error: String? = null,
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

    private fun speak(text: String) {
        if (!ttsReady) {
            Toast.makeText(this, "Rusça ses paketi yok: Ayarlar › Metin okuma › Rusça indir", Toast.LENGTH_LONG).show()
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

    /** Metin elde → okunuş + çeviri + kelimeler. */
    suspend fun explain(ru: String, conf: Int, hash: Long, fromCache: Boolean): Reading {
        val translit = Translit.text(ru)
        val translation = runCatching {
            History.findTranslation(ctx, ru, lang) ?: run {
                busy = "Çevriliyor…"
                Translator.translate(ru, lang)
            }
        }
        val words = TextCleaner.words(ru).map { it.lowercase() }.distinct().take(40)
        val glosses = words.map { w ->
            val g = History.findWord(ctx, w, lang) ?: runCatching { Translator.translate(w, lang) }.getOrNull()
            Triple(w, Translit.word(w), g)
        }
        val entry = History.findByImage(ctx, hash)?.takeIf { it.ru == ru }
            ?: History.Entry(System.currentTimeMillis(), hash, ru, conf).also { History.add(ctx, it) }
        translation.getOrNull()?.let { entry.translations[lang] = it }
        glosses.forEach { (w, _, g) -> if (g != null) entry.words["$w|$lang"] = g }
        runCatching { History.save(ctx) }
        return Reading(
            ru, translit, translation.getOrNull(), glosses, conf, fromCache,
            error = translation.exceptionOrNull()?.let {
                "Çeviri yapılamadı. İlk kullanımda dil paketi için internet gerekir. (${it.message})"
            },
        )
    }

    fun process(bmp: Bitmap, full: Boolean, overrideText: String? = null) {
        scope.launch {
            reading = null
            busy = "Okunuyor…"
            val hash = History.dHash(bmp)
            val r = runCatching {
                if (overrideText != null) {
                    explain(overrideText, 100, hash, false)
                } else {
                    val cached = History.findByImage(ctx, hash)
                    if (cached != null) explain(cached.ru, cached.confidence, hash, true)
                    else {
                        val o = Ocr.read(ctx, bmp, full)
                        val ru = TextCleaner.clean(o.raw)
                        if (ru.isBlank()) Reading("", "", null, emptyList(), o.confidence, false,
                            "Yazı bulunamadı. Kutuyu sadece yazının etrafına çiz.")
                        else explain(ru, o.confidence, hash, false)
                    }
                }
            }.getOrElse { Reading("", "", null, emptyList(), 0, false, "Hata: ${it.message}") }
            reading = r
            busy = null
        }
    }

    LaunchedEffect(lang) {
        val s = selection; val r = reading
        if (s != null && r != null && r.ru.isNotBlank()) process(s.first, s.second, r.ru)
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
                        onDragStart = { start = it; end = it; reading = null; selection = null },
                        onDrag = { change, _ -> end = change.position },
                    )
                },
        )
        Canvas(Modifier.fillMaxSize()) {
            val s = start; val e = end
            if (s != null && e != null) {
                val rect = Rect(Offset(min(s.x, e.x), min(s.y, e.y)), Offset(max(s.x, e.x), max(s.y, e.y)))
                drawRect(Color(0x33D9C7A3), rect.topLeft, rect.size)
                drawRect(Axon.Halo, rect.topLeft, rect.size, style = Stroke(width = 3f))
            }
        }

        if (start == null) {
            Text(
                "Çevirmek istediğin yazının etrafına bir kutu çiz",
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
            val maxPanel = maxHeight * 0.62f
            Column(
                Modifier.fillMaxWidth()
                    .background(Axon.Graphite, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .navigationBarsPadding(),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Axon.Trait))
                if (busy != null || reading != null) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = maxPanel).verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        busy?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = Axon.Cendre)
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Axon.Halo, trackColor = Axon.Trait)
                        }
                        reading?.let { r ->
                            ResultPanel(
                                r, lang,
                                onLang = { lang = it; Translator.setTargetLang(ctx, it) },
                                onRetranslate = { text -> selection?.let { process(it.first, it.second, text) } },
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
                    GhostButton("Kapat", onClick = onClose)
                    GhostButton("Tüm ekran", onClick = {
                        start = null; end = null
                        selection = shot to true
                        process(shot, true)
                    }, enabled = busy == null)
                    PrimaryButton("Çevir", onClick = {
                        cropFromView()?.let { selection = it to false; process(it, false) }
                    }, enabled = start != null && busy == null, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ResultPanel(
    r: Reading,
    lang: String,
    onLang: (String) -> Unit,
    onRetranslate: (String) -> Unit,
    speak: (String) -> Unit,
) {
    var edited by remember(r.ru) { mutableStateOf(r.ru) }
    val t = MaterialTheme.typography

    if (r.ru.isBlank()) {
        Text(r.error ?: "Yazı bulunamadı.", style = t.bodyMedium, color = Axon.Cendre)
        return
    }

    // Rusça (düzeltilebilir)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Rusça", Modifier.weight(1f))
        if (r.fromCache) Text("önbellekten", style = t.labelMedium, color = Axon.Cendre)
        Spacer(Modifier.width(12.dp))
        Text(
            "Dinle", style = t.labelLarge, color = Axon.Halo,
            modifier = Modifier.clickable { speak(edited) }.padding(vertical = 4.dp, horizontal = 2.dp),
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
        Text("Okuma emin değil (%${r.confidence}). Yanlış harf varsa yukarıda düzelt.", style = t.bodySmall, color = Axon.Cendre)
    }
    if (edited != r.ru) {
        Spacer(Modifier.height(8.dp))
        GhostButton("Düzeltilmiş metni çevir", onClick = { onRetranslate(edited.trim()) })
    }

    Spacer(Modifier.height(16.dp))
    Label("Okunuş")
    Spacer(Modifier.height(4.dp))
    Text(r.translit, style = t.bodyMedium, color = Axon.Encre)

    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Çeviri", Modifier.weight(1f))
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
    Text(r.translation ?: r.error ?: "", style = t.bodyLarge, color = if (r.translation != null) Axon.Encre else Axon.Cendre)

    if (r.words.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        Label("Kelimeler")
        Spacer(Modifier.height(4.dp))
        r.words.forEachIndexed { i, (w, tr, g) ->
            if (i > 0) Hairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(w, style = t.bodyMedium, color = Axon.Encre)
                    Text(tr, style = t.bodySmall, color = Axon.Cendre)
                }
                Text(g ?: "—", style = t.bodyMedium, color = Axon.Encre, modifier = Modifier.weight(1f))
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Text(
        "Sözlük biçimi, dilbilgisi ve deyim notları sonraki güncellemelerde.",
        style = t.bodySmall, color = Axon.Cendre,
    )
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Axon.Cendre, modifier = modifier)
}
