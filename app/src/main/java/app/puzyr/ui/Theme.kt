package app.puzyr.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.puzyr.R

/** Axon tasarım şartı: siyah zemin, grafit paneller, tek vurgu altın "Halo". Degrade ve parlama yok. */
object Axon {
    val Vide = Color(0xFF000000)      // zemin
    val Graphite = Color(0xFF111113)  // paneller
    val Trait = Color(0xFF24242A)     // 1px ayırıcı çizgiler
    val Encre = Color(0xFFECECEF)     // ana yazı
    val Cendre = Color(0xFF8B8B94)    // ikincil yazı
    val Halo = Color(0xFFD9C7A3)      // tek vurgu: sadece etkin öğe ya da ana eylem
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun geist(w: Int) = Font(
    R.font.geist, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

val Geist = FontFamily(geist(400), geist(500), geist(600))

private val type = Typography(
    headlineSmall = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Geist, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Geist, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Geist, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp),
)

/** Yazı boyutu tercihi (bütün ekranlarda, telefonun kendi ayarının üstüne çarpan). */
object TextSize {
    val OPTIONS = listOf(0.9f to "Küçük", 1f to "Orta", 1.15f to "Büyük", 1.3f to "Çok büyük")
    val scale = androidx.compose.runtime.mutableFloatStateOf(1f)
    private var loaded = false

    fun load(ctx: android.content.Context) {
        if (loaded) return
        scale.floatValue = ctx.getSharedPreferences("puzyr", android.content.Context.MODE_PRIVATE).getFloat("textScale", 1f)
        loaded = true
    }

    fun set(ctx: android.content.Context, v: Float) {
        scale.floatValue = v
        ctx.getSharedPreferences("puzyr", android.content.Context.MODE_PRIVATE).edit().putFloat("textScale", v).apply()
    }
}

@Composable
fun AxonTheme(content: @Composable () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    TextSize.load(ctx)
    I18n.load(ctx)
    val d = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides
            androidx.compose.ui.unit.Density(d.density, d.fontScale * TextSize.scale.floatValue),
    ) { AxonMaterial(content) }
}

@Composable
private fun AxonMaterial(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Axon.Halo, onPrimary = Axon.Vide,
            secondary = Axon.Cendre, onSecondary = Axon.Vide,
            background = Axon.Vide, onBackground = Axon.Encre,
            surface = Axon.Graphite, onSurface = Axon.Encre,
            surfaceVariant = Axon.Graphite, onSurfaceVariant = Axon.Cendre,
            outline = Axon.Trait, outlineVariant = Axon.Trait,
        ),
        typography = type,
        content = content,
    )
}

private val shape = RoundedCornerShape(8.dp)
private val pad = PaddingValues(horizontal = 16.dp, vertical = 10.dp)

/** Ana eylem: altın. Ekranda en fazla bir tane. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, contentPadding = pad,
        colors = ButtonDefaults.buttonColors(
            containerColor = Axon.Halo, contentColor = Axon.Vide,
            disabledContainerColor = Axon.Trait, disabledContentColor = Axon.Cendre,
        ),
    ) { Text(text, maxLines = 1) }
}

/** İkincil eylem: ince çizgili, yazı rengi. */
@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, contentPadding = pad,
        border = BorderStroke(1.dp, Axon.Trait),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Axon.Encre, disabledContentColor = Axon.Cendre),
    ) { Text(text, maxLines = 1) }
}

/** Listelerde satırları ayıran 1px çizgi. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Axon.Trait))
}
