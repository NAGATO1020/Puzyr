# PaddleOCR okuma motoru

Tarih: 2026-11-29 · Durum: onaylandı (2026-11-29)

## Amaç ve neden

Aynı 93 test sayfasında (eğitime girmeyen) okuma puanı F1:

| Model | F1 |
|---|---|
| Uygulamadaki Tesseract | 62,6 |
| En iyi Tesseract (pages5b) | 68,2 |
| PaddleOCR eslav, eğitimsiz | 74,9 |
| PaddleOCR eslav, Faruk'un sayfalarıyla eğitilmiş | **84,4** |

Ölçüm bilgisayarda, PaddleOCR'ın kendi boru hattıyla yapıldı: `PP-OCRv5_mobile_det` (yazı bulma) +
`eslav_PP-OCRv5_mobile_rec` (okuma). Telefonda da aynı kazanç isteniyor.

## Hedefler

- Telefonda yazıyı **bulma ve okuma** PaddleOCR ile yapılır (Faruk B yolunu seçti).
- Bilgisayardaki okuma testi (`samples/`) telefonla **aynı Kotlin kodunu** çalıştırır: yayından önce puan görülür.
- Eğitimsiz model uygulamayla gelir. Faruk eğitilmiş okuma modelini **Ayarlar'dan yükler**.
- Tesseract kalır: Ayarlar'dan seçilebilen yedek motor.

## Hedef olmayanlar

- Dik ya da eğik yazı için döndürülmüş kutular ve yön sınıflandırıcı (kutular eksene paralel).
- Telefonda eğitim; ekran kartı/NNAPI hızlandırma (önce işlemciyle ölçülür).
- ML Kit'in kaldırılması (Tesseract yolu onu kullanmaya devam eder).
- Okunuş, çeviri, sözlük, sayfa hafızası ve arayüz akışlarında değişiklik.

## Başarısızlık sayılacak durumlar

- Kotlin boru hattının bilgisayardaki puanı ölçülen değerin belirgin altında kalırsa
  (93 sayfada eğitilmiş model **F1 < 82**, eğitimsiz **F1 < 73**).
