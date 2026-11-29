package app.puzyr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Ekranlarda bölüm başlığı. */
@Composable
fun SectionTitle(title: String) {
    Spacer(Modifier.height(28.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = Axon.Encre)
    Spacer(Modifier.height(8.dp))
}

/** Seçenek düğmesi: seçili olan altın. */
@Composable
fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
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

/** İzin satırı: verildiyse "Tamam", yoksa "İzin ver" düğmesi. */
@Composable
fun PermissionRow(title: String, desc: String, ok: Boolean, onFix: () -> Unit) {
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

/** Ayar kartı: başlık, altında sade bir açıklama (soru gibi), sonra seçenekler. */
@Composable
fun SettingCard(title: String, hint: String? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Spacer(Modifier.height(12.dp))
    Column(
        Modifier.fillMaxWidth().background(Axon.Graphite, shape).border(1.dp, Axon.Trait, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Axon.Encre)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Axon.Cendre) }
        }
        content()
    }
}

/** Açılıp kapanan bölüm başlığı ("Gelişmiş" gibi). */
@Composable
fun Expander(title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Axon.Cendre, modifier = Modifier.weight(1f))
        Text(if (open) "▴" else "▾", style = MaterialTheme.typography.titleMedium, color = Axon.Cendre)
    }
}

/** Ana ekranda büyük menü satırı: başlık, açıklama, sağda ok. */
@Composable
fun MenuRow(title: String, desc: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Axon.Encre)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = Axon.Cendre)
        }
        Text("›", style = MaterialTheme.typography.headlineSmall, color = Axon.Cendre)
    }
}
