package app.puzyr.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.puzyr.ai.AiCache
import app.puzyr.ai.Notes
import app.puzyr.dict.Dictionary
import app.puzyr.ocr.Ocr
import app.puzyr.ocr.Region
import app.puzyr.ocr.RegionKind
import app.puzyr.ocr.Regions
import app.puzyr.ocr.Selection
import app.puzyr.ocr.TextFinder
import app.puzyr.store.History
import app.puzyr.store.PageHash
import app.puzyr.store.Pages
import app.puzyr.store.RegionText
import app.puzyr.store.SavedPage
import app.puzyr.translate.Translator
import app.puzyr.ui.S
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun pagesStore(ctx: Context) = Pages(File(ctx.filesDir, "pages"))

/**
 * Sayfa dosyalarına yazma ve silme: ana iş parçacığı dışında, tek sırada (silme, önceki kayıttan sonra çalışır).
 * Ekran kapansa da bekleyen kayıt tamamlanır.
 */
@OptIn(ExperimentalCoroutinesApi::class)
val pageWriter = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

/** Tüm sayfa akışının durumu: seçim → onay → çevrilmiş sayfa; sayfa hafızası. */
class PageSession(private val ctx: Context, private val shot: Bitmap, private val scope: CoroutineScope) {
    var phase by mutableStateOf(Phase.IDLE)
        private set
    var auto by mutableStateOf(true)
        private set
    var tool by mutableStateOf(RegionKind.BOX)
    var mode by mutableStateOf(TextFinder.loadMode(ctx))
        private set
    var selection by mutableStateOf(Selection())
    var regions by mutableStateOf<List<Region>>(emptyList())
        private set
    var texts by mutableStateOf<List<RegionText>>(emptyList())
        private set
    /** Çevrilmiş sayfada panel açık mı (değilse sadece baloncuk). */
    var panelOpen by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var lang = Translator.targetLang(ctx)
    private val byLang = mutableMapOf<String, List<RegionText>>()
    private var pageId: String? = null
    private var imageSaved = false
    private var job: Job? = null
    private var finder: Job? = null
    private val pages = pagesStore(ctx)
    private val cache by lazy { AiCache(File(ctx.filesDir, "ai-lines.json")) }
    private val hash by lazy { pageHash(shot) }

