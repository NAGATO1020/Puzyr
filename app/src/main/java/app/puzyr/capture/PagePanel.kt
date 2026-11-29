package app.puzyr.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.puzyr.ocr.TextFinder
import app.puzyr.translate.Translator
import app.puzyr.ui.Axon
import app.puzyr.ui.GhostButton
import app.puzyr.ui.PrimaryButton
import app.puzyr.ui.S

/** Sıra seçimi: Otomatik · Sağdan sola · Elle. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun OrderChips(mode: TextFinder.OrderMode, onMode: (TextFinder.OrderMode) -> Unit) {
    val t = MaterialTheme.typography
    Text(S("Sıra numaraları"), style = t.labelMedium, color = Axon.Cendre)
    Spacer(Modifier.height(6.dp))
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextFinder.OrderMode.entries.forEach { m ->
            val sel = m == mode
            val shape = RoundedCornerShape(8.dp)
            Text(
                S(m.label), style = t.labelLarge,
                color = if (sel) Axon.Vide else Axon.Encre,
                modifier = Modifier
                    .background(if (sel) Axon.Halo else Axon.Graphite, shape)
                    .border(1.dp, if (sel) Axon.Halo else Axon.Trait, shape)
                    .clickable { onMode(m) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

/** "Tüm ekran" sonrası: alanları kim seçecek? */
@Composable
fun ChoosePanel(page: PageSession) {
    val t = MaterialTheme.typography
    Text(S("Yazılar nasıl seçilsin?"), style = t.titleMedium, color = Axon.Encre)
    Spacer(Modifier.height(12.dp))
    PrimaryButton(S("Otomatik · uygulama bulsun"), onClick = { page.startAuto() }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    GhostButton(S("Elle · ben seçeyim"), onClick = { page.startManual() }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(14.dp))
    OrderChips(page.mode) { page.chooseMode(it) }
    Spacer(Modifier.height(14.dp))
    GhostButton(S("Geri dön"), onClick = { page.cancel() })
}

/** Baloncuğa dokununca: seçimi onayla. */
@Composable
fun ConfirmPanel(page: PageSession) {
    val t = MaterialTheme.typography
    val n = page.selection.regions.size
    Text(S("%d alan seçildi").format(n), style = t.titleMedium, color = Axon.Encre)
    page.status?.let { Spacer(Modifier.height(4.dp)); Text(it, style = t.bodySmall, color = Axon.Cendre) }
    Spacer(Modifier.height(4.dp))
    Text(S("Dön: sürükle = yeni alan, uzun bas = sil."), style = t.bodySmall, color = Axon.Cendre)
    if (page.auto) {
        Spacer(Modifier.height(12.dp))
        OrderChips(page.mode) { page.chooseMode(it) }
    }
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GhostButton(S("Vazgeç"), onClick = { page.cancel() })
        GhostButton(S("Geri dön"), onClick = { page.backToSelecting() })
        PrimaryButton(S("Onayla"), onClick = { page.confirm() }, enabled = n > 0, modifier = Modifier.weight(1f))
    }
}

/** Çevrilmiş sayfanın menüsü. */
@Composable
fun PageMenu(
    page: PageSession, lang: String, onLang: (String) -> Unit, onCollectAll: () -> Unit, onClose: () -> Unit,
) {
    val t = MaterialTheme.typography
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            S("Çevrilmiş sayfa · ayrıntı için alana dokun"), style = t.labelMedium, color = Axon.Cendre,
            modifier = Modifier.weight(1f),
        )
        Translator.LANGS.forEach { (code, _) ->
            Text(
                code.uppercase(), style = t.labelMedium, color = if (code == lang) Axon.Halo else Axon.Cendre,
                modifier = Modifier.clickable { onLang(code) }.padding(horizontal = 6.dp),
            )
        }
    }
    page.texts.firstNotNullOfOrNull { it.source }?.let {
        Spacer(Modifier.height(4.dp))
        Text(S("Uyarlanmış çeviri · %s").format(it), style = t.labelMedium, color = Axon.Halo)
    }
    page.status?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, style = t.bodySmall, color = Axon.Cendre)
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Axon.Halo, trackColor = Axon.Trait)
    }
    page.error?.let { Spacer(Modifier.height(8.dp)); Text(it, style = t.bodySmall, color = Axon.Cendre) }
    Spacer(Modifier.height(12.dp))
    PrimaryButton(S("Sayfaya dön"), onClick = { page.panelOpen = false }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GhostButton(S("Yeniden çevir"), onClick = { page.retranslate() }, modifier = Modifier.weight(1f))
        GhostButton(S("Sil"), onClick = { page.delete() })
        GhostButton(S("Kapat"), onClick = onClose)
    }
    Spacer(Modifier.height(8.dp))
    GhostButton(S("Hepsini sırayla biriktir"), onClick = onCollectAll, modifier = Modifier.fillMaxWidth())
}
