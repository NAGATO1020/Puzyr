package app.puzyr.capture

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.sp
import app.puzyr.ocr.PageText
import app.puzyr.ocr.Region
import app.puzyr.ocr.RegionKind
import app.puzyr.ocr.Regions
import app.puzyr.store.RegionText

/** Serbest şekilde yazı, şeklin çevresindeki kutunun bu kadar içine yazılır (köşeler şeklin dışında kalmasın). */
private const val FREE_INSET = 0.08f

/** Çevrilmiş sayfa: her alan beyaza boyanır, çevirisi üstüne yazılır. Çevirisi olmayan alana dokunulmaz. */
@Composable
fun PageOverlayLayer(
    shotW: Int, shotH: Int, regions: List<Region>, texts: List<RegionText>, tool: RegionKind,
    onTap: (Region) -> Unit, onAdd: (Region) -> Unit,
) {
    val current by rememberUpdatedState(regions)
    val tap by rememberUpdatedState(onTap)
    val add by rememberUpdatedState(onAdd)
    val kind by rememberUpdatedState(tool)
    var stroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    Canvas(
        // Dokun: ayrıntı. Sürükle: sayfaya yeni alan.
        Modifier.fillMaxSize().drawGesture(shotW, shotH, { stroke = it }) { points, moved ->
            if (!moved) Regions.hit(current, points.first().x, points.first().y)?.let { tap(it) }
            else newRegion(kind, 0, points, shotW, shotH)?.let { add(it) }
        },
    ) {
        val sx = size.width / shotW; val sy = size.height / shotH
        fun view(b: PageText.Box) = PageText.Box((b.l * sx).toInt(), (b.t * sy).toInt(), (b.r * sx).toInt(), (b.b * sy).toInt())
        val boxes = regions.map { view(it.box) }
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textAlign = Paint.Align.CENTER }
        val width = { s: String, z: Float -> ink.textSize = z; ink.measureText(s) }
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            regions.forEachIndexed { i, r ->
                val text = texts.getOrNull(i)?.let { PageTranslator.shown(it) } ?: return@forEachIndexed
                val box = boxes[i]
                val inner = if (r.kind == RegionKind.FREE) {
                    val dx = (box.w * FREE_INSET).toInt(); val dy = (box.h * FREE_INSET).toInt()
                    PageText.Box(box.l + dx, box.t + dy, box.r - dx, box.b - dy)
                } else box
                val f = Fit.fit(
                    text, inner, boxes.filterIndexed { j, _ -> j != i }, size.width.toInt(), size.height.toInt(),
                    12.sp.toPx(), 22.sp.toPx(), width,
                )
                if (r.kind == RegionKind.FREE) {
                    val path = Path()
                    r.path.forEachIndexed { k, p -> if (k == 0) path.moveTo(p.x * sx, p.y * sy) else path.lineTo(p.x * sx, p.y * sy) }
                    path.close()
                    c.drawPath(path, white)
                }
                // kutuda her zaman; serbest şekilde sadece yazı için alan büyüdüyse
                if (r.kind == RegionKind.BOX || f.area != inner) {
                    c.drawRect(f.area.l.toFloat(), f.area.t.toFloat(), f.area.r.toFloat(), f.area.b.toFloat(), white)
                }
                ink.textSize = f.size
                val lineH = f.size * Fit.LINE_HEIGHT
                val cx = (f.area.l + f.area.r) / 2f
                var y = (f.area.t + f.area.b - lineH * f.lines.size) / 2f
                for (line in f.lines) {
                    // satırın taban çizgisi
                    c.drawText(line, cx, y + (lineH - ink.descent() - ink.ascent()) / 2f, ink)
                    y += lineH
                }
            }
        }
        drawStroke(stroke, kind)
    }
}
