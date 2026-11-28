package app.puzyr.ai

import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.puzyr.ui.Axon
import app.puzyr.ui.AxonTheme
import app.puzyr.ui.GhostButton
import app.puzyr.ui.Hairline
import app.puzyr.ui.PrimaryButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Yapay zeka notları ayarları: telefondaki model + bulut anahtarları. */
class AiActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            AxonTheme {
                Column(Modifier.fillMaxSize().background(Axon.Vide).safeDrawingPadding()) { AiScreen(onBack = { finish() }) }
            }
        }
    }
}

@Composable
private fun AiScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = MaterialTheme.typography
    var tick by remember { mutableIntStateOf(0) }
    val installed = remember(tick) { LocalLlm.installed(ctx) }
    val prog = remember(tick) { LocalLlm.progress(ctx) }
    // indirme sürerken her saniye yenile
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }

    var useLocal by remember { mutableStateOf(Notes.useLocal(ctx)) }
    var useCloud by remember { mutableStateOf(Notes.useCloud(ctx)) }
    var auto by remember { mutableStateOf(Notes.auto(ctx)) }
    var test by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text("← Geri", style = t.labelLarge, color = Axon.Halo, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp))
        Spacer(Modifier.height(12.dp))
        Text("Yapay zeka notları", style = t.headlineSmall, color = Axon.Encre)
        Spacer(Modifier.height(4.dp))
        Text(
            "Deyim, argo, atasözü, kültürel gönderme ve ses efektlerini açıklar, daha doğal bir çeviri önerir. " +
                "Önce telefondaki model denenir; yoksa ya da olmazsa bulut.",
            style = t.bodySmall, color = Axon.Cendre,
        )

        Section("Telefondaki model · ${LocalLlm.NAME}")
        Text(
            "İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 2.5 GB. İlk not 10–20 saniye sürebilir, sonrakiler daha hızlı.",
            style = t.bodySmall, color = Axon.Cendre,
        )
        Spacer(Modifier.height(10.dp))
        val downloading = prog != null && !installed &&
            prog.third in listOf(DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED)
        when {
            installed -> {
                Text("Kurulu", style = t.titleSmall, color = Axon.Halo)
                Spacer(Modifier.height(8.dp))
                GhostButton("Modeli sil (2.5 GB boşalt)", onClick = { LocalLlm.delete(ctx); tick++ })
            }
            downloading -> {
                val (done, total, st) = prog!!
                Text(
                    "İndiriliyor: ${done / 1_048_576} / ${total / 1_048_576} MB" +
                        if (st == DownloadManager.STATUS_PAUSED) " · bekliyor (Wi-Fi?)" else "",
                    style = t.bodySmall, color = Axon.Encre,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth(), color = Axon.Halo, trackColor = Axon.Trait)
                Spacer(Modifier.height(8.dp))
                GhostButton("İptal", onClick = { LocalLlm.cancelDownload(ctx); tick++ })
            }
            else -> {
                if (prog?.third == DownloadManager.STATUS_FAILED) {
                    Text("İndirme başarısız oldu. Tekrar dene.", style = t.bodySmall, color = Axon.Cendre); Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Wi-Fi ile indir", onClick = { LocalLlm.startDownload(ctx, wifiOnly = true); tick++ })
                    GhostButton("Mobil veriyle", onClick = { LocalLlm.startDownload(ctx, wifiOnly = false); tick++ })
                }
            }
        }

        Section("Ayarlar")
        Toggle("Telefondaki modeli kullan", useLocal) { useLocal = it; Notes.set(ctx, "aiLocal", it) }
        Hairline()
        Toggle("Bulut yedeğini kullan", useCloud) { useCloud = it; Notes.set(ctx, "aiCloud", it) }
        Hairline()
        Toggle("Notları otomatik getir (her çeviride)", auto) { auto = it; Notes.set(ctx, "aiAuto", it) }

        Section("Bulut anahtarları")
        Text(
            "Her biri ücretsiz hesapla alınır. Anahtar sadece bu telefonda, şifreli saklanır. Sıra: yukarıdan aşağı.",
            style = t.bodySmall, color = Axon.Cendre,
        )
        Cloud.PROVIDERS.forEachIndexed { i, p ->
            if (i > 0) Hairline()
            ProviderRow(p)
        }

        Section("Dene")
        GhostButton("Örnek cümleyle dene", onClick = {
            test = "Deneniyor…"
            scope.launch {
                test = runCatching {
                    Notes.ask(ctx, "Ни пуха ни пера!", "Ne tüy ne kalem!", "tr") { test = "Deneniyor: $it…" }
                }.fold(
                    { r -> "${r.source}\n${r.natural ?: ""}\n" + r.notes.joinToString("\n") { "• $it" } },
                    { "Olmadı: ${it.message}" },
                )
            }
        })
        test?.let { Spacer(Modifier.height(8.dp)); Text(it, style = t.bodySmall, color = Axon.Encre) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ProviderRow(p: Cloud.Provider) {
    val ctx = LocalContext.current
    val t = MaterialTheme.typography
    var saved by remember { mutableStateOf(Cloud.key(ctx, p) != null) }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(Cloud.model(ctx, p)) }
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.label, style = t.titleSmall, color = Axon.Encre, modifier = Modifier.weight(1f))
            Text(if (saved) "Anahtar kayıtlı" else "Anahtar yok", style = t.labelMedium, color = if (saved) Axon.Halo else Axon.Cendre)
        }
        Field(key, { key = it }, if (saved) "Yeni anahtar (değiştirmek için)" else "API anahtarı", secret = true)
        Field(model, { model = it }, "Model adı")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Kaydet", onClick = {
                if (key.isNotBlank()) { Cloud.setKey(ctx, p, key); key = ""; saved = true }
                Cloud.setModel(ctx, p, model)
            })
            if (saved) GhostButton("Anahtarı sil", onClick = { Cloud.setKey(ctx, p, ""); saved = false })
            GhostButton("Anahtar al", onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyUrl))) })
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, secret: Boolean = false) {
    val t = MaterialTheme.typography
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.fillMaxWidth().background(Axon.Graphite, shape).border(1.dp, Axon.Trait, shape).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) Text(hint, style = t.bodyMedium, color = Axon.Cendre)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = t.bodyMedium.copy(color = Axon.Encre), cursorBrush = SolidColor(Axon.Halo),
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Axon.Encre, modifier = Modifier.weight(1f))
        Switch(
            checked = value, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Axon.Vide, checkedTrackColor = Axon.Halo,
                uncheckedThumbColor = Axon.Cendre, uncheckedTrackColor = Axon.Graphite, uncheckedBorderColor = Axon.Trait,
            ),
        )
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(28.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = Axon.Encre)
    Spacer(Modifier.height(8.dp))
}
