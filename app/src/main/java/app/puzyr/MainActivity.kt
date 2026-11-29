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
import androidx.compose.foundation.layout.size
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
import app.puzyr.ui.MenuRow
import app.puzyr.ui.PermissionRow
import app.puzyr.ui.SectionTitle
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Puzyr", style = MaterialTheme.typography.headlineSmall, color = Axon.Encre, modifier = Modifier.weight(1f))
            // Ayarlar: sağ üstte dişli
            androidx.compose.material3.Icon(
                androidx.compose.ui.res.painterResource(R.drawable.ic_gear),
                contentDescription = S("Ayarlar"),
                tint = Axon.Encre,
                modifier = Modifier
                    .clickable { ctx.startActivity(Intent(ctx, app.puzyr.settings.SettingsActivity::class.java)) }
                    .padding(10.dp)
                    .size(26.dp),
            )
        }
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

        // Baloncuk için gereken izinler eksikse burada da göster (tamamı Ayarlar › Kurulum'da)
        if (!overlayOk || !notifOk) {
            SectionTitle(S("Kurulum"))
            if (!overlayOk) {
                PermissionRow(S("Diğer uygulamaların üzerinde göster"), S("Baloncuğun ekranda durması için."), overlayOk) {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }
            }
            if (!overlayOk && !notifOk) Hairline()
            if (!notifOk) {
                PermissionRow(S("Bildirimler"), S("Baloncuk açıkken bildirimde görünür."), notifOk) {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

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

        Spacer(Modifier.height(24.dp))
        Hairline()
        MenuRow(
            S("Geçmiş ve kelimeler"),
            S("%d kayıt").format(remember(refresh) { app.puzyr.store.History.count(ctx) }),
        ) { ctx.startActivity(Intent(ctx, app.puzyr.history.HistoryActivity::class.java)) }
        Hairline()
    }
}
