package app.puzyr.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf

/**
 * Arayüz dili: Türkçe (asıl), Français, English.
 * Metinler kodda Türkçe yazılır; S("…") seçili dile çevirir. Tabloda yoksa Türkçe kalır.
 * Not: dilbilgisi açıklamaları Türkçe eklerle anlatıldığı için Türkçe kalır.
 */
object I18n {
    val LANGS = listOf("tr" to "Türkçe", "fr" to "Français", "en" to "English")
    val lang = mutableStateOf("tr")
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        lang.value = ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).getString("uiLang", "tr") ?: "tr"
        loaded = true
    }

    fun set(ctx: Context, code: String) {
        lang.value = code
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).edit().putString("uiLang", code).apply()
    }

    fun t(tr: String): String = when (lang.value) {
        "en" -> EN[tr] ?: tr
        "fr" -> FR[tr] ?: tr
        else -> tr
    }
}

/** Arayüz metni. Biçimli metinler için: S("Sürüm %s").format(v) */
fun S(tr: String): String = I18n.t(tr)

private val EN: Map<String, String> = mapOf(
    // ana ekran
    "Rusça çizgi roman okurken baloncuğa dokun, yazıyı seç." to "While reading a Russian comic, tap the bubble and select the text.",
    "Sürüm %s" to "Version %s",
    "Güncelleme var · %s" to "Update available · %s",
    "Güncelle" to "Update",
    "Kurulum izni ver" to "Allow installs",
    "İndirme başarısız: %s" to "Download failed: %s",
    "Kurulum" to "Setup",
    "Diğer uygulamaların üzerinde göster" to "Display over other apps",
    "Baloncuğun ekranda durması için." to "So the bubble can stay on screen.",
    "Bildirimler" to "Notifications",
    "Baloncuk açıkken bildirimde görünür." to "Shown in notifications while the bubble is on.",
    "Güncellemeleri kurma" to "Install updates",
    "Havadan gelen güncellemeler için." to "For over-the-air updates.",
    "Tamam" to "Done",
    "İzin ver" to "Allow",
    "Uygulama ayarları › Diğer izinler: \"Arka planda açılır pencereler\" ve \"Otomatik başlatma\" açık olsun. Pil tasarrufu: \"Kısıtlama yok\"." to
        "App settings › Other permissions: turn on \"Display pop-up windows while running in the background\" and \"Autostart\". Battery saver: \"No restrictions\".",
    "Uygulama ayarlarını aç" to "Open app settings",
    "Arayüz dili" to "App language",
    "Yazı boyutu" to "Text size",
    "Küçük" to "Small", "Orta" to "Medium", "Büyük" to "Large", "Çok büyük" to "Extra large",
    "Yapay zeka notları" to "AI notes",
    "Deyim, argo, atasözü ve kültürel notlar." to "Idioms, slang, proverbs and cultural notes.",
    "Telefondaki model kurulu." to "On-device model installed.",
    "Bulut anahtarı kayıtlı." to "Cloud key saved.",
    "Henüz kurulmadı." to "Not set up yet.",
    "Yapay zeka ayarları" to "AI settings",
    "Geçmiş ve kelimeler" to "History and words",
    "Geçmişi aç" to "Open history",
    "%d kayıt" to "%d entries",
    "Baloncuk sırası (Tüm ekran)" to "Balloon order (full screen)",
    "Otomatik" to "Automatic", "Sağdan sola" to "Right to left", "Elle" to "Manual",
    "Yukarıdan aşağı, aynı hizada soldan sağa (webtoon)." to "Top to bottom, left to right on the same line (webtoon).",
    "Yukarıdan aşağı, aynı hizada sağdan sola (manga)." to "Top to bottom, right to left on the same line (manga).",
    "Baloncuklara okuma sırasıyla sen dokunursun." to "You tap the balloons in reading order.",
    "Rusça seslendirme" to "Russian speech",
    "Hazır: \"Dinle\" Rusça okur." to "Ready: \"Listen\" reads Russian aloud.",
    "Telefonda Rusça ses yok. Ayarlar › Metin okuma › Google ses motoru › Ses verilerini yükle › Rusça." to
        "No Russian voice on this phone. Settings › Text-to-speech › Google engine › Install voice data › Russian.",
    "Kontrol ediliyor…" to "Checking…",
    "Ses ayarlarını aç" to "Open voice settings",
    "Çeviri dili" to "Translation language",
    "Çeviri telefonda yapılır. Dil paketleri ilk kullanımda bir kez iner (her biri ~30 MB)." to
        "Translation runs on the phone. Language packs download once on first use (~30 MB each).",
    "Dil paketlerini şimdi indir" to "Download language packs now",
    "İndiriliyor…" to "Downloading…",
    "Hazır: Türkçe, İngilizce, Fransızca" to "Ready: Turkish, English, French",
    "İndirilemedi: %s" to "Could not download: %s",
    "OCR modeli" to "OCR model",
    "Çizgi roman yazısıyla eğitilmiş bir Tesseract modeli (.traineddata) yükleyebilirsin." to
        "You can load a Tesseract model (.traineddata) trained on comic lettering.",
    "Kendi modelin kullanılıyor (%d MB)." to "Using your own model (%d MB).",
    "Uygulamanın varsayılan modeli kullanılıyor." to "Using the app's default model.",
    "OCR modeli yükle" to "Load OCR model",
    "Varsayılan modele dön" to "Back to default model",
    "Varsayılan modele dönüldü." to "Back to the default model.",
    "Model deneniyor…" to "Checking the model…",
    "Yüklendi. Bundan sonraki okumalar bu modelle yapılır." to "Loaded. Next readings will use this model.",
    "Yüklenemedi: %s" to "Could not load: %s",
    "Baloncuğu kapat" to "Stop bubble",
    "Baloncuğu başlat" to "Start bubble",
    "Önce yukarıdaki izinleri ver." to "Grant the permissions above first.",
    "Baloncuğu kapatmak için basılı tutup alttaki X'in üzerine bırak." to "To close the bubble, hold it and drop it on the X at the bottom.",
    // yakalama ekranı
    "Çevirmek istediğin yazının etrafına bir kutu çiz" to "Draw a box around the text you want to translate",
    "Kapat" to "Close", "Tüm ekran" to "Full screen", "Çevir" to "Translate",
    "Okunuyor…" to "Reading…", "Çevriliyor…" to "Translating…", "Yazılar aranıyor…" to "Looking for text…",
    "Okunuyor %d/%d…" to "Reading %d/%d…",
    "Yazı bulunamadı. Kutuyu sadece yazının etrafına çiz." to "No text found. Draw the box only around the text.",
    "Yazı bulunamadı." to "No text found.",
    "Hata: %s" to "Error: %s",
    "Çeviri yapılamadı. İlk kullanımda dil paketi için internet gerekir. (%s)" to "Translation failed. The first use needs internet for the language pack. (%s)",
    "Çeviri" to "Translation", "Rusça" to "Russian", "önbellekten" to "from cache", "Kopyala" to "Copy", "Dinle" to "Listen",
    "Okuma emin değil (%%%d). Yanlış harf varsa yukarıda düzelt." to "Reading is uncertain (%d%%). Fix any wrong letters above.",
    "Düzeltilmiş metni çevir" to "Translate corrected text",
    "Okunuş · vurgulu hece büyük harf" to "Pronunciation · stressed syllable in capitals",
    "Kelimeler · %d" to "Words · %d", "Gizle" to "Hide", "Göster" to "Show",
    "sözlükte: %s" to "dictionary: %s",
    "Biriktir · cümle sonraki sayfada devam ediyor" to "Collect · sentence continues on the next page",
    "Uzun bas: kopyala. Sözlük: OpenRussian.org ve Wiktionary (CC BY-SA)." to "Long press: copy. Dictionary: OpenRussian.org and Wiktionary (CC BY-SA).",
    "%s kopyalandı" to "%s copied", "Kopyalandı" to "Copied", "Okunuş" to "Pronunciation", "Kelime" to "Word",
    "%d. parça saklandı. Sonraki sayfada baloncuğa dokun." to "Part %d saved. Tap the bubble on the next page.",
    "Biriken parçalar · %d" to "Collected parts · %d", "Temizle" to "Clear", "Birlikte çevir" to "Translate together",
    "Bulunan baloncuklar · %d · ayrıntı için dokun" to "Balloons found · %d · tap for details",
    "Hepsini sırayla biriktir" to "Collect all in order", "%d baloncuk biriktirildi" to "%d balloons collected",
    "← Bütün baloncuklar" to "← All balloons",
    "Sıra numaraları" to "Order numbers",
    "Okuma sırasına göre ekrandaki baloncuklara dokun (%d/%d). Yanlış dokunduysan aynı baloncuğa tekrar dokun." to
        "Tap the balloons in reading order (%d/%d). Tapped the wrong one? Tap it again.",
    "Sıfırla" to "Reset", "Bitti" to "Done", "Yeniden numarala" to "Renumber",
    "Notlar" to "Notes", "Doğal çeviri" to "Natural translation", "Özel bir ifade yok." to "Nothing special here.",
    "Hazırlanıyor…" to "Preparing…", "%s düşünüyor…" to "%s is thinking…", "Not alınamadı: %s" to "Could not get a note: %s",
    "Yapay zeka kurulmadı. Ana ekran › Yapay zeka ayarları: modeli indir ya da ücretsiz bir anahtar gir." to
        "AI is not set up. Home › AI settings: download the model or enter a free key.",
    "Deyim / argo notu iste" to "Ask for idiom / slang note",
    "Rusça ses paketi yok: Ayarlar › Metin okuma › Rusça indir" to "No Russian voice: Settings › Text-to-speech › download Russian",
    // yapay zeka ayarları
    "← Geri" to "← Back",
    "Deyim, argo, atasözü, kültürel gönderme ve ses efektlerini açıklar, daha doğal bir çeviri önerir. Önce telefondaki model denenir; yoksa ya da olmazsa bulut." to
        "Explains idioms, slang, proverbs, cultural references and sound effects, and suggests a more natural translation. The on-device model is tried first; otherwise the cloud.",
    "Telefondaki model · %s" to "On-device model · %s",
    "İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 2.5 GB. İlk not 10–20 saniye sürebilir, sonrakiler daha hızlı." to
        "Works offline, free. Downloaded once: 2.5 GB. The first note can take 10–20 seconds; later ones are faster.",
    "Kurulu" to "Installed", "Modeli sil (2.5 GB boşalt)" to "Delete model (free 2.5 GB)",
    "İndiriliyor: %d / %d MB" to "Downloading: %d / %d MB", " · bekliyor (Wi-Fi?)" to " · waiting (Wi-Fi?)",
    "İptal" to "Cancel", "İndirme başarısız oldu. Tekrar dene." to "Download failed. Try again.",
    "Wi-Fi ile indir" to "Download on Wi-Fi", "Mobil veriyle" to "Use mobile data",
    "Ayarlar" to "Settings", "Telefondaki modeli kullan" to "Use on-device model", "Bulut yedeğini kullan" to "Use cloud fallback",
    "Notları otomatik getir (her çeviride)" to "Get notes automatically (every translation)",
    "Bulut anahtarları" to "Cloud keys",
    "Her biri ücretsiz hesapla alınır. Anahtar sadece bu telefonda, şifreli saklanır. Sıra: yukarıdan aşağı." to
        "Each one is free with an account. Keys stay encrypted on this phone only. Order: top to bottom.",
    "Anahtar kayıtlı" to "Key saved", "Anahtar yok" to "No key", "Yeni anahtar (değiştirmek için)" to "New key (to replace)",
    "API anahtarı" to "API key", "Model adı" to "Model name", "Kaydet" to "Save", "Anahtarı sil" to "Delete key", "Anahtar al" to "Get a key",
    "Dene" to "Test", "Örnek cümleyle dene" to "Test with a sample sentence", "Deneniyor…" to "Testing…",
    "Deneniyor: %s…" to "Testing: %s…", "Olmadı: %s" to "Failed: %s",
    // geçmiş
    "Geçmiş" to "History", "Kelimeler" to "Words", "Ara" to "Search",
    "Henüz kayıt yok." to "No entries yet.",
    "Dışa aktar" to "Export", "Geçmişi JSON olarak paylaş" to "Share history as JSON",
    "OCR eğitim verisi · %d düzeltme" to "OCR training data · %d corrections",
    "Eğitim verisini paylaş" to "Share training data",
    "Yanlış okunan bir yazıyı düzeltip yeniden çevirdiğinde, baloncuk görüntüsü ve doğru metin burada birikir. 1.0'da OCR bu örneklerle eğitilecek." to
        "When you fix a misread text and translate again, the balloon image and the correct text are kept here. In 1.0 the OCR will be trained with these.",
    "%d kez" to "%d×", "Sıklığa göre, en çok karşılaştığın kelimeler." to "By frequency: the words you meet most.",
    "Hesaplanıyor…" to "Calculating…",
    "Makine: %s" to "Machine: %s", "%s uyarlıyor…" to "%s is adapting…",
    "Yapay zeka çevirisi alınamadı: %s" to "AI translation failed: %s", "Uyarlanmış çeviri · %s" to "Adapted translation · %s",
    "Okunan: %s · yapay zeka düzeltti" to "Read: %s · fixed by AI", "Yapay zeka okumayı düzeltti" to "AI fixed the reading",
    "Düzeltilmiş metni kullan" to "Use the fixed text",
    "Gemini'ye baloncuğun resmini de gönder (okuma hatalarını resimden düzeltir)" to "Also send the balloon image to Gemini (fixes reading mistakes from the image)",
    "sözlükte yok · muhtemelen isim" to "not in dictionary · probably a name",
    "Telefondaki model" to "On-device model",
    // 0.8.3: sade ayarlar, geçmişi temizleme
    "Rusça hangi dile çevrilsin?" to "Translate Russian into which language?", "Uygulama dili" to "App language",
    "Menüler ve düğmeler hangi dilde olsun?" to "Which language for menus and buttons?",
    "Bütün ekranlarda yazılar ne kadar büyük olsun?" to "How big should text be on every screen?",
    "Yapay zeka" to "AI", "Deyimleri ve argoyu açıklar, çeviriyi doğal hale getirir." to "Explains idioms and slang, makes the translation natural.",
    "Kurulmadı." to "Not set up.", "Şu an kullanılan: %s" to "Now using: %s", "Yapay zekayı ayarla" to "Set up AI",
    "Tüm ekranda baloncuk sırası" to "Balloon order on full screen", "Sayfadaki baloncuklar hangi sırayla okunsun?" to "In which order should the page's balloons be read?",
    "Sesli okuma" to "Read aloud", "\"Dinle\" düğmesi Rusçayı sesli okur." to "The \"Listen\" button reads the Russian aloud.", "Hazır." to "Ready.",
    "İzinler" to "Permissions", "Baloncuğun çalışması ve güncellemeler için." to "For the bubble and for updates.",
    "Hepsi tamam." to "All granted.", "%d izin eksik." to "%d permission(s) missing.", "Ayrıntıları göster" to "Show details",
    "Gelişmiş" to "Advanced", "Çeviri paketleri" to "Translation packs",
    "İnternet varken · Google Gemini" to "When online · Google Gemini",
    "En iyi çeviri. Ücretsiz anahtar Google hesabıyla alınır; sadece bu telefonda, şifreli saklanır." to "Best translation. Get a free key with your Google account; it is stored only on this phone, encrypted.",
    "Kullanım" to "Usage", "Her çeviride notları kendiliğinden getir" to "Fetch notes automatically for every translation",
    "Bulutu kullan" to "Use the cloud", "Diğer bulut servisleri" to "Other cloud services",
    "Gemini olmazsa sırayla denenir. İsteğe bağlı." to "Tried in order if Gemini fails. Optional.",
    "İnternet yokken · telefondaki model" to "When offline · on-device model",
    "Geçmiş temizlensin mi?" to "Clear history?",
    "%d kayıt, kelime defteri ve yapay zeka notları temizlenir. Fikrini değiştirirsen \"Geri al\" ile geri gelir. OCR eğitim verisi silinmez." to
        "%d entries, the word notebook and AI notes will be cleared. Changed your mind? \"Undo\" brings them back. OCR training data is kept.",
    "Temizle" to "Clear", "Vazgeç" to "Cancel", "Geri al" to "Undo",
    "Deyim, argo, atasözü, kültürel gönderme ve ses efektlerini açıklar, daha doğal bir çeviri önerir. İnternet varken bulut (Gemini), yokken telefondaki model." to
        "Explains idioms, slang, proverbs, cultural references and sound effects, and suggests a more natural translation. Cloud (Gemini) when online, on-device model when offline.",
    "Şu an kullanılabilir yapay zeka yok." to "No AI available right now.", "Şu an sıra: %s" to "Current order: %s",
    "İnternet varsa önce bulut (Gemini)" to "Cloud first when online (Gemini)",
    "Dil, yazı boyutu, çeviri, yapay zeka, ses, izinler" to "Language, text size, translation, AI, voice, permissions",
    "İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 2.5 GB. Hızlı. İngilizce düşünür, çeviriyi ML Kit yapar." to
        "Works offline, free. Downloaded once: 2.5 GB. Fast. Thinks in English; ML Kit does the translation.",
    "Google'ın modeli. İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 4.9 GB. Daha yavaş ama Türkçe ve Fransızcayı doğrudan yazar. En az 8 GB RAM'li telefon önerilir." to
        "Google's model. Works offline, free. Downloaded once: 4.9 GB. Slower, but writes Turkish and French directly. A phone with at least 8 GB RAM is recommended.",
    "Google bu modeli lisans onayıyla veriyor (bir kez):\n1. Hugging Face'te ücretsiz hesap aç.\n2. \"Lisansı aç\" › sayfadaki lisansı kabul et.\n3. \"Anahtar al\" › New token › Read › oluştur, kopyala, aşağıya yapıştır." to
        "Google requires a license agreement for this model (once):\n1. Create a free Hugging Face account.\n2. \"Open license\" › accept the license on the page.\n3. \"Get key\" › New token › Read › create, copy, paste below.",
    "Anahtar kayıtlı · değiştirmek için yeni anahtar" to "Key saved · enter a new one to change it",
    "Hugging Face anahtarı (hf_…)" to "Hugging Face key (hf_…)", "Lisansı aç" to "Open license",
    "%s sil (%s boşalt)" to "Delete %s (free %s)", "Modeli sil (%s boşalt)" to "Delete model (free %s)",
    "İndirme reddedildi (%d): anahtar yanlış ya da lisans henüz kabul edilmedi." to "Download refused (%d): wrong key or license not accepted yet.",
    // sayfa çevirisi
    "OCR motoru" to "OCR engine",
    "Yazıyı hangi motor okusun? PaddleOCR (Apache 2.0) daha doğru okur; sorun çıkarsa Tesseract." to
        "Which engine should read the text? PaddleOCR (Apache 2.0) is more accurate; use Tesseract if there is a problem.",
    "Eğitilmiş bir PaddleOCR okuma modeli (.onnx) yükleyebilirsin." to "You can load a trained PaddleOCR reading model (.onnx).",
    "Çevirmek istediğin yazının etrafını çiz" to "Draw around the text you want to translate",
    "%d alan seçildi" to "%d areas selected", "Alanları sırayla çiz, sonra baloncuğa dokun." to "Draw the areas in order, then tap the bubble.",
    "Dön: sürükle = yeni alan, uzun bas = sil." to "Back on the page: drag = new area, long press = delete.",
    "Elle · ben seçeyim" to "Manual · I'll select", "Geri dön" to "Back", "Onayla" to "Confirm",
    "Otomatik · uygulama bulsun" to "Automatic · let the app find them", "Sayfaya dön" to "Back to page", "Sil" to "Delete",
    "Yazı bulunamadı. Kutuyu sen çizebilirsin." to "No text found. You can draw the box yourself.",
    "Yazılar nasıl seçilsin?" to "How should the text be selected?", "Yeniden çevir" to "Translate again",
    "kutu" to "box", "serbest" to "freehand",
    "Çeviri yapılamadı ya da yazı bulunamadı." to "Translation failed or no text was found.",
    "Çevrilmiş sayfa · ayrıntı için alana dokun" to "Translated page · tap an area for details", "← Sayfaya dön" to "← Back to page",
    "Kayıtlı sayfalar" to "Saved pages",
    "Çevrilen sayfalar telefonda saklanır; son açılışından 10 gün sonra kendiliğinden silinir." to
        "Translated pages are kept on the phone and deleted automatically 10 days after you last open them.",
    "%d sayfa kayıtlı." to "%d pages saved.", "Hepsini sil" to "Delete all", "Silmek için bir daha dokun" to "Tap again to delete",
)

