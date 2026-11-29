package app.puzyr.capture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.puzyr.ocr.Pt
import app.puzyr.ocr.Region
import app.puzyr.ocr.RegionKind
import app.puzyr.ocr.Regions
import app.puzyr.ocr.Selection
import app.puzyr.ocr.TextFinder
import app.puzyr.ui.Axon
import app.puzyr.ui.S
import kotlin.math.roundToInt

/** Seçim sırasında okuma sırası: elle modda (ya da "Elle" sırasında) dokunuş/çizim sırası, yoksa otomatik. */
fun numberedRegions(sel: Selection, auto: Boolean, mode: TextFinder.OrderMode): List<Region> =
    Regions.order(sel.regions, if (auto) mode else TextFinder.OrderMode.MANUAL, sel.manual)

/** Parmak kaldırılınca verilen karar: sürükleme (yeni alan), uzun basma (sil) ya da dokunma (numara). */
enum class Gesture { TAP, LONG_PRESS, DRAG }

/** [moved]: dokunulan noktadan en uzak mesafe. Bekleyip sonra sürüklemek de sürüklemedir. */
fun gestureOf(moved: Float, heldMs: Long, slop: Float, longMs: Long): Gesture = when {
    moved > slop -> Gesture.DRAG
    heldMs >= longMs -> Gesture.LONG_PRESS
    else -> Gesture.TAP
}

/**
 * Parmak hareketi: çizerken [onStroke] (ekran koordinatı), parmak kalkınca [onEnd]
 * (görüntü pikseli noktalar; moved=false ise dokunma).
 */
fun Modifier.drawGesture(
    shotW: Int, shotH: Int, onStroke: (List<Offset>) -> Unit, onEnd: (points: List<Pt>, moved: Boolean) -> Unit,
): Modifier = pointerInput(shotW, shotH) {
    awaitEachGesture {
        val down = awaitFirstDown()
        var points = listOf(down.position)
        var moved = false
        var lifted = false
        while (!lifted) {
            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            points = points + c.position
            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
            if (moved) { c.consume(); onStroke(points) }
            lifted = !c.pressed
        }
        onStroke(emptyList())
        if (lifted && size.width > 0) onEnd(
            points.map { Pt((it.x * shotW / size.width).roundToInt(), (it.y * shotH / size.height).roundToInt()) }, moved,
        )
    }
}

/** Çizilen noktalardan alan: kutu (ilk-son nokta) ya da serbest şekil; çok küçükse null. */
fun newRegion(kind: RegionKind, id: Int, points: List<Pt>, shotW: Int, shotH: Int): Region? =
    if (kind == RegionKind.BOX) Regions.box(id, points.first(), points.last(), shotW, shotH)
    else Regions.free(id, points, shotW, shotH)

/** Çizim sürerken görünen iz. */
fun DrawScope.drawStroke(stroke: List<Offset>, kind: RegionKind) {
    if (stroke.size < 2) return
    if (kind == RegionKind.BOX) {
        val a = stroke.first(); val b = stroke.last()
        drawRect(
            Axon.Halo, Offset(minOf(a.x, b.x), minOf(a.y, b.y)),
            Size(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y)), style = Stroke(width = 3f),
        )
    } else {
        val path = Path().apply { stroke.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        drawPath(path, Axon.Halo, style = Stroke(width = 4f))
    }
}

/** Kutu / serbest çizim seçimi (ve isteğe bağlı geri al). */
@Composable
fun ToolChips(tool: RegionKind, onTool: (RegionKind) -> Unit, modifier: Modifier = Modifier, onUndo: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(8.dp)
    Row(modifier.background(Axon.Graphite, shape).border(1.dp, Axon.Trait, shape).padding(4.dp)) {
        @Composable
        fun item(text: String, on: Boolean, click: () -> Unit) = Text(
            text, style = MaterialTheme.typography.labelLarge, color = if (on) Axon.Vide else Axon.Encre,
            modifier = Modifier.background(if (on) Axon.Halo else Axon.Graphite, shape)
                .clickable(onClick = click).padding(horizontal = 10.dp, vertical = 6.dp),
        )
        item("▭ " + S("kutu"), tool == RegionKind.BOX) { onTool(RegionKind.BOX) }
        item("✎ " + S("serbest"), tool == RegionKind.FREE) { onTool(RegionKind.FREE) }
        if (onUndo != null) item("↶", false, onUndo)
    }
}

/**
 * Donmuş sayfanın üstünde alan seçimi. Sürükle: yeni alan (kutu ya da serbest şekil). Uzun bas: sil.
 * Dokun: numara ver / geri al (elle numaralamada).
 */
