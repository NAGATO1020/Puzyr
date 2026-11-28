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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.puzyr.bubble.BubbleService
import app.puzyr.update.UpdateChecker
import app.puzyr.update.UpdateInfo
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { HomeScreen() }
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    // Ayarlardan dönünce izinleri yeniden kontrol etmek için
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        update?.let { info ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2E7D32))) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Güncelleme var: ${info.version}", color = Color.White, fontWeight = FontWeight.Bold)
                    if (info.notes.isNotBlank()) Text(info.notes.take(400), color = Color.White)
                    val p = progress
                    if (p != null) {
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    } else {
                        Button(onClick = {
                            if (!installOk) {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")),
                                )
                                return@Button
                            }
                            progress = 0f
                            updateError = null
                            scope.launch {
                                runCatching { UpdateChecker.download(ctx, info) { progress = it } }
                                    .onSuccess { UpdateChecker.install(ctx, it) }
                                    .onFailure { updateError = "İndirme başarısız: ${it.message}" }
                                progress = null
                            }
                        }) { Text(if (installOk) "Güncelle" else "Önce kurulum izni ver") }
                    }
                    updateError?.let { Text(it, color = Color.White) }
                }
            }
        }

        Text("Puzyr", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Rusça çizgi roman okurken ekrandaki baloncuğa dokun, yazıyı seç.")
        Text("Sürüm ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)

        Text("Kurulum", style = MaterialTheme.typography.titleMedium)
        PermissionRow(
            "Diğer uygulamaların üzerinde göster",
            "Baloncuğun ekranda durması için gerekli.",
            overlayOk,
        ) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        }
        PermissionRow("Bildirimler", "Baloncuk açıkken bildirim çubuğunda görünür.", notifOk) {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        PermissionRow("Güncellemeleri kurma", "Havadan gelen güncellemeleri kurabilmek için.", installOk) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
        }
        Card {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Xiaomi / Poco (HyperOS) için", fontWeight = FontWeight.Bold)
                Text(
                    "Uygulama ayarlarında \"Diğer izinler\" bölümünü aç ve şunları etkinleştir: " +
                        "\"Arka planda çalışırken açılır pencereleri göster\" ve \"Otomatik başlatma\". " +
                        "Pil tasarrufunu da \"Kısıtlama yok\" yap.",
                )
                OutlinedButton(onClick = {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
                    )
                }) { Text("Uygulama ayarlarını aç") }
            }
        }

        Spacer(Modifier.padding(4.dp))
        if (running) {
            OutlinedButton(
                onClick = {
                    ctx.startService(Intent(ctx, BubbleService::class.java).setAction(BubbleService.ACTION_STOP))
                    running = false
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Baloncuğu kapat") }
        } else {
            Button(
                onClick = {
                    val mpm = ctx.getSystemService(MediaProjectionManager::class.java)
                    projectionLauncher.launch(mpm.createScreenCaptureIntent())
                },
                enabled = overlayOk && notifOk,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Baloncuğu başlat") }
            if (!overlayOk || !notifOk) Text("Önce yukarıdaki izinleri ver.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PermissionRow(title: String, desc: String, ok: Boolean, onFix: () -> Unit) {
    Card {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text((if (ok) "✓ " else "• ") + title, fontWeight = FontWeight.Bold)
                Text(desc, style = MaterialTheme.typography.bodySmall)
            }
            if (!ok) OutlinedButton(onClick = onFix) { Text("İzin ver") }
        }
    }
}