    /** Açılışta: eski sayfaları temizle; bu sayfa kayıtlıysa çevrilmiş hali açılır. [stillIdle]: kullanıcı henüz bir şeye başlamadı. */
    suspend fun open(l: String, stillIdle: () -> Boolean) {
        lang = l
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                val now = System.currentTimeMillis()
                pages.cleanup(now)
                pages.find(hash, shot.width, shot.height)?.also { pages.touch(it.id, now) }
            }.getOrNull()
        } ?: return
        if (phase != Phase.IDLE || !stillIdle()) return
        pageId = saved.id; imageSaved = true
        regions = saved.regions
        byLang.clear(); byLang.putAll(saved.texts)
        phase = Phase.TRANSLATED
        show(l)
    }

    fun choose() { phase = Phase.CHOOSE; error = null }

    fun cancel() {
        finder?.cancel(); status = null
        selection = Selection(); phase = Phase.IDLE
    }

    fun startAuto() {
        auto = true; selection = Selection(); tool = RegionKind.BOX; phase = Phase.SELECTING
        finder?.cancel()
        finder = scope.launch {
            status = S("Yazılar aranıyor…")
            val found = attempt {
                TextFinder.find(ctx, shot) { i, n -> status = S("Okunuyor %d/%d…").format(i, n) }
            }.orEmpty()
            status = null
            if (found.isEmpty()) {
                toast(S("Yazı bulunamadı. Kutuyu sen çizebilirsin."))
                return@launch
            }
            // arama sürerken kullanıcının çizdikleri korunur
            val drawn = selection
            val base = drawn.nextId()
            val mine = TextFinder.toRegions(found).mapIndexed { i, r -> r.copy(id = base + i) }
            selection = Selection(mine + drawn.regions, drawn.manual)
        }
    }

    fun startManual() {
        auto = false; selection = Selection(); phase = Phase.SELECTING
        toast(S("Alanları sırayla çiz, sonra baloncuğa dokun."))
    }

    fun chooseMode(m: TextFinder.OrderMode) {
        mode = m; TextFinder.saveMode(ctx, m)
        if (m == TextFinder.OrderMode.MANUAL && auto && selection.regions.isNotEmpty()) {
            selection = selection.copy(manual = emptyList())
            phase = Phase.SELECTING
        }
    }

    fun toConfirm() { phase = Phase.CONFIRM }
    fun backToSelecting() { phase = Phase.SELECTING }

    fun confirm() {
        if (selection.regions.isEmpty()) return
        finder?.cancel()
        val numbered = numberedRegions(selection, auto, mode)
        // numara verilmeyenler otomatik sırayla sona eklenir
        val rest = Regions.order(selection.regions.filter { it !in numbered }, TextFinder.OrderMode.AUTO, emptyList())
        regions = numbered + rest
        byLang.clear(); texts = blank()
        pageId = System.currentTimeMillis().toString(); imageSaved = false
        phase = Phase.TRANSLATED; panelOpen = false
        translate(force = false)
    }

    /** Tek alan: çiz → çevir (yeni sayfa) ya da çevrilmiş sayfaya yeni alan ekle. */
    fun addRegion(r: Region) {
        if (phase != Phase.TRANSLATED) {
            finder?.cancel()
            byLang.clear(); regions = emptyList(); texts = emptyList()
            pageId = System.currentTimeMillis().toString(); imageSaved = false
            phase = Phase.TRANSLATED
        }
        val empty = RegionText(null, null, null)
        for (k in byLang.keys.toList()) byLang[k] = byLang.getValue(k) + empty
        val id = (regions.maxOfOrNull { it.id } ?: 0) + 1
        regions = regions + r.copy(id = id)
        texts = byLang[lang] ?: (texts + empty)
        panelOpen = false
        translate(force = false)
    }

    /** Son eklenen alanı kaldırır; alan kalmazsa sayfa silinir. */
    fun removeLast() {
        if (regions.size <= 1) { delete(); return }
        job?.cancel(); status = null
        regions = regions.dropLast(1)
        for (k in byLang.keys.toList()) byLang[k] = byLang.getValue(k).take(regions.size)
        texts = byLang[lang] ?: texts.take(regions.size)
        persist(null)
        if (PageTranslator.needsRun(regions, byLang[lang], Notes.sources(ctx).isNotEmpty())) translate(force = false)
    }

    fun setLang(l: String) {
        if (l == lang) return
        lang = l
        if (phase == Phase.TRANSLATED) show(l)
    }

    fun retranslate() { panelOpen = false; translate(force = true) }

    fun delete() {
        job?.cancel()
        pageId?.let { id -> pageWriter.launch { runCatching { pages.delete(id) } } }
        pageId = null; byLang.clear(); regions = emptyList(); texts = emptyList()
        status = null; error = null; panelOpen = false; selection = Selection(); phase = Phase.IDLE
    }

    /** Ayrıntı penceresinde Rusçası düzeltilen alan: o alan yeniden çevrilir. */
    fun updateRegion(id: Int, ru: String) {
        val i = regions.indexOfFirst { it.id == id }
        if (i < 0 || ru.isBlank()) return
        regions = regions.toMutableList().also { it[i] = it[i].copy(ru = ru, confidence = 100) }
        val empty = RegionText(null, null, null)
        for (k in byLang.keys.toList()) {
            val list = byLang.getValue(k)
            if (i < list.size) byLang[k] = list.toMutableList().also { it[i] = empty }
        }
        texts = byLang[lang] ?: blank()
        translate(force = false)
    }

    /** Alanın görüntüsü; serbest şekilde dışarısı beyaz (komşu baloncuğun yazısı karışmasın). */
    fun crop(r: Region): Bitmap {
        val b = r.box
        val w = b.w.coerceIn(1, shot.width - b.l); val h = b.h.coerceIn(1, shot.height - b.t)
        val cut = Bitmap.createBitmap(shot, b.l, b.t, w, h)
        if (r.kind == RegionKind.BOX) return cut
        val out = cut.copy(Bitmap.Config.ARGB_8888, true)
        if (cut !== shot) cut.recycle()
        val path = Path()
        r.path.forEachIndexed { i, p ->
            if (i == 0) path.moveTo((p.x - b.l).toFloat(), (p.y - b.t).toFloat())
            else path.lineTo((p.x - b.l).toFloat(), (p.y - b.t).toFloat())
        }
        path.close()
        path.fillType = Path.FillType.INVERSE_EVEN_ODD
        Canvas(out).drawPath(path, Paint().apply { color = android.graphics.Color.WHITE })
        return out
    }

    private fun blank() = regions.map { RegionText(null, null, null) }

    /** [l] dilinin kayıtlı metinlerini göster; eksik varsa çevir (önbellekteki satırlar için istek gitmez). */
    private fun show(l: String) {
        job?.cancel(); status = null; error = null
        val saved = byLang[l]?.takeIf { it.size == regions.size }
        texts = saved ?: blank()
        if (PageTranslator.needsRun(regions, saved, Notes.sources(ctx).isNotEmpty())) translate(force = false)
    }

    private fun translate(force: Boolean) {
        job?.cancel()
        val l = lang
        job = scope.launch {
            val me = currentCoroutineContext()[Job]
            status = S("Çevriliyor…"); error = null
            try {
                withContext(Dispatchers.IO) { runCatching { Dictionary.load(ctx) } }
                val jpeg = if (imageSaved) null else withContext(Dispatchers.Default) { runCatching { Notes.jpeg(shot) }.getOrNull() }
                val lineCache = withContext(Dispatchers.IO) { cache }
                PageTranslator.run(
                    regions, l, deps(force, lineCache), force,
                    onError = { error = S("Yapay zeka çevirisi alınamadı: %s").format(it.message) },
                ) { rs, ts ->
                    if (l != lang || rs.size != regions.size) return@run
                    regions = rs
                    val old = byLang[l]
                    val merged = ts.mapIndexed { i, t ->
                        val o = old?.getOrNull(i)
                        if (o == null) t
                        else RegionText(t.machine ?: o.machine, t.ai ?: o.ai, t.source ?: o.source, t.fixed ?: o.fixed)
                    }
                    byLang[l] = merged; texts = merged
                    persist(jpeg)
                }
                runCatching { History.save(ctx) }
                if (texts.none { PageTranslator.shown(it) != null } && error == null) {
                    error = S("Çeviri yapılamadı ya da yazı bulunamadı.")
                }
                error?.let { toast(it) }
            } finally {
                if (job === me) status = null
            }
        }
    }

    private fun persist(jpeg: ByteArray?) {
        val id = pageId ?: return
        if (texts.none { PageTranslator.shown(it) != null }) return
        val page = SavedPage(id, System.currentTimeMillis(), hash, shot.width, shot.height, regions, byLang.toMap())
        val image = if (imageSaved) null else jpeg
        imageSaved = true
        pageWriter.launch { runCatching { pages.save(page, image) } }
    }

    private fun deps(force: Boolean, lineCache: AiCache) = PageDeps(
        read = { r ->
            val img = crop(r)
            val o = Ocr.read(ctx, img, fullScreen = false)
            if (img !== shot) img.recycle()
            Ocr.clean(o, fullScreen = false) to o.confidence
        },
        machine = { ru, l ->
            (if (force) null else History.findTranslation(ctx, ru, l)) ?: Translator.translate(ru, l).also { tr ->
                // geçmişe yaz (görüntü parmak izi yok: 0)
                History.add(ctx, History.Entry(System.currentTimeMillis(), 0L, ru, 0).also { it.translations[l] = tr })
            }
        },
        ai = if (Notes.sources(ctx).isEmpty()) null else { lines, l ->
            // sayfanın resmi de gider (Gemini harfleri resimden kontrol eder; tek istek)
            val img = if (Notes.sendImage(ctx)) withContext(Dispatchers.Default) { runCatching { Notes.jpeg(shot) }.getOrNull() } else null
            Notes.askBalloons(ctx, lines, l, img) { status = S("%s uyarlıyor…").format(it) }
        },
        cache = lineCache,
    )

    private fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun pageHash(b: Bitmap): List<Long> {
        val w = 340
        val h = maxOf(32, (b.height.toLong() * w / b.width).toInt())
        val s = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h)
        s.getPixels(px, 0, w, 0, 0, w, h)
        if (s !== b) s.recycle()
        return PageHash.of(
            IntArray(px.size) { i -> val c = px[i]; ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000 },
            w, h,
        )
    }
}