@Composable
fun PageSelectLayer(
    shotW: Int, shotH: Int, sel: Selection, tool: RegionKind, auto: Boolean,
    mode: TextFinder.OrderMode, onChange: (Selection) -> Unit,
) {
    var view by remember { mutableStateOf(IntSize.Zero) }
    var stroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val current by rememberUpdatedState(sel)
    val change by rememberUpdatedState(onChange)
    val kind by rememberUpdatedState(tool)
    val manualTap by rememberUpdatedState(!auto || mode == TextFinder.OrderMode.MANUAL)

    fun img(o: Offset) = Pt((o.x * shotW / view.width).roundToInt(), (o.y * shotH / view.height).roundToInt())

    Box(Modifier.fillMaxSize().onSizeChanged { view = it }) {
        Canvas(
            // Tek algılayıcı: karar parmak kalkınca verilir, bekleyip sürüklemek alttaki alanı silmez
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var points = listOf(down.position)
                    var far = 0f
                    var upAt = down.uptimeMillis
                    var lifted = false
                    while (!lifted) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        upAt = c.uptimeMillis
                        far = maxOf(far, (c.position - down.position).getDistance())
                        points = points + c.position
                        if (far > viewConfiguration.touchSlop) { c.consume(); stroke = points }
                        lifted = !c.pressed
                    }
                    stroke = emptyList()
                    if (!lifted || view.width == 0) return@awaitEachGesture
                    val p = img(down.position)
                    val under = Regions.hit(current.regions, p.x, p.y)
                    val gesture = gestureOf(far, upAt - down.uptimeMillis, viewConfiguration.touchSlop, viewConfiguration.longPressTimeoutMillis)
                    when (gesture) {
                        Gesture.TAP -> if (manualTap && under != null) change(current.toggle(under.id))
                        Gesture.LONG_PRESS -> if (under != null) change(current.remove(under.id))
                        Gesture.DRAG -> {
                            val id = current.nextId()
                            val r = if (kind == RegionKind.BOX) Regions.box(id, p, img(points.last()), shotW, shotH)
                            else Regions.free(id, points.map { img(it) }, shotW, shotH)
                            if (r != null) change(current.add(r))
                        }
                    }
                }
            },
        ) {
            val sx = size.width / shotW; val sy = size.height / shotH
            for (r in current.regions) {
                val color = Axon.Halo
                if (r.kind == RegionKind.FREE) {
                    val path = Path().apply {
                        r.path.forEachIndexed { i, p -> if (i == 0) moveTo(p.x * sx, p.y * sy) else lineTo(p.x * sx, p.y * sy) }
                        close()
                    }
                    drawPath(path, Color(0x33D9C7A3)); drawPath(path, color, style = Stroke(width = 3f))
                } else {
                    val tl = Offset(r.box.l * sx, r.box.t * sy); val sz = Size(r.box.w * sx, r.box.h * sy)
                    drawRect(Color(0x33D9C7A3), tl, sz); drawRect(color, tl, sz, style = Stroke(width = 3f))
                }
            }
            if (stroke.size > 1) {
                if (kind == RegionKind.BOX) {
                    val a = stroke.first(); val b = stroke.last()
                    val tl = Offset(minOf(a.x, b.x), minOf(a.y, b.y))
                    drawRect(Axon.Halo, tl, Size(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y)), style = Stroke(width = 3f))
                } else {
                    val path = Path().apply { stroke.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                    drawPath(path, Axon.Halo, style = Stroke(width = 4f))
                }
            }
        }
        // numara rozetleri
        if (view.width > 0) {
            val order = numberedRegions(sel, auto, mode)
            val half = with(LocalDensity.current) { 10.dp.toPx() }
            for (r in sel.regions) {
                val n = order.indexOfFirst { it.id == r.id } + 1
                val x = r.box.l.toFloat() * view.width / shotW; val y = r.box.t.toFloat() * view.height / shotH
                Text(
                    if (n > 0) n.toString() else "·",
                    style = MaterialTheme.typography.labelMedium, color = Axon.Halo,
                    modifier = Modifier
                        .offset { IntOffset((x - half).toInt().coerceAtLeast(0), (y - half).toInt().coerceAtLeast(0)) }
                        .background(Axon.Graphite, CircleShape)
                        .border(1.dp, Axon.Halo, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** Parmakla sürüklenebilen her şey için: konumu hatırlar, ekranın içinde kalır. */
@Composable
private fun Draggable(startX: Float, startY: Float, content: @Composable (Modifier) -> Unit) {
    var area by remember { mutableStateOf(IntSize.Zero) }
    var self by remember { mutableStateOf(IntSize.Zero) }
    var pos by remember { mutableStateOf<Offset?>(null) }
    fun clamp(o: Offset) = Offset(
        o.x.coerceIn(0f, (area.width - self.width).coerceAtLeast(0).toFloat()),
        o.y.coerceIn(0f, (area.height - self.height).coerceAtLeast(0).toFloat()),
    )
    Box(Modifier.fillMaxSize().onSizeChanged { area = it }) {
        val p = clamp(pos ?: Offset(area.width * startX, area.height * startY))
        val live by rememberUpdatedState(p)
        content(
            Modifier
                .offset { IntOffset(p.x.roundToInt(), p.y.roundToInt()) }
                .onSizeChanged { self = it }
                .pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); pos = clamp(live + d) } },
        )
    }
}

/** Saklanmış panel: dokununca açılır. */
@Composable
fun FloatingBubble(label: String, onClick: () -> Unit) {
    Draggable(0.84f, 0.62f) { m ->
        Box(
            m.size(56.dp).background(Axon.Graphite, CircleShape).border(2.dp, Axon.Halo, CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Text(label, style = MaterialTheme.typography.titleMedium, color = Axon.Halo) }
    }
}

/** Elle seçim araçları, ekranda sürüklenebilir şerit. */
@Composable
fun ToolStrip(tool: RegionKind, onTool: (RegionKind) -> Unit, onUndo: () -> Unit) {
    Draggable(0.03f, 0.04f) { m -> ToolChips(tool, onTool, m, onUndo) }
}
