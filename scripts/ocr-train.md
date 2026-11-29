# Tesseract'ı çizgi roman yazısına göre eğitme

`rus.traineddata` (tessdata_best, LSTM) modelini çizgi roman ve klavye yazı tipleriyle üretilmiş satırlarla
ince ayarlar (fine-tune), sonra ekran görüntüsü testiyle eski modelle karşılaştırır. Her şey `ocr-train/` altında
olur. Bu klasör büyük olduğu için depoya girmez (`.gitignore`).

## Bir kerelik kurulum

1. Tesseract eğitim araçları (UB Mannheim derlemesi; `lstmtraining`, `combine_tessdata` içinde):

   ```powershell
   winget install --id UB-Mannheim.TesseractOCR -e
   ```

   `C:\Program Files\Tesseract-OCR\` altına kurulur. Başka bir yerdeyse betiğe `-Tess <klasör>` ver.
   WSL, make ve Python gerekmez: betik tesstrain'in adımlarını (box → lstmf → lstmtraining) doğrudan çalıştırır.

2. Yazı tipleri `ocr-train/fonts/` altına. Hepsi OFL lisanslı ve Kiril harfli, kaynakları
   `https://raw.githubusercontent.com/google/fonts/main/ofl/<ad>/` (lisans metni `OFL-<ad>.txt` olarak yanlarında):
   - Çizgi roman / el yazısı: Comic Relief (Regular, Bold), Shantell Sans, Balsamiq Sans (Regular, Bold), Pangolin,
     Neucha, Underdog, Caveat, Amatic SC Bold, Bad Script, Russo One
   - Dar çizgi roman harfine yakın: Oswald, Yanone Kaffeesatz, Sofia Sans Condensed
   - Klavye (az ağırlıkla; model eskisini unutmasın): PT Sans (Regular, Bold), Rubik

   Adında `[` olan dosyalarda URL'de `%5B`, `%5D`, `%2C` kullan. Klasöre konan her `.ttf`/`.otf` kullanılır;
   Kiril harfi eksik olan atlanır.

## Çalıştırma

```powershell
scripts\ocr-train.ps1
```

Adımlar ve süreler (8 çekirdekte yaklaşık):
1. `gradlew :samples:trainData`: `ocr-train/data/gen/` altına 4000 satır `.png` + `.gt.txt` + `.box` üretir
   (`samples/src/main/kotlin/app/puzyr/train/TrainData.kt`). Metin, uygulamanın sözlüğündeki kelime
   biçimlerinden rastgele seçilir; satırların %80'i BÜYÜK harftir. Satırlar sıkıştırılır, eğilir, kalınlaştırılır,
   bulanıklaştırılır, gürültü ve JPEG bozulması eklenir, sonra telefondaki gibi 2x büyütülür.
2. `tesseract … --psm 13 lstm.train`: her satırdan `.lstmf` dosyası çıkar (~5 dk).
3. `lstmtraining --continue_from rus.lstm`: ince ayar. Öğrenme hızı 0.0001 (tesstrain varsayılanı), adım sayısı `-Iterations`.
4. `lstmtraining --stop_training`: `ocr-train/out/model/rus.traineddata` (float, tessdata_best gibi).
5. Ölçüm: eski ve yeni model, sadece ölçüm sayfalarında (aşağıda "Ölçüm"). `-Ptessdata` verildiğinde `baseline.tsv` değişmez.

Seçenekler: `-Lines 8000`, `-Iterations 6000`, `-LearningRate 0.0002`, `-Seed 7`, `-SkipGen` (aynı veriyle
yeniden eğit), `-SkipTrain -SkipGen` (sadece ölç), `-SkipMeasure`.

### Gerçek ekran görüntüleri (`-Pages`)

```powershell
scripts\ocr-train.ps1 -SkipGen -Pages -PagesWeight 2 -Iterations 10000 -Name pages4
```

