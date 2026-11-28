package app.puzyr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.puzyr.bubble.BubbleService
import app.puzyr.translate.Translator
import app.puzyr.ui.Axon
import app.puzyr.ui.S
import app.puzyr.ui.AxonTheme
import app.puzyr.ui.GhostButton
import app.puzyr.ui.Hairline
import app.puzyr.ui.PrimaryButton
import app.puzyr.ui.TextSize
import android.speech.tts.TextToSpeech
import app.puzyr.update.UpdateChecker
import app.puzyr.update.UpdateInfo
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            AxonTheme {
                Column(Modifier.fillMaxSize().background(Axon.Vide).safeDrawingPadding()) { HomeScreen() }
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { update = UpdateChecker.check() }

    val overlayOk = remember(refresh) { Settings.canDrawOverlays(ctx) }
    val notifOk = remember(refresh) {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val installOk = remember(refresh) { ctx.packageManager.canRequestPackageInstalls() }
    var running by remember(refresh) { mutableStateOf(BubbleService.isRunning) }

    // Rusça TTS var mı? (ayarlardan dönünce yeniden bakılır)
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

    // Çeviri dili ve modeller
    var lang by remember { mutableStateOf(Translator.targetLang(ctx)) }
    var models by remember { mutableStateOf<String?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK && res.data != null) {
            val i = Intent(ctx, BubbleService::class.java)
                .putExtra(BubbleService.EXTRA_RESULT_CODE, res.resultCode)
                .putExtra(BubbleService.EXTRA_RESULT_DATA, res.data)
            ContextCompat.startForegroundService(ctx, i)
            running = true
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text("Puzyr", style = MaterialTheme.typography.headlineSmall, color = Axon.Encre)
        Spacer(Modifier.height(4.dp))
        Text(
            S("Rusça çizgi roman okurken baloncuğa dokun, yazıyı seç."),
            style = MaterialTheme.typography.bodyMedium, color = Axon.Cendre,
        )
        Text(S("Sürüm %s").format(BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = Axon.Cendre)

        update?.let { info ->
            Spacer(Modifier.height(20.dp))
            Column(
                Modifier.fillMaxWidth()
                    .background(Axon.Graphite, RoundedCornerShape(10.dp))
                    .border(1.dp, Axon.Halo, RoundedCornerShape(10.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(S("Güncelleme var · %s").format(info.version), style = MaterialTheme.typography.titleMedium, color = Axon.Halo)
                if (info.notes.isNotBlank()) {
                    Text(info.notes.take(500), style = MaterialTheme.typography.bodySmall, color = Axon.Encre)
                }
                val p = progress
                if (p != null) {
                    LinearProgressIndicator(
                        progress = { p }, modifier = Modifier.fillMaxWidth(),
                        color = Axon.Halo, trackColor = Axon.Trait,
                    )
                } else {
                    PrimaryButton(if (installOk) S("Güncelle") else S("Kurulum izni ver"), onClick = {
                        if (!installOk) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                            return@PrimaryButton
                        }
                        progress = 0f
                        updateError = null
                        scope.launch {
                            runCatching { UpdateChecker.download(ctx, info) { progress = it } }
                                .onSuccess { UpdateChecker.install(ctx, it) }
                                .onFailure { updateError = S("İndirme başarısız: %s").format(it.message) }
                            progress = null
                        }
                    }, modifier = Modifier.fillMaxWidth())
                }
                updateError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Axon.Cendre) }
            }
        }

        Section(S("Kurulum"))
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
            Text("Xiaomi / Poco (HyperOS)", style = MaterialTheme.typography.titleSmall, color = Axon.Encre)
            Text(
                S("Uygulama ayarları › Diğer izinler: \"Arka planda açılır pencereler\" ve \"Otomatik başlatma\" açık olsun. Pil tasarrufu: \"Kısıtlama yok\"."),
                style = MaterialTheme.typography.bodySmall, color = Axon.Cendre,
            )
            Spacer(Modifier.height(4.dp))
            GhostButton(S("Uygulama ayarlarını aç"), onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            })
        }

        Section(S("Yazı boyutu"))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextSize.OPTIONS.forEach { (v, label) ->
                LangChip(S(label), selected = TextSize.scale.floatValue == v) { TextSize.set(ctx, v) }
            }
        }

        Section(S("Arayüz dili"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            app.puzyr.ui.I18n.LANGS.forEach { (code, label) ->
                LangChip(label, selected = app.puzyr.ui.I18n.lang.value == code) { app.puzyr.ui.I18n.set(ctx, code) }
            }
        }

        Section(S("Geçmiş ve kelimeler"))
        Text(
            S("%d kayıt").format(remember(refresh) { app.puzyr.store.History.count(ctx) }),
            style = MaterialTheme.typography.bodySmall, color = Axon.Cendre,
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(S("Geçmişi aç"), onClick = { ctx.startActivity(Intent(ctx, app.puzyr.history.HistoryActivity::class.java)) })

        Section(S("Yapay zeka notları"))
        Text(
            S("Deyim, argo, atasözü ve kültürel notlar.") + " " + S(remember(refresh) { when {
                app.puzyr.ai.LocalLlm.installed(ctx) -> "Telefondaki model kurulu."
                app.puzyr.ai.Notes.sources(ctx).isNotEmpty() -> "Bulut anahtarı kayıtlı."
                else -> "Henüz kurulmadı."
            } }),
            style = MaterialTheme.typography.bodySmall, color = Axon.Cendre,
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(S("Yapay zeka ayarları"), onClick = { ctx.startActivity(Intent(ctx, app.puzyr.ai.AiActivity::class.java)) })

        Section(S("Baloncuk sırası (Tüm ekran)"))
        var order by remember { mutableStateOf(app.puzyr.ocr.TextFinder.loadMode(ctx)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            app.puzyr.ocr.TextFinder.OrderMode.entries.forEach { m ->
                LangChip(S(m.label),selected = order == m) { order = m; app.puzyr.ocr.TextFinder.saveMode(ctx, m) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when (order) {
                app.puzyr.ocr.TextFinder.OrderMode.AUTO -> S("Yukarıdan aşağı, aynı hizada soldan sağa (webtoon).")
                app.puzyr.ocr.TextFinder.OrderMode.AUTO_RTL -> S("Yukarıdan aşağı, aynı hizada sağdan sola (manga).")
                app.puzyr.ocr.TextFinder.OrderMode.MANUAL -> S("Baloncuklara okuma sırasıyla sen dokunursun.")
            },
            style = MaterialTheme.typography.bodySmall, color = Axon.Cendre,
        )

        Section(S("Rusça seslendirme"))
        Text(
            when (ttsState) {
                true -> S("Hazır: \"Dinle\" Rusça okur.")
                false -> S("Telefonda Rusça ses yok. Ayarlar › Metin okuma › Google ses motoru › Ses verilerini yükle › Rusça.")
                null -> S("Kontrol ediliyor…")
            },
            style = MaterialTheme.typography.bodySmall, color = Axon.Cendre,
        )
        if (ttsState == false) {
            Spacer(Modifier.height(8.dp))
            GhostButton(S("Ses ayarlarını aç"), onClick = {
                runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                    .onFailure { runCatching { ctx.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) } }
            })
        }

        Section(S("Çeviri dili"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Translator.LANGS.forEach { (code, label) ->
                LangChip(label, selected = lang == code) { lang = code; Translator.setTargetLang(ctx, code) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            S("Çeviri telefonda yapılır. Dil paketleri ilk kullanımda bir kez iner (her biri ~30 MB)."),
            style = MaterialTheme.typography.bodySmall, color = Axon.Cendre,
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(S("Dil paketlerini şimdi indir"), onClick = {
            models = S("İndiriliyor…")
            scope.launch {
                models = runCatching { Translator.downloadAll() }
                    .fold({ S("Hazır: Türkçe, İngilizce, Fransızca") }, { S("İndirilemedi: %s").format(it.message) })
            }
        })
        models?.let { Spacer(Modifier.height(6.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = Axon.Cendre) }

        Spacer(Modifier.height(28.dp))
        if (running) {
            GhostButton(S("Baloncuğu kapat"), onClick = {
                ctx.startService(Intent(ctx, BubbleService::class.java).setAction(BubbleService.ACTION_STOP))
                running = false
            }, modifier = Modifier.fillMaxWidth())
        } else {
            PrimaryButton(S("Baloncuğu başlat"), onClick = {
                val mpm = ctx.getSystemService(MediaProjectionManager::class.java)
                projectionLauncher.launch(mpm.createScreenCaptureIntent())
            }, enabled = overlayOk && notifOk, modifier = Modifier.fillMaxWidth())
            if (!overlayOk || !notifOk) {
                Spacer(Modifier.height(8.dp))
                Text(S("Önce yukarıdaki izinleri ver."), style = MaterialTheme.typography.bodySmall, color = Axon.Cendre)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            S("Baloncuğu kapatmak için basılı tutup alttaki X'in üzerine bırak."),
            style = MaterialTheme.typography.bodySmall, color = Axon.Cendre,
        )
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(28.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = Axon.Encre)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun LangChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Axon.Vide else Axon.Encre,
        modifier = Modifier
            .background(if (selected) Axon.Halo else Axon.Graphite, shape)
            .border(1.dp, if (selected) Axon.Halo else Axon.Trait, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun PermissionRow(title: String, desc: String, ok: Boolean, onFix: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Axon.Encre)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = Axon.Cendre)
        }
        if (ok) Text(S("Tamam"), style = MaterialTheme.typography.labelMedium, color = Axon.Cendre)
        else GhostButton(S("İzin ver"), onClick = onFix)
    }
}
