# Puzyr — Tasarım (onaylandı 2026-11-28)

Rusça çizgi roman okurken ekranda duran şeffaf bir baloncuk. Baloncuğa basınca seçilen
yazının Rusçası, Türkçe harflerle okunuşu, çevirisi (TR/EN/FR), notu ve kelime kelime
anlamı gösterilir. **Önce çevrimdışı**, bulut yapay zekâsı sadece yedek.

## Cihaz ve kullanıcı
- Faruk'un telefonu: Poco X6 Pro, 12 GB RAM, HyperOS (Android 14+). Birkaç arkadaşı da kullanacak.
- minSdk 26, targetSdk 35. Kotlin + Jetpack Compose. Sunucu yok.

## Akış
1. **Baloncuk:** yarı şeffaf, sürüklenir, kenara yapışır (overlay, ön plan servisi).
2. **Yakalama:** MediaProjection (oturumda bir kez izin). İki mod: bütün ekran / parmakla bölge.
3. **Yazı bulucu:** yazı alanlarını bulur, balon balon gruplar, yukarıdan aşağı ①②③ numaralar.
   Rusça olmayanları (Korece SFX, reklam, sayfa no) eler. Sadece kırpılmış balon işlenir.
4. **Önbellek (program, yapay zekâ değil):** görüntü parmak izi (dHash) → metin hash → kelime.
5. **OCR:** Tesseract `rus` (çizgi roman fontlarıyla ince ayarlanmış). Emin değilse
   telefondaki Gemma 3n görsel okuma, o da olmazsa Gemini.
6. **Metin düzeltme:** satır sonu tirelerini birleştir, Ё geri koy (sözlükle), büyük harfi
   cümle düzenine çevir. Kullanıcı "metni düzelt" ile elle değiştirebilir.
7. **Çevrimdışı katman:** okunuş (kural tabanlı, vurgulu hece büyük harf), sözlük (lemma,
   dilbilgisi, Türkçe ek benzetmesiyle sade açıklama), çeviri (ML Kit Translation ru→tr/en/fr).
8. **Notlar:** telefondaki LLM (Gemma 3n; Gemini Nano varsa o). "Daha iyi açıkla" → bulut.
9. **Bulut yedek zinciri:** Gemini → Groq → OpenRouter (ücretsiz) → Claude/OpenAI (kapalı başlar).
   Tek kısa JSON çağrısı, sadece eksik alanlar istenir.