- Telefonda tüm sayfa okuması **5 saniyeden**, tek alan okuması **1,5 saniyeden** uzun sürerse.
- Motor açılamayınca ya da bozuk bir model yüklenince uygulama çökerse (Tesseract'a dönmeli).
- Telifli sayfalarla eğitilen model depoya ya da APK'ya girerse.

## Kısıtlar

- Depo herkese açık: eğitilmiş model, `ocr-samples/`, `ocr-train/` git'e girmez (CLAUDE.md "Kararlar").
- Hazır PaddleOCR modelleri Apache 2.0: APK ve depo için uygun; lisans ve kaynak belirtilir.
- Sadece arm64 telefonlar. Uygulama boyutunun büyümesi sorun değil (Faruk).
- Her şey internetsiz çalışır.
- Yayın yalnız "Güncellemeyi yolla" ile.

## Yaklaşımlar

| Yol | Artısı | Eksisi |
|---|---|---|
| A: ML Kit bulsun, PaddleOCR okusun | az kod | 84,4 ölçümü geçerli değil, bilgisayarda ölçülemez |
| **B: PaddleOCR bulsun ve okusun (Faruk seçti)** | ölçülen yol; bilgisayarda doğrulanır | yazı bulma sonrası işlemleri Kotlin'de yazmak gerekir |

Çalıştırıcı (benim kararım): modeller **ONNX**'e çevrilir (`paddle2onnx`), telefonda ONNX Runtime Android,
bilgisayar testinde ONNX Runtime Java. Paddle Lite yerine bu: iki tarafta aynı model dosyası ve bakımlı bir kütüphane.

## Parçalar

1. **Model dönüştürme** (`scripts/paddle-export.py`, bilgisayarda): det ve rec Paddle modellerini ONNX'e çevirir,
   karakter listesini (`inference.yml` içindeki sözlük) düz metin dosyasına yazar. Çıktının Paddle ile aynı sonucu
   verdiği birkaç görüntüde karşılaştırılır. Çıktılar:
   - `app/src/main/assets/paddle/det.onnx`, `rec.onnx`, `chars.txt` (hazır modeller, depoya girer)
   - `ocr-train/paddle/export/rec-puzyr.onnx` (eğitilmiş; depoya girmez)
2. **Saf Kotlin boru hattı** (`ocr/paddle/`, Android'e bağlı değil; `PageText` gibi iki tarafta da derlenir):
   - det ön işleme (boyutlandırma 32'nin katı, normalizasyon), çıktı haritasından kutular (eşik → bağlı bileşenler →
     puan filtresi → kutuyu genişletme), okuma sırası;
   - rec ön işleme (yükseklik 48, en-boy oranlı genişlik), CTC çözme, güven puanı;
   - sayısal ayarlar (eşikler, genişletme oranı, en büyük kenar) PaddleOCR'ın bu modellerdeki varsayılanlarından alınır.
3. **Motor seçimi** (`ocr/Ocr.kt`): `Ocr.read` arkasında PaddleOCR ya da Tesseract. Varsayılan PaddleOCR; açılamazsa
   Tesseract.
   - Tüm sayfa: bulunan satır kutuları `PageText.group` ile baloncuklara birleştirilir, her satır okunur
     (bugünkü `TextFinder`'ın ML Kit + Tesseract adımının yerine).
   - Tek alan (kutu/serbest): alan içinde bul + oku, satırlar sırayla birleştirilir. Hiç satır bulunamazsa alanın
     tamamı tek satır olarak okunur.
4. **Temizleme:** bugünkü `TextCleaner` ve sözlük adımları uygulanır; hangilerinin PaddleOCR çıktısına yaradığı
   bilgisayar testinde ölçülür, puanı düşüren adım PaddleOCR yolunda kapatılır.
5. **Ayarlar:** "OCR motoru: PaddleOCR · Tesseract". "OCR modeli yükle" seçili motora göre `.onnx` (okuma modeli)
   ya da `.traineddata` alır; yüklenen `.onnx` açılıp karakter sayısı `chars.txt` ile karşılaştırılır, uymuyorsa
   reddedilir. "Varsayılan modele dön" çalışır.
6. **Okuma testi** (`samples/`): PaddleOCR yolunu ölçen mod; eğitilmiş modeli dosya yoluyla alır. Yayın kontrolü
   varsayılan motoru (PaddleOCR, hazır model) kendi karşılaştırma noktasına göre denetler; ilk yayında yeni
   karşılaştırma noktası kaydedilir.

## Sıra (riskli olan önce)

1. Dönüştürme ve bilgisayarda ONNX = Paddle doğrulaması.
2. Saf Kotlin boru hattı + `samples` ölçümü; puan eşikleri tutana kadar.
3. Telefonda motor, ayarlar, model yükleme.
4. Telefonda hız ölçümü (Faruk'un telefonunda; süre ayrıntı ekranında ya da günlükte görünür).

## Bitti sayılması için

- `samples` PaddleOCR ölçümü: hazır model F1 ≥ 73, eğitilmiş model F1 ≥ 82 (93 test sayfası).
- Birim testleri: kutu çıkarma, CTC çözme, genişlik hesabı, model doğrulama, motor geri dönüşü.
- `testReleaseUnitTest` ve `assembleRelease` geçer.
- Faruk telefonda: tüm sayfa, tek alan, eğitilmiş model yükleme, Tesseract'a geçiş; süreler eşiklerin altında.

## Kurucuya kalanlar

- Sınıf ve dosya adları, ONNX Runtime sürümü, iş parçacığı sayısı.
- Ayarlardaki görünüm (mevcut `SettingCard` biçimi).

## İnceleme sonrası netleştirmeler (benim kararlarım; yukarıdakiyle çelişirse bunlar geçerli)

1. **Ölçülen yolun tam tarifi.** 84,4 ve 74,9 puanları şu ayarlarla alındı (`modelin inference.yml`'i değil, boru
   hattının ayarı): yazı bulmada görüntü neredeyse kendi boyutunda (921×2048 → yaklaşık 928×2048; en küçük kenar
   64, en büyük 4000), `thresh 0.3`, `box_thresh 0.6`, `unclip 1.5`. Okuma sonrasında yalnız iki adım: Latin benzeri
   harfler Kiril'e çevrilir, hiç Kiril harfi olmayan satır atılır. `TextCleaner` ve sözlük adımı yoktu.
2. **Eşitlik önce.** Kotlin kodu önce bu iki adımla Python sonucunu yakalar; `TextCleaner`, sözlük düzeltmesi ve
   baloncuk eleme tek tek eklenir, puanı düşüren kapatılır (baloncuk eleme dahil).
3. **Puan eşiği telefonun tüm sayfa yoluna uygulanır** (bul → baloncuklara birleştir → satırları oku → temizle):
   yayın kontrolü de bunu ölçer.
4. **Kırpma.** Python ölçümü satırları en küçük dönük dikdörtgenden perspektif düzeltmeyle kesiyor (boy/en ≥ 1,5 ise
   90° döndürerek). Önce Python'da eksene paralel kırpma ölçülür; kayıp 1,5 puandan fazlaysa dönük kırpma kapsama
   geri girer ("hedef olmayanlar"daki ilk madde kalkar).
5. **Okuma modelinin genişliği.** Hazır modelin ayarı 48×320, eğitilmişinki 48×480. Genişlik dışa aktarırken ONNX
   dosyasının üst bilgisine yazılır; yazmıyorsa 480 kullanılır ve puana etkisi ölçülür.
6. **Model doğrulama.** Çıktı sınıfı sayısı = karakter listesi + 2 (boş ve boşluk; 517 + 2 = 519). Hazır ve eğitilmiş
   model aynı listeyi kullanır; doğrulama ikisini ayırt etmez, sadece uyumsuz dosyayı reddeder.
7. **Hız ölçümü en başa alınır:** dönüştürmeden hemen sonra, modellerin telefondaki süresi küçük bir deneme sürümüyle
   ölçülür; sonuç boru hattı yazılmadan bilinir.
8. **Öncelik doğruluk** (Faruk, 2026-11-29): hız hedefi tutmazsa görüntü küçültülmez, süre uzayabilir; süre yine ölçülüp bildirilir.
