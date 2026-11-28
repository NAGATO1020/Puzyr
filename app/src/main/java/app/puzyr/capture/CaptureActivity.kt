package app.puzyr.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.puzyr.bubble.BubbleService
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Yakalanan ekranı gösterir. Kullanıcı parmakla bir alan çizer ya da "Tüm ekran" der.
 * 0.1: seçilen alan kaydedilir ve gösterilir. OCR ve çeviri sonraki sürümlerde bu ekrana bağlanacak.
 */
class CaptureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shot = BitmapFactory.decodeFile(BubbleService.captureFile(this).path)
        if (shot == null) { finish(); return }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CaptureScreen(shot, onClose = { finish() }, onSelected = { saveCrop(it) })
            }
        }
    }

    private fun saveCrop(bmp: Bitmap) {
        File(cacheDir, "selection.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

@Composable
private fun CaptureScreen(shot: Bitmap, onClose: () -> Unit, onSelected: (Bitmap) -> Unit) {
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }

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

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Image(
            bitmap = shot.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start = it; end = it; result = null },
                        onDrag = { change, _ -> end = change.position },
                    )
                },
        )
        Canvas(Modifier.fillMaxSize()) {
            val s = start; val e = end
            if (s != null && e != null) {
                val rect = Rect(Offset(min(s.x, e.x), min(s.y, e.y)), Offset(max(s.x, e.x), max(s.y, e.y)))
                drawRect(Color(0x553F6FD8), rect.topLeft, rect.size)
                drawRect(Color(0xFF3F6FD8), rect.topLeft, rect.size, style = Stroke(width = 4f))
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            result?.let { ResultPanel(it) }
            Surface(color = Color(0xEE111318)) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = onClose) { Text("Kapat") }
                    OutlinedButton(onClick = { result = shot; onSelected(shot) }) { Text("Tüm ekran") }
                    Button(
                        onClick = { cropFromView()?.let { result = it; onSelected(it) } },
                        enabled = start != null,
                    ) { Text("Seçimi çevir") }
                }
            }
        }
        if (start == null) {
            Text(
                "Çevirmek istediğin yazının etrafına parmağınla bir kutu çiz",
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp)
                    .background(Color(0xAA000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ResultPanel(bmp: Bitmap) {
    Surface(color = Color(0xF21B1E25), shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Seçilen alan", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
            )
            Text(
                "Yazı okuma (OCR) ve çeviri bir sonraki güncellemede bu panele gelecek.",
                color = Color(0xFFB8C0CC),
            )
        }
    }
}