## Sonuç paneli (alttan açılan)
Rusça (düzeltilebilir) · okunuş · çeviri (TR/EN/FR tek dokunuş) · not (deyim, atasözü,
argo, kültürel, ses efekti) · kelime kartları · sesli okuma (telefonun Rusça TTS'i).

## Diğer
- Geçmiş: telefonda (Room) + JSON dışa aktarma.
- Arayüz dili: TR / FR / EN. Karanlık tema, yazı boyutu.
- API anahtarları: ayarlarda, EncryptedSharedPreferences ile telefonda şifreli.
- HyperOS: "arka planda açılır pencere" ve "otomatik başlatma" için yönlendirme ekranı.

## Havadan güncelleme
- Herkese açık GitHub deposu, GitHub Releases. Etiket `vX.Y.Z`, ek dosya `puzyr.apk`.
- Uygulama açılışta `releases/latest`'e bakar; yeni sürüm varsa tepede **"Güncelleme var"**.
- Basınca APK indirilir, PackageInstaller açılır (ilk sefer "bilinmeyen uygulama" izni).
- Hep aynı imza anahtarı. Anahtar depoda ve Axon'da **değil**: `C:\Users\Faruk\source\Puzyr-keys\`.

## Sürüm planı
- **0.1** iskelet: izin ekranı, baloncuk, ekran yakalama + bölge seçimi, güncelleme sistemi.
- **0.2** OCR (Tesseract rus) + metin düzeltme + önbellek.
- **0.3** okunuş + sözlük + sade dilbilgisi.
- **0.4** çevrimdışı çeviri (ML Kit) + sonuç paneli tam.
- **0.5** yazı bulucu + numaralı balonlar.
- **0.6** telefonda LLM (Gemma 3n) notlar + bulut yedek zinciri.
- **0.7** geçmiş, JSON, 3 dilli arayüz, tema, yazı boyutu.
- **1.0** OCR'ın çizgi roman fontlarıyla ince ayarı (`docs/ocr-harf-rehberi.md`).

## 0.2 durumu (2026-11-28)
- Axon teması (Vide/Graphite/Trait/Encre/Cendre + tek vurgu Halo, Geist yazı tipi), kenar boşlukları (edge-to-edge + sistem çubuğu payı).
- Baloncuk: grafit daire + altın halka. Basılı tut/sürükle → altta X; X'e bırak → kapanır.
- OCR: Tesseract4Android + tessdata_best `rus`, sadece Kiril harf beyaz listesi, gri ton/büyütme/koyu zeminde ters çevirme.
- Temizlik: satır sonu tiresi, satır birleştirme, Latin benzeri harf düzeltme, BÜYÜK HARF → cümle düzeni.
- Okunuş: kural tabanlı; vurgu sadece ё, tek heceli kelimeler ve ~80 sık kelimede (tam vurgu sözlüğü 0.3).
- Çeviri: ML Kit ru→tr/en/fr, kelime kelime anlam da ML Kit ile.
- Önbellek + geçmiş: `filesDir/history.json` (dHash görüntü + metin/dil anahtarı), program arar.
- APK sadece arm64-v8a (45 MB).

## Gemma dışında çevrimdışı yapay zeka seçenekleri
- **ML Kit Translation** (kullanılıyor): hızlı, küçük, ru→tr dahil. Deyimlerde zayıf.
- **Bergamot / Opus-MT (Marian)**: ru→en ve ru→fr için iyi kaliteli, telefonda çalışır. ru→tr için güvenilir model yok.
- **Küçük LLM'ler** (MediaPipe LLM Inference / LiteRT-LM veya llama.cpp): Gemma 3n E2B/E4B, Qwen2.5 1.5B/3B, Llama 3.2 1B/3B, Phi-3.5 mini. Not, deyim ve dilbilgisi açıklaması için; 12 GB RAM yeter.
- **Morfoloji** (yapay zeka değil): OpenCorpora sözlüğü (pymorphy tarzı) → sözlük biçimi, hâl, zaman. 0.3'te.
- Plan: çeviri ML Kit (+ en/fr için Bergamot), açıklama Qwen2.5 3B veya Gemma 3n, sözlük biçimi OpenCorpora.

## 0.3 (sözlük + dilbilgisi + parça biriktirme)
- Sözlük: OpenRussian.org verisi (CC BY-SA 4.0, github.com/Badestrand/russian-dictionary), `scripts/build-dict.ps1` ile
  `assets/dict/forms.tsv` (sıralı, biçim → lemma/etiket/vurgu/ё) ve `lemmas.tsv`'ye çevrilir. Telefonda ikili arama, bellek dostu.
- Her kelime: sözlük biçimi (найду → найти), sade dilbilgisi Türkçe eklerle (-i hâli, -de hâli, -acak…), vurgu, ё geri getirme (sadece kesinse).
- Okunuş sözlük vurgusunu kullanır: akanye (о → a) ve vurgudan önceki е → i.
- Parça biriktirme: sayfalara bölünmüş cümle için "Biriktir" → ①②③ önizlemeli liste, sırala/sil → "Birlikte çevir".

## 0.6 (yapay zeka notları)
- Telefonda: Qwen3-4B-Instruct-2507 (litert-community, mixed int4 .litertlm, 2.5 GB, Apache 2.0), LiteRT-LM 0.17.1
  (0.18+ Qwen şablonunda boş kullanıcı mesajı sorunu var). GPU (OpenCL) → olmazsa CPU. DownloadManager ile indirilir.
- Bulut yedeği: Gemini (gemini-flash-latest) → Groq → OpenRouter; anahtarlar Android Keystore ile şifreli, model adları değiştirilebilir.
- Çıktı biçimi sabit: "TRANSLATION:" + en fazla 3 "NOTE:" satırı; sonuç history.json'da saklanır (aynı cümle tekrar sorulmaz).
- Kotlin 2.4.21'e geçildi (LiteRT-LM Kotlin 2.4 meta verisiyle derlenmiş).

## 0.7 — Geçmiş, kelime defteri, arayüz dili

- **Geçmiş ekranı** (ana ekran › Geçmiş ve kelimeler): bütün okunan cümleler, aramalı; dokununca okunuş, diğer çeviriler ve yapay zeka notları açılır.
- **Kelime defteri**: geçmişteki kelimeler sözlük biçimine (lemma) göre toplanır, kaç kez görüldüğü yazar, en sık görülen en üstte.
- **Dışa aktar**: geçmiş JSON olarak paylaşılır; OCR eğitim verisi zip olarak paylaşılır.
- **OCR eğitim verisi**: Rusça metin elle düzeltilip yeniden çevrilince kırpılmış görüntü + OCR çıktısı + doğru metin `files/training/` altına kaydedilir (Tesseract `.png` + `.gt.txt` biçimi). 1.0'da çizgi roman yazı tipine özel model eğitmek için.
- **Arayüz dili**: Türkçe / Français / English. Anahtarlar Türkçe metnin kendisi (`S("…")`), çevirisi yoksa Türkçe görünür.
### 0.7 — yapay zeka düzeltmeleri (telefon denemesinden sonra)
- Telefondaki model (Qwen3-4B) Türkçe yazınca saçmalıyordu (Rusça açıklama, kelime kelime çeviri). Artık ona hep **İngilizce** yazdırılıyor, ML Kit İngilizce → Türkçe/Fransızca çeviriyor. Bulut modelleri (Gemini…) doğrudan hedef dilde yazar.
- Katı kalıp: sistem mesajı "anlamı çevir, kelime kelime değil", örnekli istem, `TRANSLATION:` / `NOTE:` biçimi. Kalıba uymayan ya da Rusça yazılmış cevap reddedilir, sıradaki kaynak denenir. Eski bozuk notlar önbellekten okunmaz.
- Tek kelimelik baloncukta yapay zeka hiç çağrılmaz; sözlükte olmayan kelime "muhtemelen isim" diye işaretlenir.
- Tüm ekran: sıra belli olunca bütün baloncuklar **tek konuşma olarak** yapay zekaya gider, bağlama göre uyarlanmış çeviri listede üstte, makine çevirisi küçük altta.
## 0.8 — Gemma 3n (ikinci telefon modeli)
- Ayarlar › Telefondaki model: Qwen3-4B (2.5 GB, hızlı, İngilizce yazar + ML Kit) ya da Gemma 3n E4B (4.9 GB, `google/gemma-3n-E4B-it-litert-lm`, doğrudan hedef dilde yazar).
- Gemma Hugging Face'te izinli: kullanıcı lisansı kabul eder, okuma anahtarı (hf_…) girer; anahtar Keystore ile şifreli, sadece telefonda. İndirme `Authorization: Bearer` başlığıyla; HF CDN bu başlıkla da 206 döndürüyor (denendi). 401/403 gelirse ekranda sebep yazar.
- Gemma'nın ayrı "system" rolü yok: kurallar sorunun başına eklenir. Bütün modellere aynı 8 kural + örnek cevap öğretilir (tek cümle ve baloncuk listesi için ayrı örnek).
### 0.8 — Ayarlar ekranı
- Ana ekran sade: güncelleme kartı, (eksikse) baloncuk izinleri, Baloncuğu başlat/kapat, "Geçmiş ve kelimeler" ve "Ayarlar" satırları.
- Ayarlar (`settings/SettingsActivity`): arayüz dili, yazı boyutu, çeviri dili + dil paketleri, yapay zeka (durum + Yapay zeka ayarları), baloncuk sırası, Rusça seslendirme, bütün izinler + HyperOS, sürüm.
- Ortak parçalar `ui/Widgets.kt`: SectionTitle, OptionChip, PermissionRow, MenuRow.
### 0.8.2 — İnternet varken önce bulut
- `Notes.sources`: internet varsa (doğrulanmış bağlantı, `ACCESS_NETWORK_STATE`) ve "İnternet varsa önce bulut" açıksa (varsayılan açık) sıra: Gemini › Groq › OpenRouter › telefondaki model. İnternet yoksa telefondaki model başta.
- Yapay zeka ayarlarında "Şu an sıra: …" satırı, o anki sırayı gösterir.
### 0.8.3 — Ekran görüntüsü testi, geçmişi temizleme, sade ayarlar
- `samples/` modülü (saf JVM): `ocr-samples/real` içindeki 56 ekran görüntüsü telefondakiyle aynı Tesseract (tess4j 5.13, tessdata_best rus, aynı karakter listesi, aynı görüntü hazırlığı) + `TextCleaner` ile okunur, `transcripts.txt` ile kelime torbası karşılaştırması (bulma / isabet / F1). `report.tsv`, ham okumalar `out/`. `baseline.tsv`'ye göre ortalama F1 2 puan ya da tek görüntü 15 puan düşerse test başarısız. `release.ps1` her yayından önce çalıştırır.
- Sınır: telefonda "Tüm ekran" önce ML Kit ile baloncuk kutularını bulur; bilgisayarda ML Kit yok, sayfa bütün olarak okunur (telefondaki yedek yol, PSM 3).
- İlk ölçüm (PSM 3): bulma 44.1, isabet 73.9, F1 52.1. 3 sayfada Tesseract hiç metin döndürmüyor (siyah kenarlı sayfalar). Deneme: PSM 12 → F1 57.0 (bulma 60.1, isabet 55.6), PSM 11 → 55.5, PSM 6 → 31.3.
- `Ocr.isDark` artık sadece orta bölgeye bakıyor (üst/alt siyah bantlar sayfayı koyu göstermesin).
- Geçmişi temizle: önce `history.backup.json`'a kopyalanır, "Geri al" ile döner. OCR eğitim verisi silinmez.
- Ana ekranda sağ üstte dişli; Ayarlar kart kart, her biri bir soruyla; seyrek kullanılanlar "Gelişmiş"te. Yapay zeka ayarlarında üstte telefondaki model + Gemini anahtarı, diğerleri "Gelişmiş"te.
### 0.9 — Okuma iyileştirmesi (ekran görüntüsü testiyle seçildi)
- Deneme modu: `gradlew :samples:test -Psamples=explore` farklı ayarları aynı 56 görüntüde yan yana ölçer (`ocr-samples/explore.tsv`).
- Saf yardımcılar `ocr/PageText.kt` (telefon ve test aynı kodu kullanır): kenar kırpma, Otsu, `isDark`, sözlükle satır eleme, sözlükle tek harf düzeltme.
- Sonuçlar (ortalama F1): eski PSM 3 → 51.2 (4 boş sayfa) · PSM 11 + kırp + 2x → 56.7 · + siyah-beyaz → 53.3 (kötü) · + satır eleme → 63.5 · + düzeltme → 64.1 · **kırpmasız PSM 11 + en az 2x + satır eleme → 66.6** · kırp + 3x → 64.8. Kenar kırpma ve siyah-beyaz her seferinde kötüleştirdi.
- Uygulamada tüm ekran (`Ocr.read(fullScreen = true)`): PSM 11 (dağınık yazı), en az 2x büyütme, sonra `Ocr.cleanFull` = sözlükte karşılığı olmayan satırları at → temizle → tek harf düzelt. Baloncuk ve elle seçilen kutu: `Ocr.cleanBlock` = temizle → tek harf düzelt (sadece tek bir sözlük adayı varsa).
- `SamplesTest.APP` = `Ocr.FULL_*` ayarları; ikisi birlikte değişir.
- Kötüleşen 2 sayfa (19.39.36 (5): 92.8 → 71.4, 19.39.29 (2): 75 → 54.4): yan yana baloncuklarda PSM 11 iki baloncuğun satırlarını tek satıra yapıştırıyor ("Что вы ссмовашу работу"). Ortalama 52.1 → 67.1 olduğu için kabul edildi, yeni karşılaştırma noktası bu.
- 3. tur, iki aşama (telefondaki TextFinder gibi: önce kelime yerleri → `PageText.group` ile baloncuklar → her biri PSM 6 + `cleanBlock` + `isRussian`): PSM 11 kelime 64.1 · PSM 11 satır 61.8 · PSM 3 kelime 63.0 (isabet 82.1 ama 3 boş sayfa) · PSM 12 kelime 64.8. Hiçbiri tek parça PSM 11'i (67.1) geçmedi; telefonda yer bulmayı ML Kit yaptığı için bu yol yalnızca testte (`Cfg.balloons`).
- Gruplama/sıralama/Rusça testi `PageText`'e taşındı (`group`, `order`, `isRussian`); `TextFinder.merge` bunu kullanıyor.
- Sonraki: yapay zeka OCR hatasını düzeltsin (sözlük korumalı), sonra Gemma 3n'e baloncuk resmi de gösterilsin (LiteRT-LM resim desteği ve hız önce kontrol), 1.0'da çizgi roman yazı tipleriyle Tesseract eğitimi.

### 0.9.1 — Yapay zeka OCR harf hatalarını düzeltir
- Kural 9: metin çizgi romandan OCR ile okundu, harf hataları olabilir (Ш/Щ, И/Й, Н/П, Ь/Ъ/Б, З/Э, yapışık kelimeler); sadece bunları düzelt, yeniden yazma. Tek cümle cevabı `RUSSIAN:` satırıyla başlar; tüm ekranda her baloncuk `N: <düzeltilmiş Rusça> => <çeviri>` (model "=>" yazmazsa düzeltme yok sayılır, çeviri yine alınır).
- Koruma `PageText.acceptFix` (uydurmaya karşı): kelime sayısı en çok 2 değişir; okunan ve sözlükte olan kelimelerin %80'i kalmalı; yeni her kelime sözlükte olmalı ve okunan bir kelimeye (ya da yan yana iki parçaya) en çok uzunluğun 1/3'ü kadar harf farkıyla yakın olmalı. Geçmezse düzeltme gösterilmez.
- Ekranda: tek cümlede "Yapay zeka okumayı düzeltti" + "Düzeltilmiş metni kullan" (yeniden okur, OCR eğitim örneği olarak KAYDEDİLMEZ: insan doğrulamadı). Baloncuk listesinde düzeltilmiş Rusça + "Okunan: … · yapay zeka düzeltti"; dokununca ayrıntı düzeltilmiş metinle açılır.
- Ölçülmedi: bulut anahtarı sadece telefonda; telefonda denenecek.

### 0.9.2 — Gemini yavaş / hep Gemma'ya geçiyordu
- Neden: `gemini-flash-latest` artık Gemini 3.x Flash'a gidiyor; bu modeller varsayılan olarak düşünür, eskiden gönderilen `thinkingBudget: 0`'ı tanımıyor ve düşünme kelimeleri `maxOutputTokens`'tan düşüyor (Google belgesi). Tek cümlede 320 kelimelik hak düşünmeye gidince cevap boş/yarım geliyor, kalıba uymadığı için Gemma'ya geçiliyordu.
- Çözüm: `thinkingConfig.thinkingLevel = "low"` (bütün Flash modellerinde var; "minimal" 3.8-flash'ta yok), cevap hakkına +2048 düşünme payı, düşünce parçaları cevaba karışmaz, boş cevapta neden (`finishReason`) yazılır. Model seviyeyi tanımazsa (HTTP 400, eski 2.5) ayarsız bir kez daha denenir.
- Bir kaynak olmayınca sonraki denenirken nedeni ekranda: "Gemma 3n · Google Gemini olmadı: …".
- Telefonda ölçülmedi (anahtar telefonda).

### 0.9.3 — Gemini resmi de görür
- İnternet varken Gemini'ye metinle birlikte resim gider: tüm ekranda sayfanın kendisi (tek resim: istek sayısı artmaz), tek baloncukta o baloncuğun kırpıntısı. Uzun kenar en çok 1280 px, JPEG %80. İstemin başına "resim ekli; OCR'nin okuduğunu resimle karşılaştır, yanlış harfleri düzelt" eklenir.
- Google belgesi (aistudio.google.com/docs/media-resolution): Gemini 3/4'te bir resim varsayılan ~1120 token. Ücretsiz kotanın kesin sayıları belgede yok (AI Studio'daki hesap sayfasında); sayfa başına tek istek olduğu için istek kotası değişmez, sadece token kullanımı artar.
- Resim sadece Gemini'ye gider (Groq/OpenRouter/telefondaki model yalnız metin). Model resmi kabul etmezse (HTTP 400) resimsiz tekrar denenir. Düzeltme yine `PageText.acceptFix` sözlük korumasından geçer.
- Ayar: Yapay zeka › Gelişmiş › "Gemini'ye baloncuğun resmini de gönder" (varsayılan açık).
- Telefonda ölçülmedi (anahtar telefonda).

### Tesseract'ı çizgi roman yazısına göre eğitme (deneme, uygulamada değil)
- Program: `scripts/ocr-train.ps1`, talimat: `scripts/ocr-train.md`. tessdata_best `rus` modelinden LSTM ince ayarı (UB Mannheim Tesseract'ın `lstmtraining` aracıyla; tesstrain'in adımları, WSL/Python gerekmez). Çıktı `ocr-train/` altında (gitignore).
- Veri 1, yazı tipleri: `samples/.../train/TrainData.kt`. 18 OFL Kiril yazı tipiyle (Google Fonts: Comic Relief, Balsamiq Sans, Shantell Sans, Pangolin, Neucha, Oswald, Yanone Kaffeesatz, Sofia Sans Condensed…; klavye ve el yazısı tipleri az ağırlıklı) sözlükteki kelime biçimlerinden rastgele satırlar çizilir: %80 BÜYÜK harf, sıkıştırma/eğim/kalınlık/bulanıklık/gürültü/JPEG, sonra telefondaki gibi 2x büyütme.
- Veri 2, gerçek sayfalar (Faruk'un kararı, 2026-11-29): `ocr-samples/split.tsv` sayfaları sabit kuralla böler (CRC32(ad) % 10 < 7 → eğitim; şimdi 68 eğitim / 34 ölçüm). `RealLinesTest` sadece eğitim sayfalarında satır kutularını bulur, okunan satırı transcriptte düzenleme mesafesiyle arar (en çok %25 fark, kelime sınırına en çok 2 harf genişletme, satır sonu tiresi korunur, en az 4 harf). Kırpıntılar sadece bilgisayarda kalır.
- Ölçüm: `gradlew :samples:test -Psamples=1 -Psplit=test -Ptessdata=<klasör>`, eski ve yeni model aynı 34 ölçüm sayfasında. `-Ptrainbuild` ayrı derleme klasörü (başka oturumun testiyle çakışmasın). Baseline karşılaştırması artık sadece ortak sayfalarda.
- Sonuçlar (ölçüm sayfaları, bulma / isabet / F1): mevcut model 69.6 / 70.2 / **69.7** · yazı tipi 4000 satır, 3000 adım: (eski ölçüm, tüm sayfalar) 67.1 → 66.6 · yazı tipi 10000 satır, 10000 adım: 69.4 / 72.8 / **70.8** · + gerçek satırlar (2+ harf, x3): 73.2 / 65.8 / 68.8 (çizimdeki lekeleri kısa kelime diye okumaya başladı) · **+ gerçek satırlar (4+ harf, x2): 72.2 / 74.3 / 72.8** (23 sayfa iyi, 7 kötü, en kötü −4.7).
- 5. tur (2026-11-29): 203 yeni sayfa eklendi → 305 sayfa, 212 eğitim / 93 ölçüm, 5002 gerçek satır ×2 + 10000 yazı tipi satırı. 93 ölçüm sayfasında F1: mevcut model 62.6 · pages4 66.4 · pages5 (10000 adım, az eğitilmiş) 65.5 · **pages5b (16000 adım): 67.4 / 69.9 / 68.2**. Eski 34 sayfada pages4 72.8 → pages5b **73.8** (72.7 / 75.6), yeni 59 sayfada 62.7 → 65.0.
- En iyi model `ocr-train/out/pages5b/rus.traineddata`. Karar (Faruk, 2026-11-29, CLAUDE.md): depo herkese açıkken bu model APK'ya ve depoya KONMAZ; Faruk Ayarlar'daki "OCR modeli yükle" ile telefona kendisi kopyalar.

## PaddleOCR (2026-11-29)

- Modeller: `PP-OCRv5_mobile_det` + `eslav_PP-OCRv5_mobile_rec` (PaddleOCR, Apache 2.0), `scripts/paddle-export.py` ile ONNX (Paddle ile çıktı farkı < 1e-5). Eğitilmiş okuma modeli yalnız yerelde (`ocr-train/paddle/export/rec-puzyr.onnx`).
- Telefondaki hız (işlemci, 4 iş parçacığı): yazı bulma 928×2048 → 572 ms; 20 satır okuma 585 ms.
- Kotlin boru hattı, 93 ölçüm sayfası, F1 (hazır / eğitilmiş): ham 74.4 / 84.0 (Python: 74.9 / 84.4) · + temizle 75.4 / 84.0 · + düzelt 75.6 / 83.2 · baloncuk + temizle 78.5 / 87.8 · baloncuk + temizle + düzelt 78.8 / 87.0 · **baloncuk + temizle + sözlük elemesi 78.9 / 88.4** (telefondaki yol).
- Yayın kontrolü: `PaddleSamplesTest`, hazır modelle ölçüm sayfaları, `ocr-samples/baseline-paddle.tsv`.