- `ocr-samples/split.tsv` sayfaları böler: `train` eğitimde, `test` sadece ölçümde. Kural `Split.kt`: CRC32(ad) % 10 < 7 → train.
  Listedeki satırlar değişmez. `transcripts.txt`'ye yeni sayfa (`### ad` + `real/<ad>.jpeg`) eklenince sayfa kurala göre
  kendiliğinden yerleşir; betiği yeniden çalıştırmak yeterli.
- `RealLinesTest`, eğitim sayfalarından satır kırpıntısı + doğru metin üretir (`ocr-train/data/pages/`, nasıl eşleştiği
  `lines.tsv`'de). Bu kırpıntılar telifli sayfa parçasıdır, sadece bilgisayarda kalır.
- `-SkipGen` yazı tipi verisini yeniden üretmez, gerçek satırlar her seferinde yeniden çıkarılır.
- En iyi sonuç (2026-11-29): 10000 yazı tipi satırı + 4+ harfli gerçek satırlar ×2, 10000 adım → F1 69.7 → 72.8
  (bkz. `docs/tasarim.md`).

### Telefondan gerçek örnekler (isteğe bağlı)

Telefonda elle düzeltilen okumalar `files/training/` altında `.png` + `.gt.txt` olarak duruyor. Bilgisayara
kopyalayıp şöyle ekle:

```powershell
scripts\ocr-train.ps1 -Real C:\yol\training
```

Bu örnekler eğitim listesine 3 kat ağırlıkla girer. Doğrulama listesi yine sadece üretilen veriden oluşur.

### Ölçüm

Her çalıştırmanın sonunda eski ve yeni model sadece `test` sayfalarında ölçülür
(`gradlew :samples:test --tests app.puzyr.SamplesTest -Psamples=1 -Psplit=test -Ptessdata=ocr-train/out/<Name> -Ptrainbuild`).
Raporlar `ocr-train/out/<Name>/report.tsv` (yeni) ve `report-old.tsv` (eski) dosyalarında. `-Ptrainbuild`
`samples/build-train/` klasörünü kullanır, böylece aynı anda çalışan başka bir ekran görüntüsü testiyle çakışmaz.

## Uygulamaya koyma kuralı

Yeni model ölçüm sayfalarında ortalama F1'i artırmıyorsa uygulamaya **konmaz**. Artırıyorsa ve telifli sayfalarla
eğitildiyse (`-Pages`), model APK ile herkese dağıtılacağı için önce Faruk karar verir. Onay gelirse:

```powershell
Copy-Item ocr-train\out\<Name>\rus.traineddata app\src\main\assets\tessdata\rus.traineddata
```

Sonra `gradlew :samples:test -Psamples=baseline` ile yeni karşılaştırma noktası alınır, sürüm notuna yazılır.

## Alternatif: WSL + tesstrain

Resmi `tesstrain` Makefile'ını kullanmak istersen (Windows özelliği açar, yeniden başlatma ister; onaysız yapılmaz):
1. Yönetici PowerShell'de `wsl --install -d Ubuntu`, yeniden başlat, Ubuntu kullanıcısı oluştur.
2. Ubuntu'da: `sudo apt install tesseract-ocr libtesseract-dev make python3-pil git`, `git clone https://github.com/tesseract-ocr/tesstrain`.
3. `ocr-train/data/gen` klasörünü `tesstrain/data/rus_comic-ground-truth` olarak kopyala;
   `rus.traineddata` dosyasını `tesstrain/usr/share/tessdata/` altına koy.
4. `make training MODEL_NAME=rus_comic START_MODEL=rus TESSDATA=$PWD/usr/share/tessdata MAX_ITERATIONS=3000`
5. Çıkan `data/rus_comic.traineddata` → `ocr-train/out/model/rus.traineddata`, sonra `scripts\ocr-train.ps1 -SkipGen -SkipTrain`.
