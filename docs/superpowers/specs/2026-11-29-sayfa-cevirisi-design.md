# Sayfa çevirisi: tam ekran seçim, çevirinin sayfaya yazılması, sayfa hafızası

Tarih: 2026-11-29 · Durum: taslak (Faruk'un onayını bekliyor)

## Amaç ve neden

Faruk çizgi romanı Puzyr'le sayfa sayfa okuyor. Bugün iki engel var:

1. **Tüm ekran** taramasında alttaki panel ekranın yarısını kaplıyor. Elle numaralarken alttaki baloncuklara
   dokunamıyor, otomatik bulunan kutuları da tam göremiyor.
2. Çeviriler ayrı bir listede duruyor. Faruk çeviriyi **doğrudan çizgi romanın üstünde**, baloncuğun yerinde görmek
   istiyor: sayfayı çevrilmiş bir çizgi roman gibi okumak için.

Ayrıca aynı sayfaya geri döndüğünde onu yeniden çevirmek zorunda kalmamalı.

## Hedefler

- Seçim sırasında (otomatik de, elle de) sayfanın tamamı görünür. Panel küçük bir baloncuğa saklanır. Baloncuğa
  dokununca panel açılır, Faruk **Onayla** der.
- İki seçim yolu:
  - **Otomatik:** uygulama yazıları bulur (bugünkü `TextFinder`). Faruk yanlış kutuyu silebilir, kaçırılana kutu
    ekleyebilir, sırayı değiştirebilir.
  - **Elle:** Faruk kendisi seçer, iki araçla: **kutu** (dikdörtgen) ve **serbest** (parmakla kapalı bir şekil
    çizer). İki araç aynı sayfada karışık kullanılabilir.
  - Her iki yolda numara (okuma sırası) çizim/dokunma sırasıdır: ①②③.
- Onaydan sonra her seçili alanın içi beyaza boyanır ve çevirisi üstüne yazılır. Kutu dikdörtgense dikdörtgen,
  serbest çizimse çizilen şeklin içi boyanır.
- Çevrilmiş bir alana dokununca bugünkü ayrıntı penceresi açılır: Rusça, çeviri, okunuş, kelimeler,
  yapay zeka notları.
- Çevrilen sayfa hafızada kalır:
  - aynı sayfa yeniden yakalanınca çevirisi hazır açılır;
  - **Yeniden çevir** düğmesi her zaman vardır;
  - Faruk sayfaları istediği zaman silebilir;
  - 10 günden eski sayfalar kendiliğinden silinir.

## Hedef olmayanlar

- Çeviriyi çizgi roman uygulamasının **canlı** ekranının üstüne koymak (şeffaf katman). Faruk bunu seçmedi (seçenek
  B). Her şey Puzyr'in içinde, donmuş ekran görüntüsünün üstünde olur.
- Çevrilmiş sayfayı resim olarak paylaşmak/dışa aktarmak.
- Baloncuk şeklini otomatik bulmak (otomatik modda alanlar dikdörtgen kalır).
- Bugünkü tek alan akışını değiştirmek: "yazının etrafına kutu çiz → Çevir" aynen kalır.

## Başarısızlık sayılacak durumlar (çalışsa bile)

- Seçim sırasında sayfanın bir kısmı hâlâ bir panelin altında kalıyorsa.
- Beyaz boya baloncuğun dışındaki çizimin büyük kısmını kapatıyorsa.
- Sayfaya yazılan çeviri okunamayacak kadar küçükse ya da kutudan taşıp başka baloncuğun üstüne biniyorsa.
- Hafızadan açılan sayfa yanlış sayfanın çevirisini gösteriyorsa (parmak izi yanlış eşleşmesi).
- Aynı sayfaya dönünce yapay zekaya yeniden istek gidiyorsa (kota boşa harcanır).

## Kısıtlar

- Telif: ekran görüntüleri ve çeviriler sadece telefonda kalır; hiçbir yere yüklenmez (yapay zekaya giden sayfa resmi
  hariç, bugünkü "Resim gönder" ayarına bağlı).
- Yapay zeka: bulut Gemini (Claude API yok); sırası bugünkü `Notes.sources()`. Yeni dil kontrolü (`LangCheck`) her
  çeviride geçerli.
- Telefon belleği: sayfa resmi küçültülmüş JPEG olarak saklanır.
- Arayüz metinleri `S()` ile; TR/EN/FR karşılıkları `ui/I18n.kt`'ye eklenir.
- `CaptureActivity.kt` zaten 944 satır. Yeni parçalar ayrı dosyalara gider.

## Yaklaşımlar

| Konu | Seçilen | Diğeri ve neden seçilmedi |
|---|---|---|
| Çeviri nerede görünür | **A: Puzyr içinde, donmuş görüntü üstünde** (Faruk seçti) | B: canlı uygulamanın üstünde şeffaf katman. Kaydırınca yazılar kayar, kırılgan ve çok daha zor. |
| Panelin saklanması | **Puzyr içinde sürüklenebilir küçük baloncuk** (benim seçimim) | Puzyr'i kapatıp gerçek kenar baloncuğu + ayrı çizim katmanı: sayfa zaten donmuş olduğu için kazanç yok, izin ve hata riski var. |
| Çevirinin çizimi | **Ekranda canlı çizim** (Compose Canvas/Text), resme işlenmez (benim seçimim) | Çeviriyi resme basmak: her dil değişikliğinde ve yapay zeka cevabında resmi yeniden üretmek gerekir, yazı bulanıklaşır. |
| Hafıza | **Sayfa başına ayrı kayıt** (klasör: küçük JPEG + JSON) (benim seçimim) | `history.json`'a eklemek: resimlerle dosya şişer, her kayıtta tamamı yeniden yazılır. |

## Faruk'un kararları

- Çeviri Puzyr içinde gösterilir (A).
- Seçim yolları: otomatik (düzeltilebilir) + elle (kutu ve serbest çizim).
- Seçim sırasında her iki yolda tam ekran; panel baloncuğa saklanır, baloncuğa dokununca açılır ve onay verilir.
- Beyaz boya + çeviri üstüne yazılır; alana dokununca ayrıntı penceresi.
- Hafıza: hazır açılır + **Yeniden çevir** düğmesi + elle silme + 10 günde otomatik silme.

## Benim kararlarım (Faruk düzeltebilir)

1. Serbest çizimde beyaz boya çizilen şeklin içini doldurur (dikdörtgen değil).
2. Sayfaya önce telefondaki hızlı çeviri (ML Kit) yazılır. Yapay zekanın uyarlanmış çevirisi gelince onunla
   değişir. Yapay zeka yoksa ya da olmazsa hızlı çeviri kalır.
3. Yazı kutuya sığacak kadar küçültülür, satırlara bölünür, ortalanır (sığmazsa: karar 7).
4. Mevcut tek alan akışı ("çiz → Çevir") aynen kalır.
5. Aynı sayfayı tanıma iki katlı:
   - sayfa parmak izi tutuyorsa hazır sayfa beklemeden açılır;
   - tutmuyorsa (sayfa biraz kaymış) bu **yeni bir sayfa** sayılır: Faruk normal akışla **Tüm ekran**'ı yeniden
     çalıştırır (kendiliğinden yeniden kurma yok; serbest çizim zaten otomatik kurulamaz). Ama çeviri hafızası
     Rusça satır + dil ile tutulur:
     - bütün satırlar hafızadaysa yapay zekaya **hiç** istek gitmez;
     - en az bir satır yeniyse bütün sayfa için **tek** `askBalloons` isteği atılır (bağlam korunur).
6. **Yeniden çevir:** kayıtlı alanlar ve Rusça metinler aynen kalır; hafıza atlanarak yapay zekaya (ve hızlı
   çeviriye) yeniden sorulur. Alanları yeniden seçmek için **Sil**, sonra **Tüm ekran**. Tek bir alanın yanlış
   okunmasını ayrıntı penceresindeki bugünkü "düzelt ve yeniden çevir" ile giderir. Kayıtlı sayfayı seçim
   katmanında düzenlemek yok.
7. **Sığmayan yazı:** önce yazı alt sınıra kadar küçültülür; sonra beyaz alan sınırlı ölçüde büyür (genişlik ve
   yükseklikte en çok %25) ve **asla başka bir alanın dikdörtgenine girmez**; yine sığmazsa metin "…" ile kesilir,
   tamamı alana dokununca görünür. Yazı sığdırma fonksiyonunun sözleşmesi ve testleri budur.
8. **Sayfa parmak izi:** bugünkü `History.dHash` (tek alan önbelleği) aynen kalır. Sayfa için ayrı, daha büyük bir
   parmak izi: üst ve alt çubuklar hesaba katılmaz, görüntü boyutu da aynı olmalı. Yanlış eşleşmeyi önlemek için
   eşik sıkı tutulur.
9. **Dil:** sayfa kaydında çeviriler dil → metinler şeklinde tutulur. Dil değişince kayıtlı alanlar açılır, hızlı
   çeviri yazılır ve o dil için tek yapay zeka isteği atılır (bu "yeniden sorma" hatası sayılmaz).
10. **10 gün** sayfanın **son açıldığı** günden sayılır (açınca zaman güncellenir). Sık okunan sayfa silinmez.

## Akış

```
Kenar baloncuğu → ekran görüntüsü → Puzyr (donmuş sayfa)
  ├─ Sayfa hafızada var mı? (parmak izi) ── evet → çevrilmiş sayfa açılır  [Yeniden çevir]
  └─ hayır → bugünkü ekran: "kutu çiz → Çevir" ya da [Tüm ekran]
               [Tüm ekran] → panelde seçim: Otomatik | Elle
                 Otomatik: yazılar bulunur → panel baloncuğa saklanır → kutular tam ekranda
                           (dokun: numara ver/geri al · uzun bas: sil · çiz: yeni kutu ekle)
                 Elle:     panel baloncuğa saklanır → araç: ▭ kutu | ✎ serbest → çizilen her alan sıradaki numara
               baloncuğa dokun → panel açılır: "7 alan seçildi" [Geri dön] [Onayla]
               Onayla → alanlar okunur (OCR) → beyaza boyanır, hızlı çeviri yazılır
                      → yapay zeka tek konuşma olarak uyarlar → yazılar değişir
                      → sayfa hafızaya kaydedilir
               Çevrilmiş sayfa: alana dokun → ayrıntı penceresi (bugünkü ResultPanel + notlar)
```

Saklanmış hal (yaklaşık):

```
┌──────────────────────────┐
│  ① ┌──────┐               │
│    │ yazı │      ╭────╮   │   ← sayfa tam ekran
│    └──────┘   ②  │yazı│   │
│                  ╰────╯   │
│        ③ ┌────────┐       │
│          │  yazı  │   (П) │   ← sürüklenebilir baloncuk: dokun → panel
│          └────────┘       │
│  [▭ kutu] [✎ serbest] [↶] │   ← elle modda ince araç şeridi (kenara yapışık, küçük)
└──────────────────────────┘
```

## Parçalar

- **Seçim katmanı** (yeni dosya, ör. `capture/PageSelect.kt`): donmuş sayfa üstünde alanlar.
  - Alan modeli:
    ```
    Region(no, kind = BOX | FREE, rect, path: List<Point>?, ru, confidence)
    ```
    Bugünkü `Balloon` buna dönüşür ya da genişletilir.
  - Hareketler: kutu çizme, serbest çizim, dokunarak numara verme/geri alma, uzun basarak silme, geri al.
  - Serbest çizim kapatılır (son nokta ilk noktaya bağlanır). Çok küçük şekiller yok sayılır.
- **Saklanan panel:** panel açık/kapalı durumu. Kapalıyken yalnız sürüklenebilir baloncuk ve (elle modda) küçük araç
  şeridi görünür.
- **Okuma:**
  - Kutu: bugünkü gibi kırpılıp `Ocr.read(fullScreen=false)`.
  - Serbest: şeklin çevresindeki dikdörtgen kırpılır, şeklin dışı beyaza boyanır, sonra okunur. Böylece komşu
    baloncuğun yazısı karışmaz.
- **Çeviri katmanı** (yeni dosya, ör. `capture/PageOverlay.kt`): her alan için beyaz dolgu (dikdörtgen ya da yol) ve
  sığdırılmış çeviri yazısı.
  - Yazı sığdırma saf bir fonksiyon olur, birim testli. Girdi: metin, kutu boyutu, yazı ölçme fonksiyonu.
    Çıktı: satırlar ve yazı boyu.
- **Sayfa hafızası** (yeni dosya, ör. `store/Pages.kt`):
  - `filesDir/pages/<id>/` altında `page.jpg` (uzun kenar ~1280, JPEG %80) ve `page.json`.
  - `page.json` içeriği: son açılma zamanı, sayfa parmak izi, görüntü boyutu, alanlar, Rusça, ve dil →
    (hızlı çeviri, yapay zeka çevirisi, kaynak).
  - Arama: sayfa parmak izi eşleşmesi (karar 8).
  - Temizlik: uygulama ya da Puzyr açılınca, son açılışı 10 günden eski klasörler silinir (karar 10).
  - Ayarlar'da: "Kayıtlı sayfalar: N · Hepsini sil". Tek sayfa silme: çevrilmiş sayfa ekranında **Sil**.
- **Çeviri önbelleği:** hızlı çeviri bugünkü `History` ile. Yapay zeka çevirisi kalıcı, **Rusça satır + dil**
  anahtarlı bir önbellekte (bugünkü bellek-içi, tüm-liste anahtarlı `balloonAiCache` yerine). Kullanımı karar 5.

## Ölçüt (bitti sayılması için)

- Telefonda: otomatik ve elle (kutu + serbest) seçimle bir sayfa seçilir, panel saklanır ve açılır, onaylanır, çeviri
  beyaz alanlarda okunur. Alana dokununca ayrıntı açılır.
- Aynı sayfa tekrar yakalanınca beklemeden açılır ve yapay zekaya istek gitmez. **Yeniden çevir** yeni istek atar.
- Son açılışı 10 günden eski kayıt silinir (birim testi: saat verilerek).
- Bütün satırları hafızada olan sayfada yapay zekaya istek gitmez (birim testi).
- Birim testleri: yazı sığdırma (küçültme, sınırlı büyüme, komşuya girmeme, "…"), serbest şeklin kapatılması ve
  maske, sayfa kaydı okuma/yazma ve temizlik, çeviri önbelleği.
- `testReleaseUnitTest` geçer.

## Kurucuya kalanlar

- Baloncuğun ve araç şeridinin tam görünüşü (mevcut Axon renkleri ve `GhostButton`/`PrimaryButton` ile).
- Yazı tipi (uygulamanın yazı tipi; çizgi roman yazı tipi isteğe bağlı sonraki iş).
- dHash eşik değeri (sıkı başla, yanlış eşleşme olmasın).
- Otomatik modda sıralama seçenekleri (Otomatik / Sağdan sola) korunur mu, numara dokunuşuyla mı değişir: bugünkü
  `OrderMode` korunur, elle numaralama dokunarak.
