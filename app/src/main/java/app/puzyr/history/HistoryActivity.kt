package app.puzyr.history

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.puzyr.dict.Dictionary
import app.puzyr.ocr.TextCleaner
import app.puzyr.store.History
import app.puzyr.store.Training
import app.puzyr.translate.Translator
import app.puzyr.translate.Translit
import app.puzyr.ui.Axon
import app.puzyr.ui.AxonTheme
import app.puzyr.ui.GhostButton
import app.puzyr.ui.Hairline
import app.puzyr.ui.S
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Geçmiş (aranabilir) + kelime defteri + dışa aktarma. */
class HistoryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            AxonTheme {
                Column(Modifier.fillMaxSize().background(Axon.Vide).safeDrawingPadding()) { HistoryScreen(onBack = { finish() }) }
            }
        }
    }
}

private data class Vocab(val lemma: String, val translit: String, val meaning: String?, val count: Int)

@Composable
private fun HistoryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val t = MaterialTheme.typography
    val lang = remember { Translator.targetLang(ctx) }
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf(0) }
    val entries = remember(version) { History.entries(ctx) }
    var vocab by remember(version) { mutableStateOf<List<Vocab>?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val canRestore = remember(version) { History.hasBackup(ctx) }

    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Axon.Graphite,
            title = { Text(S("Geçmiş temizlensin mi?"), color = Axon.Encre) },
            text = {
                Text(
                    S("%d kayıt, kelime defteri ve yapay zeka notları temizlenir. Fikrini değiştirirsen \"Geri al\" ile geri gelir. OCR eğitim verisi silinmez.").format(entries.size),
                    color = Axon.Cendre,
                )
            },
            confirmButton = {
                Text(S("Temizle"), style = t.labelLarge, color = Axon.Halo, modifier = Modifier.clickable {
                    History.clear(ctx); confirmClear = false; open = null; version++
                }.padding(12.dp))
            },
            dismissButton = {
                Text(S("Vazgeç"), style = t.labelLarge, color = Axon.Encre, modifier = Modifier.clickable { confirmClear = false }.padding(12.dp))
            },
        )
    }
    val fmt = remember { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()) }

    LaunchedEffect(tab) {
        if (tab == 1 && vocab == null) vocab = withContext(Dispatchers.Default) { buildVocab(ctx, entries, lang) }
    }

    fun share(file: File, mime: String) {
        val uri = FileProvider.getUriForFile(ctx, "app.puzyr.files", file)
        ctx.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            S("Dışa aktar"),
        ))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(S("← Geri"), style = t.labelLarge, color = Axon.Halo, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp))
        Spacer(Modifier.height(12.dp))
        Text(S("Geçmiş ve kelimeler"), style = t.headlineSmall, color = Axon.Encre)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(S("Geçmiş"), S("Kelimeler"), S("Dışa aktar")).forEachIndexed { i, label ->
                val sel = i == tab
                val shape = RoundedCornerShape(8.dp)
                Text(
                    label, style = t.labelLarge, color = if (sel) Axon.Vide else Axon.Encre,
                    modifier = Modifier.background(if (sel) Axon.Halo else Axon.Graphite, shape)
                        .border(1.dp, if (sel) Axon.Halo else Axon.Trait, shape)
                        .clickable { tab = i }.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (tab < 2) {
            val shape = RoundedCornerShape(8.dp)
            Column(Modifier.fillMaxWidth().background(Axon.Graphite, shape).border(1.dp, Axon.Trait, shape).padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (query.isEmpty()) Text(S("Ara"), style = t.bodyMedium, color = Axon.Cendre)
                BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = t.bodyMedium.copy(color = Axon.Encre), cursorBrush = SolidColor(Axon.Halo), modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        val q = query.trim().lowercase()
        when (tab) {
            0 -> {
                val list = entries.filter { e ->
                    q.isEmpty() || e.ru.lowercase().contains(q) || e.translations.values.any { it.lowercase().contains(q) } ||
                        e.notes.values.any { it.lowercase().contains(q) }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(S("%d kayıt").format(entries.size), style = t.bodySmall, color = Axon.Cendre, modifier = Modifier.weight(1f))
                    if (canRestore) Text(S("Geri al"), style = t.labelLarge, color = Axon.Halo,
                        modifier = Modifier.clickable { History.restore(ctx); version++ }.padding(8.dp))
                    if (entries.isNotEmpty()) Text(S("Temizle"), style = t.labelLarge, color = Axon.Encre,
                        modifier = Modifier.clickable { confirmClear = true }.padding(8.dp))
                }
                if (list.isEmpty()) Text(S("Henüz kayıt yok."), style = t.bodySmall, color = Axon.Cendre)
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(list, key = { _, e -> e.ru }) { i, e ->
                        if (i > 0) Hairline()
                        val isOpen = open == e.ru
                        Column(
                            Modifier.fillMaxWidth().clickable { open = if (isOpen) null else e.ru }.padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row {
                                Text(e.ru, style = t.bodyMedium, color = Axon.Encre, modifier = Modifier.weight(1f), maxLines = if (isOpen) 20 else 2)
                                Text(fmt.format(Date(e.time)), style = t.labelMedium, color = Axon.Cendre)
                            }
                            val tr = e.translations[lang] ?: e.translations.values.firstOrNull()
                            tr?.let { Text(it, style = t.bodySmall, color = Axon.Cendre, maxLines = if (isOpen) 20 else 2) }
                            if (isOpen) {
                                Text(Translit.text(e.ru) { Dictionary.stressOf(Dictionary.lookup(it)) }, style = t.bodySmall, color = Axon.Cendre)
                                e.translations.forEach { (l, v) -> if (v != tr) Text("${l.uppercase()} · $v", style = t.bodySmall, color = Axon.Cendre) }
                                e.notes[lang]?.let { History.splitNotes(it) }?.let { (src, nat, notes) ->
                                    nat?.let { Text(it, style = t.bodyMedium, color = Axon.Encre) }
                                    notes.forEach { Text("• $it", style = t.bodySmall, color = Axon.Encre) }
                                    Text(src, style = t.labelMedium, color = Axon.Cendre)
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                val v = vocab
                if (v == null) Text(S("Hesaplanıyor…"), style = t.bodySmall, color = Axon.Cendre)
                else {
                    Text(S("Sıklığa göre, en çok karşılaştığın kelimeler."), style = t.bodySmall, color = Axon.Cendre)
                    Spacer(Modifier.height(6.dp))
                    val list = v.filter { q.isEmpty() || it.lemma.contains(q) || (it.meaning?.lowercase()?.contains(q) == true) }
                    LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(list, key = { _, w -> w.lemma }) { i, w ->
                            if (i > 0) Hairline()
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(w.lemma, style = t.bodyMedium, color = Axon.Encre)
                                    Text(w.translit, style = t.bodySmall, color = Axon.Cendre)
                                }
                                Text(w.meaning ?: "—", style = t.bodyMedium, color = Axon.Encre, modifier = Modifier.weight(1f))
                                Text(S("%d kez").format(w.count), style = t.labelMedium, color = Axon.Halo)
                            }
                        }
                    }
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(S("%d kayıt").format(entries.size), style = t.bodySmall, color = Axon.Cendre)
                GhostButton(S("Geçmişi JSON olarak paylaş"), onClick = {
                    val day = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
                    val out = File(ctx.cacheDir, "export/puzyr-gecmis-$day.json").apply { parentFile?.mkdirs() }
                    History.exportFile(ctx).copyTo(out, overwrite = true)
                    share(out, "application/json")
                }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                val n = remember { Training.count(ctx) }
                Text(S("OCR eğitim verisi · %d düzeltme").format(n), style = t.titleSmall, color = Axon.Encre)
                Text(
                    S("Yanlış okunan bir yazıyı düzeltip yeniden çevirdiğinde, baloncuk görüntüsü ve doğru metin burada birikir. 1.0'da OCR bu örneklerle eğitilecek."),
                    style = t.bodySmall, color = Axon.Cendre,
                )
                GhostButton(S("Eğitim verisini paylaş"), onClick = {
                    if (n == 0) { Toast.makeText(ctx, S("Henüz kayıt yok."), Toast.LENGTH_SHORT).show(); return@GhostButton }
                    share(Training.zip(ctx, File(ctx.cacheDir, "export/puzyr-ocr-egitim.zip")), "application/zip")
                }, enabled = n > 0, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** Geçmişteki bütün metinlerden sözlük biçimine göre sayım. Anlam: önce geçmişte kayıtlı, sonra sözlüğün İngilizcesi. */
private fun buildVocab(ctx: android.content.Context, entries: List<History.Entry>, lang: String): List<Vocab> {
    runCatching { Dictionary.load(ctx) }
    val counts = mutableMapOf<String, Int>()
    val accented = mutableMapOf<String, String>()
    val en = mutableMapOf<String, String>()
    val meanings = mutableMapOf<String, String>()
    for (e in entries) {
        e.words.forEach { (k, v) -> if (k.endsWith("|$lang")) meanings[k.substringBefore('|')] = v }
        for (w in TextCleaner.words(e.ru)) {
            val a = Dictionary.lookup(w).firstOrNull()
            val lemma = a?.lemma?.bare ?: w.lowercase()
            counts[lemma] = (counts[lemma] ?: 0) + 1
            a?.lemma?.let { accented[lemma] = it.accented; en[lemma] = it.en.substringBefore(';') }
        }
    }
    return counts.entries.sortedByDescending { it.value }.map { (l, c) ->
        val acc = accented[l]
        Vocab(
            lemma = l,
            translit = Translit.word(l, acc?.indexOf('\'')?.minus(1) ?: -1),
            meaning = meanings[l] ?: en[l]?.ifBlank { null },
            count = c,
        )
    }
}
