package app.puzyr.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.puzyr.BuildConfig
import app.puzyr.ai.AiActivity
import app.puzyr.ai.LocalLlm
import app.puzyr.ai.Notes
import app.puzyr.ocr.TextFinder
import app.puzyr.translate.Translator
import app.puzyr.ui.Axon
import app.puzyr.ui.AxonTheme
import app.puzyr.ui.GhostButton
import app.puzyr.ui.Hairline
import app.puzyr.ui.I18n
import app.puzyr.ui.OptionChip
import app.puzyr.ui.PermissionRow
import app.puzyr.ui.S
import app.puzyr.ui.SectionTitle
import app.puzyr.ui.TextSize
import kotlinx.coroutines.launch

/** Bütün ayarlar tek yerde: görünüm, çeviri, yapay zeka, baloncuk sırası, ses, izinler. */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            AxonTheme {
                Column(Modifier.fillMaxSize().background(Axon.Vide).safeDrawingPadding()) { SettingsScreen(onBack = { finish() }) }
            }
        }
    }
}

@Composable
private fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = MaterialTheme.typography

    // başka ekrandan (izin, yapay zeka ayarları) dönünce yenile
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val overlayOk = remember(refresh) { Settings.canDrawOverlays(ctx) }
    val notifOk = remember(refresh) {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val installOk = remember(refresh) { ctx.packageManager.canRequestPackageInstalls() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    // Rusça TTS var mı?
    var ttsState by remember { mutableStateOf<Boolean?>(null) }
    DisposableEffect(refresh) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { st ->
            ttsState = st == TextToSpeech.SUCCESS &&
                (engine?.isLanguageAvailable(java.util.Locale("ru", "RU")) ?: -2) >= TextToSpeech.LANG_AVAILABLE
            engine?.shutdown()
        }
        onDispose { runCatching { engine?.shutdown() } }
    }

    var lang by remember { mutableStateOf(Translator.targetLang(ctx)) }
    var models by remember { mutableStateOf<String?>(null) }
    var order by remember { mutableStateOf(TextFinder.loadMode(ctx)) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(S("← Geri"), style = t.labelLarge, color = Axon.Halo, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp))
        Spacer(Modifier.height(12.dp))
        Text(S("Ayarlar"), style = t.headlineSmall, color = Axon.Encre)

        // — Görünüm —
        SectionTitle(S("Arayüz dili"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            I18n.LANGS.forEach { (code, label) -> OptionChip(label, selected = I18n.lang.value == code) { I18n.set(ctx, code) } }
        }

        SectionTitle(S("Yazı boyutu"))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextSize.OPTIONS.forEach { (v, label) -> OptionChip(S(label), selected = TextSize.scale.floatValue == v) { TextSize.set(ctx, v) } }
        }

        // — Çeviri —
        SectionTitle(S("Çeviri dili"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Translator.LANGS.forEach { (code, label) ->
                OptionChip(label, selected = lang == code) { lang = code; Translator.setTargetLang(ctx, code) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(S("Çeviri telefonda yapılır. Dil paketleri ilk kullanımda bir kez iner (her biri ~30 MB)."), style = t.bodySmall, color = Axon.Cendre)
        Spacer(Modifier.height(8.dp))
        GhostButton(S("Dil paketlerini şimdi indir"), onClick = {
            models = S("İndiriliyor…")
            scope.launch {
                models = runCatching { Translator.downloadAll() }
                    .fold({ S("Hazır: Türkçe, İngilizce, Fransızca") }, { S("İndirilemedi: %s").format(it.message) })
            }
        })
        models?.let { Spacer(Modifier.height(6.dp)); Text(it, style = t.bodySmall, color = Axon.Cendre) }

        // — Yapay zeka —
        SectionTitle(S("Yapay zeka notları"))
        Text(
            S("Deyim, argo, atasözü ve kültürel notlar.") + " " + remember(refresh) {
                when {
                    LocalLlm.installed(ctx) -> S("Telefondaki model · %s").format(LocalLlm.name(ctx))
                    Notes.sources(ctx).isNotEmpty() -> S("Bulut anahtarı kayıtlı.")
                    else -> S("Henüz kurulmadı.")
                }
            },
            style = t.bodySmall, color = Axon.Cendre,
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(S("Yapay zeka ayarları"), onClick = { ctx.startActivity(Intent(ctx, AiActivity::class.java)) })

        // — Tüm ekran —
        SectionTitle(S("Baloncuk sırası (Tüm ekran)"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextFinder.OrderMode.entries.forEach { m ->
                OptionChip(S(m.label), selected = order == m) { order = m; TextFinder.saveMode(ctx, m) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when (order) {
                TextFinder.OrderMode.AUTO -> S("Yukarıdan aşağı, aynı hizada soldan sağa (webtoon).")
                TextFinder.OrderMode.AUTO_RTL -> S("Yukarıdan aşağı, aynı hizada sağdan sola (manga).")
                TextFinder.OrderMode.MANUAL -> S("Baloncuklara okuma sırasıyla sen dokunursun.")
            },
            style = t.bodySmall, color = Axon.Cendre,
        )

        // — Ses —
        SectionTitle(S("Rusça seslendirme"))
        Text(
            when (ttsState) {
                true -> S("Hazır: \"Dinle\" Rusça okur.")
                false -> S("Telefonda Rusça ses yok. Ayarlar › Metin okuma › Google ses motoru › Ses verilerini yükle › Rusça.")
                null -> S("Kontrol ediliyor…")
            },
            style = t.bodySmall, color = Axon.Cendre,
        )
        if (ttsState == false) {
            Spacer(Modifier.height(8.dp))
            GhostButton(S("Ses ayarlarını aç"), onClick = {
                runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                    .onFailure { runCatching { ctx.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) } }
            })
        }

        // — İzinler —
        SectionTitle(S("Kurulum"))
        PermissionRow(S("Diğer uygulamaların üzerinde göster"), S("Baloncuğun ekranda durması için."), overlayOk) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        }
        Hairline()
        PermissionRow(S("Bildirimler"), S("Baloncuk açıkken bildirimde görünür."), notifOk) {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Hairline()
        PermissionRow(S("Güncellemeleri kurma"), S("Havadan gelen güncellemeler için."), installOk) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
        }
        Hairline()
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Xiaomi / Poco (HyperOS)", style = t.titleSmall, color = Axon.Encre)
            Text(
                S("Uygulama ayarları › Diğer izinler: \"Arka planda açılır pencereler\" ve \"Otomatik başlatma\" açık olsun. Pil tasarrufu: \"Kısıtlama yok\"."),
                style = t.bodySmall, color = Axon.Cendre,
            )
            Spacer(Modifier.height(4.dp))
            GhostButton(S("Uygulama ayarlarını aç"), onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            })
        }

        Spacer(Modifier.height(20.dp))
        Text(S("Sürüm %s").format(BuildConfig.VERSION_NAME), style = t.bodySmall, color = Axon.Cendre)
        Spacer(Modifier.height(24.dp))
    }
}