private val FR: Map<String, String> = mapOf(
    "Rusça çizgi roman okurken baloncuğa dokun, yazıyı seç." to "Pendant la lecture d'une BD russe, touche la bulle et sélectionne le texte.",
    "Sürüm %s" to "Version %s",
    "Güncelleme var · %s" to "Mise à jour disponible · %s",
    "Güncelle" to "Mettre à jour",
    "Kurulum izni ver" to "Autoriser l'installation",
    "İndirme başarısız: %s" to "Échec du téléchargement : %s",
    "Kurulum" to "Configuration",
    "Diğer uygulamaların üzerinde göster" to "Afficher par-dessus les autres applis",
    "Baloncuğun ekranda durması için." to "Pour que la bulle reste à l'écran.",
    "Bildirimler" to "Notifications",
    "Baloncuk açıkken bildirimde görünür." to "Visible dans les notifications quand la bulle est active.",
    "Güncellemeleri kurma" to "Installer les mises à jour",
    "Havadan gelen güncellemeler için." to "Pour les mises à jour automatiques.",
    "Tamam" to "OK",
    "İzin ver" to "Autoriser",
    "Uygulama ayarları › Diğer izinler: \"Arka planda açılır pencereler\" ve \"Otomatik başlatma\" açık olsun. Pil tasarrufu: \"Kısıtlama yok\"." to
        "Paramètres de l'appli › Autres autorisations : active « Fenêtres pop-up en arrière-plan » et « Démarrage automatique ». Économie de batterie : « Aucune restriction ».",
    "Uygulama ayarlarını aç" to "Ouvrir les paramètres de l'appli",
    "Arayüz dili" to "Langue de l'appli",
    "Yazı boyutu" to "Taille du texte",
    "Küçük" to "Petit", "Orta" to "Moyen", "Büyük" to "Grand", "Çok büyük" to "Très grand",
    "Yapay zeka notları" to "Notes IA",
    "Deyim, argo, atasözü ve kültürel notlar." to "Expressions, argot, proverbes et notes culturelles.",
    "Telefondaki model kurulu." to "Modèle local installé.",
    "Bulut anahtarı kayıtlı." to "Clé cloud enregistrée.",
    "Henüz kurulmadı." to "Pas encore configuré.",
    "Yapay zeka ayarları" to "Paramètres IA",
    "Geçmiş ve kelimeler" to "Historique et mots",
    "Geçmişi aç" to "Ouvrir l'historique",
    "%d kayıt" to "%d entrées",
    "Baloncuk sırası (Tüm ekran)" to "Ordre des bulles (plein écran)",
    "Otomatik" to "Automatique", "Sağdan sola" to "De droite à gauche", "Elle" to "Manuel",
    "Yukarıdan aşağı, aynı hizada soldan sağa (webtoon)." to "De haut en bas, de gauche à droite sur une même ligne (webtoon).",
    "Yukarıdan aşağı, aynı hizada sağdan sola (manga)." to "De haut en bas, de droite à gauche sur une même ligne (manga).",
    "Baloncuklara okuma sırasıyla sen dokunursun." to "Tu touches les bulles dans l'ordre de lecture.",
    "Rusça seslendirme" to "Lecture vocale russe",
    "Hazır: \"Dinle\" Rusça okur." to "Prêt : « Écouter » lit le russe.",
    "Telefonda Rusça ses yok. Ayarlar › Metin okuma › Google ses motoru › Ses verilerini yükle › Rusça." to
        "Pas de voix russe sur ce téléphone. Paramètres › Synthèse vocale › moteur Google › Installer les données vocales › Russe.",
    "Kontrol ediliyor…" to "Vérification…",
    "Ses ayarlarını aç" to "Ouvrir les réglages vocaux",
    "Çeviri dili" to "Langue de traduction",
    "Çeviri telefonda yapılır. Dil paketleri ilk kullanımda bir kez iner (her biri ~30 MB)." to
        "La traduction se fait sur le téléphone. Les packs de langue se téléchargent une fois (~30 Mo chacun).",
    "Dil paketlerini şimdi indir" to "Télécharger les packs maintenant",
    "İndiriliyor…" to "Téléchargement…",
    "Hazır: Türkçe, İngilizce, Fransızca" to "Prêt : turc, anglais, français",
    "İndirilemedi: %s" to "Téléchargement impossible : %s",
    "OCR modeli" to "Modèle OCR",
    "Çizgi roman yazısıyla eğitilmiş bir Tesseract modeli (.traineddata) yükleyebilirsin." to
        "Tu peux charger un modèle Tesseract (.traineddata) entraîné sur le lettrage de BD.",
    "Kendi modelin kullanılıyor (%d MB)." to "Ton propre modèle est utilisé (%d Mo).",
    "Uygulamanın varsayılan modeli kullanılıyor." to "Le modèle par défaut de l'appli est utilisé.",
    "OCR modeli yükle" to "Charger un modèle OCR",
    "Varsayılan modele dön" to "Revenir au modèle par défaut",
    "Varsayılan modele dönüldü." to "Modèle par défaut rétabli.",
    "Model deneniyor…" to "Vérification du modèle…",
    "Yüklendi. Bundan sonraki okumalar bu modelle yapılır." to "Chargé. Les prochaines lectures utiliseront ce modèle.",
    "Yüklenemedi: %s" to "Chargement impossible : %s",
    "Baloncuğu kapat" to "Arrêter la bulle",
    "Baloncuğu başlat" to "Lancer la bulle",
    "Önce yukarıdaki izinleri ver." to "Accorde d'abord les autorisations ci-dessus.",
    "Baloncuğu kapatmak için basılı tutup alttaki X'in üzerine bırak." to "Pour fermer la bulle, maintiens-la et dépose-la sur le X en bas.",
    "Çevirmek istediğin yazının etrafına bir kutu çiz" to "Trace un cadre autour du texte à traduire",
    "Kapat" to "Fermer", "Tüm ekran" to "Plein écran", "Çevir" to "Traduire",
    "Okunuyor…" to "Lecture…", "Çevriliyor…" to "Traduction…", "Yazılar aranıyor…" to "Recherche du texte…",
    "Okunuyor %d/%d…" to "Lecture %d/%d…",
    "Yazı bulunamadı. Kutuyu sadece yazının etrafına çiz." to "Aucun texte trouvé. Trace le cadre juste autour du texte.",
    "Yazı bulunamadı." to "Aucun texte trouvé.",
    "Hata: %s" to "Erreur : %s",
    "Çeviri yapılamadı. İlk kullanımda dil paketi için internet gerekir. (%s)" to "Traduction impossible. La première fois, Internet est nécessaire pour le pack de langue. (%s)",
    "Çeviri" to "Traduction", "Rusça" to "Russe", "önbellekten" to "depuis le cache", "Kopyala" to "Copier", "Dinle" to "Écouter",
    "Okuma emin değil (%%%d). Yanlış harf varsa yukarıda düzelt." to "Lecture incertaine (%d %%). Corrige les lettres fausses ci-dessus.",
    "Düzeltilmiş metni çevir" to "Traduire le texte corrigé",
    "Okunuş · vurgulu hece büyük harf" to "Prononciation · syllabe accentuée en majuscules",
    "Kelimeler · %d" to "Mots · %d", "Gizle" to "Masquer", "Göster" to "Afficher",
    "sözlükte: %s" to "dictionnaire : %s",
    "Biriktir · cümle sonraki sayfada devam ediyor" to "Garder · la phrase continue page suivante",
    "Uzun bas: kopyala. Sözlük: OpenRussian.org ve Wiktionary (CC BY-SA)." to "Appui long : copier. Dictionnaire : OpenRussian.org et Wiktionary (CC BY-SA).",
    "%s kopyalandı" to "%s copié", "Kopyalandı" to "Copié", "Okunuş" to "Prononciation", "Kelime" to "Mot",
    "%d. parça saklandı. Sonraki sayfada baloncuğa dokun." to "Partie %d gardée. Touche la bulle à la page suivante.",
    "Biriken parçalar · %d" to "Parties gardées · %d", "Temizle" to "Effacer", "Birlikte çevir" to "Traduire ensemble",
    "Bulunan baloncuklar · %d · ayrıntı için dokun" to "Bulles trouvées · %d · touche pour le détail",
    "Hepsini sırayla biriktir" to "Tout garder dans l'ordre", "%d baloncuk biriktirildi" to "%d bulles gardées",
    "← Bütün baloncuklar" to "← Toutes les bulles",
    "Sıra numaraları" to "Numéros d'ordre",
    "Okuma sırasına göre ekrandaki baloncuklara dokun (%d/%d). Yanlış dokunduysan aynı baloncuğa tekrar dokun." to
        "Touche les bulles dans l'ordre de lecture (%d/%d). Erreur ? Touche à nouveau la même bulle.",
    "Sıfırla" to "Réinitialiser", "Bitti" to "Terminé", "Yeniden numarala" to "Renuméroter",
    "Notlar" to "Notes", "Doğal çeviri" to "Traduction naturelle", "Özel bir ifade yok." to "Rien de particulier.",
    "Hazırlanıyor…" to "Préparation…", "%s düşünüyor…" to "%s réfléchit…", "Not alınamadı: %s" to "Note impossible : %s",
    "Yapay zeka kurulmadı. Ana ekran › Yapay zeka ayarları: modeli indir ya da ücretsiz bir anahtar gir." to
        "IA non configurée. Accueil › Paramètres IA : télécharge le modèle ou saisis une clé gratuite.",
    "Deyim / argo notu iste" to "Demander une note (expression / argot)",
    "Rusça ses paketi yok: Ayarlar › Metin okuma › Rusça indir" to "Pas de voix russe : Paramètres › Synthèse vocale › télécharger le russe",
    "← Geri" to "← Retour",
    "Deyim, argo, atasözü, kültürel gönderme ve ses efektlerini açıklar, daha doğal bir çeviri önerir. Önce telefondaki model denenir; yoksa ya da olmazsa bulut." to
        "Explique les expressions, l'argot, les proverbes, les références culturelles et les onomatopées, et propose une traduction plus naturelle. Le modèle local passe d'abord, sinon le cloud.",
    "Telefondaki model · %s" to "Modèle local · %s",
    "İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 2.5 GB. İlk not 10–20 saniye sürebilir, sonrakiler daha hızlı." to
        "Fonctionne hors ligne, gratuit. Téléchargé une fois : 2,5 Go. La première note peut prendre 10 à 20 s, les suivantes vont plus vite.",
    "Kurulu" to "Installé", "Modeli sil (2.5 GB boşalt)" to "Supprimer le modèle (libérer 2,5 Go)",
    "İndiriliyor: %d / %d MB" to "Téléchargement : %d / %d Mo", " · bekliyor (Wi-Fi?)" to " · en attente (Wi-Fi ?)",
    "İptal" to "Annuler", "İndirme başarısız oldu. Tekrar dene." to "Échec du téléchargement. Réessaie.",
    "Wi-Fi ile indir" to "Télécharger en Wi-Fi", "Mobil veriyle" to "Données mobiles",
    "Ayarlar" to "Réglages", "Telefondaki modeli kullan" to "Utiliser le modèle local", "Bulut yedeğini kullan" to "Utiliser le cloud en secours",
    "Notları otomatik getir (her çeviride)" to "Notes automatiques (à chaque traduction)",
    "Bulut anahtarları" to "Clés cloud",
    "Her biri ücretsiz hesapla alınır. Anahtar sadece bu telefonda, şifreli saklanır. Sıra: yukarıdan aşağı." to
        "Chacune est gratuite avec un compte. Les clés restent chiffrées sur ce téléphone. Ordre : de haut en bas.",
    "Anahtar kayıtlı" to "Clé enregistrée", "Anahtar yok" to "Pas de clé", "Yeni anahtar (değiştirmek için)" to "Nouvelle clé (pour remplacer)",
    "API anahtarı" to "Clé API", "Model adı" to "Nom du modèle", "Kaydet" to "Enregistrer", "Anahtarı sil" to "Supprimer la clé", "Anahtar al" to "Obtenir une clé",
    "Dene" to "Tester", "Örnek cümleyle dene" to "Tester avec une phrase", "Deneniyor…" to "Test…",
    "Deneniyor: %s…" to "Test : %s…", "Olmadı: %s" to "Échec : %s",
    "Geçmiş" to "Historique", "Kelimeler" to "Mots", "Ara" to "Rechercher",
    "Henüz kayıt yok." to "Aucune entrée pour l'instant.",
    "Dışa aktar" to "Exporter", "Geçmişi JSON olarak paylaş" to "Partager l'historique en JSON",
    "OCR eğitim verisi · %d düzeltme" to "Données d'entraînement OCR · %d corrections",
    "Eğitim verisini paylaş" to "Partager les données d'entraînement",
    "Yanlış okunan bir yazıyı düzeltip yeniden çevirdiğinde, baloncuk görüntüsü ve doğru metin burada birikir. 1.0'da OCR bu örneklerle eğitilecek." to
        "Quand tu corriges un texte mal lu et le retraduis, l'image de la bulle et le bon texte sont gardés ici. En 1.0, l'OCR sera entraîné avec.",
    "%d kez" to "%d×", "Sıklığa göre, en çok karşılaştığın kelimeler." to "Par fréquence : les mots que tu croises le plus.",
    "Hesaplanıyor…" to "Calcul…",
    "Makine: %s" to "Machine : %s", "%s uyarlıyor…" to "%s adapte…",
    "Yapay zeka çevirisi alınamadı: %s" to "Traduction IA impossible : %s", "Uyarlanmış çeviri · %s" to "Traduction adaptée · %s",
    "Okunan: %s · yapay zeka düzeltti" to "Lu : %s · corrigé par l'IA", "Yapay zeka okumayı düzeltti" to "L'IA a corrigé la lecture",
    "Düzeltilmiş metni kullan" to "Utiliser le texte corrigé",
    "Gemini'ye baloncuğun resmini de gönder (okuma hatalarını resimden düzeltir)" to "Envoyer aussi l'image de la bulle à Gemini (corrige les erreurs de lecture d'après l'image)",
    "sözlükte yok · muhtemelen isim" to "absent du dictionnaire · sans doute un nom",
    "Telefondaki model" to "Modèle local",
    // 0.8.3: sade ayarlar, geçmişi temizleme
    "Rusça hangi dile çevrilsin?" to "Traduire le russe en quelle langue ?", "Uygulama dili" to "Langue de l'application",
    "Menüler ve düğmeler hangi dilde olsun?" to "Quelle langue pour les menus et les boutons ?",
    "Bütün ekranlarda yazılar ne kadar büyük olsun?" to "Quelle taille de texte sur tous les écrans ?",
    "Yapay zeka" to "IA", "Deyimleri ve argoyu açıklar, çeviriyi doğal hale getirir." to "Explique expressions et argot, rend la traduction naturelle.",
    "Kurulmadı." to "Non configurée.", "Şu an kullanılan: %s" to "Utilisée maintenant : %s", "Yapay zekayı ayarla" to "Configurer l'IA",
    "Tüm ekranda baloncuk sırası" to "Ordre des bulles en plein écran", "Sayfadaki baloncuklar hangi sırayla okunsun?" to "Dans quel ordre lire les bulles de la page ?",
    "Sesli okuma" to "Lecture à voix haute", "\"Dinle\" düğmesi Rusçayı sesli okur." to "Le bouton « Écouter » lit le russe à voix haute.", "Hazır." to "Prêt.",
    "İzinler" to "Autorisations", "Baloncuğun çalışması ve güncellemeler için." to "Pour la bulle et les mises à jour.",
    "Hepsi tamam." to "Tout est accordé.", "%d izin eksik." to "%d autorisation(s) manquante(s).", "Ayrıntıları göster" to "Afficher les détails",
    "Gelişmiş" to "Avancé", "Çeviri paketleri" to "Packs de traduction",
    "İnternet varken · Google Gemini" to "En ligne · Google Gemini",
    "En iyi çeviri. Ücretsiz anahtar Google hesabıyla alınır; sadece bu telefonda, şifreli saklanır." to "Meilleure traduction. Clé gratuite avec ton compte Google ; stockée chiffrée, uniquement sur ce téléphone.",
    "Kullanım" to "Utilisation", "Her çeviride notları kendiliğinden getir" to "Obtenir les notes automatiquement à chaque traduction",
    "Bulutu kullan" to "Utiliser le cloud", "Diğer bulut servisleri" to "Autres services cloud",
    "Gemini olmazsa sırayla denenir. İsteğe bağlı." to "Essayés dans l'ordre si Gemini échoue. Facultatif.",
    "İnternet yokken · telefondaki model" to "Hors ligne · modèle local",
    "Geçmiş temizlensin mi?" to "Effacer l'historique ?",
    "%d kayıt, kelime defteri ve yapay zeka notları temizlenir. Fikrini değiştirirsen \"Geri al\" ile geri gelir. OCR eğitim verisi silinmez." to
        "%d entrées, le carnet de mots et les notes IA seront effacés. Tu changes d'avis ? « Annuler » les ramène. Les données d'entraînement OCR sont gardées.",
    "Temizle" to "Effacer", "Vazgeç" to "Annuler", "Geri al" to "Annuler l'effacement",
    "Deyim, argo, atasözü, kültürel gönderme ve ses efektlerini açıklar, daha doğal bir çeviri önerir. İnternet varken bulut (Gemini), yokken telefondaki model." to
        "Explique expressions, argot, proverbes, références culturelles et onomatopées, et propose une traduction plus naturelle. En ligne : cloud (Gemini) ; hors ligne : modèle local.",
    "Şu an kullanılabilir yapay zeka yok." to "Aucune IA disponible pour l'instant.", "Şu an sıra: %s" to "Ordre actuel : %s",
    "İnternet varsa önce bulut (Gemini)" to "Cloud d'abord si en ligne (Gemini)",
    "Dil, yazı boyutu, çeviri, yapay zeka, ses, izinler" to "Langue, taille du texte, traduction, IA, voix, autorisations",
    "İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 2.5 GB. Hızlı. İngilizce düşünür, çeviriyi ML Kit yapar." to
        "Fonctionne hors ligne, gratuit. Téléchargé une fois : 2,5 Go. Rapide. Pense en anglais ; ML Kit traduit.",
    "Google'ın modeli. İnternetsiz çalışır, ücretsiz. Bir kez indirilir: 4.9 GB. Daha yavaş ama Türkçe ve Fransızcayı doğrudan yazar. En az 8 GB RAM'li telefon önerilir." to
        "Modèle de Google. Fonctionne hors ligne, gratuit. Téléchargé une fois : 4,9 Go. Plus lent, mais écrit directement en turc et en français. Téléphone avec au moins 8 Go de RAM conseillé.",
    "Google bu modeli lisans onayıyla veriyor (bir kez):\n1. Hugging Face'te ücretsiz hesap aç.\n2. \"Lisansı aç\" › sayfadaki lisansı kabul et.\n3. \"Anahtar al\" › New token › Read › oluştur, kopyala, aşağıya yapıştır." to
        "Google demande d'accepter une licence pour ce modèle (une fois) :\n1. Crée un compte Hugging Face gratuit.\n2. « Ouvrir la licence » › accepte la licence sur la page.\n3. « Obtenir une clé » › New token › Read › crée, copie, colle ci-dessous.",
    "Anahtar kayıtlı · değiştirmek için yeni anahtar" to "Clé enregistrée · saisis-en une nouvelle pour la changer",
    "Hugging Face anahtarı (hf_…)" to "Clé Hugging Face (hf_…)", "Lisansı aç" to "Ouvrir la licence",
    "%s sil (%s boşalt)" to "Supprimer %s (libère %s)", "Modeli sil (%s boşalt)" to "Supprimer le modèle (libère %s)",
    "İndirme reddedildi (%d): anahtar yanlış ya da lisans henüz kabul edilmedi." to "Téléchargement refusé (%d) : clé incorrecte ou licence pas encore acceptée.",
    // sayfa çevirisi
    "OCR motoru" to "Moteur OCR",
    "Yazıyı hangi motor okusun? PaddleOCR (Apache 2.0) daha doğru okur; sorun çıkarsa Tesseract." to
        "Quel moteur doit lire le texte ? PaddleOCR (Apache 2.0) est plus précis ; en cas de problème, Tesseract.",
    "Eğitilmiş bir PaddleOCR okuma modeli (.onnx) yükleyebilirsin." to "Tu peux charger un modèle de lecture PaddleOCR entraîné (.onnx).",
    "Çevirmek istediğin yazının etrafını çiz" to "Entoure le texte que tu veux traduire",
    "%d alan seçildi" to "%d zones sélectionnées", "Alanları sırayla çiz, sonra baloncuğa dokun." to "Dessine les zones dans l'ordre, puis touche la bulle.",
    "Dön: sürükle = yeni alan, uzun bas = sil." to "Retour sur la page : glisser = nouvelle zone, appui long = supprimer.",
    "Elle · ben seçeyim" to "Manuel · je sélectionne", "Geri dön" to "Retour", "Onayla" to "Confirmer",
    "Otomatik · uygulama bulsun" to "Automatique · l'appli trouve", "Sayfaya dön" to "Revenir à la page", "Sil" to "Supprimer",
    "Yazı bulunamadı. Kutuyu sen çizebilirsin." to "Aucun texte trouvé. Tu peux dessiner la zone toi-même.",
    "Yazılar nasıl seçilsin?" to "Comment sélectionner les textes ?", "Yeniden çevir" to "Retraduire",
    "kutu" to "cadre", "serbest" to "main levée",
    "Çeviri yapılamadı ya da yazı bulunamadı." to "La traduction a échoué ou aucun texte n'a été trouvé.",
    "Çevrilmiş sayfa · ayrıntı için alana dokun" to "Page traduite · touche une zone pour les détails", "← Sayfaya dön" to "← Revenir à la page",
    "Kayıtlı sayfalar" to "Pages enregistrées",
    "Çevrilen sayfalar telefonda saklanır; son açılışından 10 gün sonra kendiliğinden silinir." to
        "Les pages traduites restent sur le téléphone et sont supprimées automatiquement 10 jours après leur dernière ouverture.",
    "%d sayfa kayıtlı." to "%d pages enregistrées.", "Hepsini sil" to "Tout supprimer", "Silmek için bir daha dokun" to "Touche encore pour supprimer",
)
