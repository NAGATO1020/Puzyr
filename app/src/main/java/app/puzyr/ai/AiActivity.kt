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
import app.puzyr.ui.S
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
    var model by remember { mutableStateOf(LocalLlm.selected(ctx)) }
    var hfKey by remember { mutableStateOf("") }
    var hfSaved by remember { mutableStateOf(LocalLlm.hfToken(ctx) != null) }
    val installed = remember(tick) { LocalLlm.installed(ctx) }
    val prog = remember(tick) { LocalLlm.progress(ctx) }
    // indirme sürerken her saniye yenile
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }

    var useLocal by remember { mutableStateOf(Notes.useLocal(ctx)) }
    var useCloud by remember { mutableStateOf(Notes.useCloud(ctx)) }
    var auto by remember { mutableStateOf(Notes.auto(ctx)) }
    var cloudFirst by remember { mutableStateOf(Notes.cloudFirst(ctx)) }
    var sendImage by remember { mutableStateOf(Notes.sendImage(ctx)) }
    var advanced by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(S("← Geri"), style = t.labelLarge, color = Axon.Halo, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp))
        Spacer(Modifier.height(12.dp))
        Text(S("Yapay zeka notları"), style = t.headlineSmall, color = Axon.Encre)
        Spacer(Modifier.height(4.dp))
        Text(
            S("Deyim, argo, atasözü, kültürel gönderme ve ses efektlerini açıklar, daha doğal bir çeviri önerir. İnternet varken bulut (Gemini), yokken telefondaki model."),
            style = t.bodySmall, color = Axon.Cendre,
        )
        // şu an hangi sırayla denenecek
        val order = remember(tick) {
            Notes.sources(ctx).joinToString(" › ") { s -> if (s == "local") LocalLlm.name(ctx) else Cloud.PROVIDERS.first { it.id == s }.label }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (order.isBlank()) S("Şu an kullanılabilir yapay zeka yok.") else S("Şu an sıra: %s").format(order),
            style = t.bodySmall, color = Axon.Halo,
        )

        Section(S("İnternet yokken · telefondaki model"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LocalLlm.MODELS.forEach { m ->
                Chip(m.name.substringBefore(" ("), selected = model.id == m.id) {
                    LocalLlm.select(ctx, m); LocalLlm.close(); model = m; tick++
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (model.id == "qwen")
                S("İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 2.5 GB. Hızlı. İngilizce düşünür, çeviriyi ML Kit yapar.")
            else
                S("Google'ın modeli. İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 4.9 GB. Daha yavaş ama Türkçe ve Fransızcayı doğrudan yazar. En az 8 GB RAM'li telefon önerilir."),
            style = t.bodySmall, color = Axon.Cendre,
        )
        if (model.gated && !installed) {
            Spacer(Modifier.height(10.dp))
            Text(
                S("Google bu modeli lisans onayıyla veriyor (bir kez):\n1. Hugging Face'te ücretsiz hesap aç.\n2. \"Lisansı aç\" › sayfadaki lisansı kabul et.\n3. \"Anahtar al\" › New token › Read › oluştur, kopyala, aşağıya yapıştır."),
                style = t.bodySmall, color = Axon.Encre,
            )
            Spacer(Modifier.height(8.dp))
            Field(hfKey, { hfKey = it }, if (hfSaved) S("Anahtar kayıtlı · değiştirmek için yeni anahtar") else S("Hugging Face anahtarı (hf_…)"), secret = true)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(S("Kaydet"), onClick = {
                    if (hfKey.isNotBlank()) { LocalLlm.setHfToken(ctx, hfKey); hfKey = ""; hfSaved = true }
                })
                GhostButton(S("Lisansı aç"), onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(model.page))) })
                GhostButton(S("Anahtar al"), onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LocalLlm.TOKEN_URL))) })
            }
        }
        // seçili olmayan model telefonda yer kaplıyorsa silinebilsin
        LocalLlm.MODELS.filter { it.id != model.id && LocalLlm.installed(ctx, it) }.forEach { other ->
            Spacer(Modifier.height(8.dp))
            GhostButton(S("%s sil (%s boşalt)").format(other.name.substringBefore(" ("), other.sizeLabel), onClick = { LocalLlm.delete(ctx, other); tick++ })
        }
        Spacer(Modifier.height(10.dp))
        val canDownload = !model.gated || hfSaved
        val downloading = prog != null && !installed &&
            prog.third in listOf(DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED)
        when {
            installed -> {
                Text(S("Kurulu"), style = t.titleSmall, color = Axon.Halo)
                Spacer(Modifier.height(8.dp))
                GhostButton(S("Modeli sil (%s boşalt)").format(model.sizeLabel), onClick = { LocalLlm.delete(ctx); tick++ })
            }
            downloading -> {
                val (done, total, st) = prog!!
                Text(
                    S("İndiriliyor: %d / %d MB").format(done / 1_048_576, total / 1_048_576) +
                        if (st == DownloadManager.STATUS_PAUSED) S(" · bekliyor (Wi-Fi?)") else "",
                    style = t.bodySmall, color = Axon.Encre,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth(), color = Axon.Halo, trackColor = Axon.Trait)
                Spacer(Modifier.height(8.dp))
                GhostButton(S("İptal"), onClick = { LocalLlm.cancelDownload(ctx); tick++ })
            }
            else -> {
                if (prog?.third == DownloadManager.STATUS_FAILED) {
                    val reason = LocalLlm.failReason(ctx)
                    Text(
                        if (model.gated && (reason == 401 || reason == 403))
                            S("İndirme reddedildi (%d): anahtar yanlış ya da lisans henüz kabul edilmedi.").format(reason)
                        else S("İndirme başarısız oldu. Tekrar dene."),
                        style = t.bodySmall, color = Axon.Cendre,
                    ); Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(S("Wi-Fi ile indir"), enabled = canDownload, onClick = { LocalLlm.startDownload(ctx, wifiOnly = true); tick++ })
                    GhostButton(S("Mobil veriyle"), enabled = canDownload, onClick = { LocalLlm.startDownload(ctx, wifiOnly = false); tick++ })
                }
            }
        }

        // İnternet varken kullanılan: Gemini (en iyi kalite, ücretsiz anahtar)
        Section(S("İnternet varken · Google Gemini"))
        Text(
            S("En iyi çeviri. Ücretsiz anahtar Google hesabıyla alınır; sadece bu telefonda, şifreli saklanır."),
            style = t.bodySmall, color = Axon.Cendre,
        )
        ProviderRow(Cloud.PROVIDERS.first(), showModel = advanced)

        Section(S("Kullanım"))
        Toggle(S("Her çeviride notları kendiliğinden getir"), auto) { auto = it; Notes.set(ctx, "aiAuto", it) }

        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth().clickable { advanced = !advanced }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(S("Gelişmiş"), style = t.titleMedium, color = Axon.Cendre, modifier = Modifier.weight(1f))
            Text(if (advanced) "▴" else "▾", style = t.titleMedium, color = Axon.Cendre)
        }
        if (advanced) {
            Toggle(S("Telefondaki modeli kullan"), useLocal) { useLocal = it; Notes.set(ctx, "aiLocal", it) }
            Hairline()
            Toggle(S("Bulutu kullan"), useCloud) { useCloud = it; Notes.set(ctx, "aiCloud", it) }
            Hairline()
            Toggle(S("İnternet varsa önce bulut (Gemini)"), cloudFirst) { cloudFirst = it; Notes.set(ctx, "aiCloudFirst", it) }
            Hairline()
            Toggle(S("Gemini'ye baloncuğun resmini de gönder (okuma hatalarını resimden düzeltir)"), sendImage) {
                sendImage = it; Notes.set(ctx, "aiImage", it)
            }
            Section(S("Diğer bulut servisleri"))
            Text(S("Gemini olmazsa sırayla denenir. İsteğe bağlı."), style = t.bodySmall, color = Axon.Cendre)
            Cloud.PROVIDERS.drop(1).forEachIndexed { i, p ->
                if (i > 0) Hairline()
                ProviderRow(p, showModel = true)
            }
        }

        Section(S("Dene"))
        GhostButton(S("Örnek cümleyle dene"), onClick = {
            test = S("Deneniyor…")
            scope.launch {
                test = runCatching {
                    Notes.ask(ctx, "Не действуй мне на нервы.", null, app.puzyr.translate.Translator.targetLang(ctx)) { test = S("Deneniyor: %s…").format(it) }
                }.fold(
                    { r -> "${r.source}\n${r.natural ?: ""}\n" + r.notes.joinToString("\n") { "• $it" } },
                    { S("Olmadı: %s").format(it.message) },
                )
            }
        })
        test?.let { Spacer(Modifier.height(8.dp)); Text(it, style = t.bodySmall, color = Axon.Encre) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ProviderRow(p: Cloud.Provider, showModel: Boolean) {
    val ctx = LocalContext.current
    val t = MaterialTheme.typography
    var saved by remember { mutableStateOf(Cloud.key(ctx, p) != null) }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(Cloud.model(ctx, p)) }
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.label, style = t.titleSmall, color = Axon.Encre, modifier = Modifier.weight(1f))
            Text(if (saved) S("Anahtar kayıtlı") else S("Anahtar yok"), style = t.labelMedium, color = if (saved) Axon.Halo else Axon.Cendre)
        }
        Field(key, { key = it }, if (saved) S("Yeni anahtar (değiştirmek için)") else S("API anahtarı"), secret = true)
        if (showModel) Field(model, { model = it }, S("Model adı"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(S("Kaydet"), onClick = {
                if (key.isNotBlank()) { Cloud.setKey(ctx, p, key); key = ""; saved = true }
                Cloud.setModel(ctx, p, model)
            })
            if (saved) GhostButton(S("Anahtarı sil"), onClick = { Cloud.setKey(ctx, p, ""); saved = false })
            GhostButton(S("Anahtar al"), onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyUrl))) })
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
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Text(
        label, style = MaterialTheme.typography.labelLarge,
        color = if (selected) Axon.Vide else Axon.Encre,
        modifier = Modifier
            .background(if (selected) Axon.Halo else Axon.Vide, shape)
            .border(1.dp, if (selected) Axon.Halo else Axon.Trait, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(28.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = Axon.Encre)
    Spacer(Modifier.height(8.dp))
}
