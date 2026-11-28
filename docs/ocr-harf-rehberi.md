# Çizgi roman Rusçası: harf ve yazı rehberi (OCR için)

Kaynak: Faruk'un gönderdiği 56 ekran görüntüsü (`ocr-samples/real/`).
Her balondaki metin elle okundu: `ocr-samples/transcripts.txt`.
Bu dosya OCR'ı eğitmek ve test etmek için **doğru cevap** olarak kullanılacak.

## 1. Görülen yazı stilleri (5 seri)

| Stil | Örnek seri | Özellik |
|---|---|---|
| A. Yuvarlak webtoon fontu | Akademi webtoon'u (webp-1..5) | Hepsi büyük harf, ince ve düzgün. Kalın balonlarda kalın sürümü kullanılıyor. |
| B. Klasik manga fontu (Anime Ace benzeri) | Plastic Memories | Büyük harf, dar ve el yazısı havasında. Dikdörtgen kutularda yazıyor. |
| C. Karışık doujin fontu | Genshin | Büyük harf ve **küçük harf karışık**. Küçük ve ince yazılar var. Ses efektleri el çizimi ve eğik. |
| D. El yazısı manga fontu | Demon Slayer (Kimetsu) | En zor stil. Harf şekilleri en çok bu stilde değişiyor (bkz. bölüm 2). |
| E. Eğik ve kalın 4-koma fontu | Mushoku Tensei | Büyük harf, hafif eğik. Çok küçük yan yazılar var. |

## 2. Harf tuzakları (OCR'ın karıştıracağı şekiller)

| Harf | Çizgi romandaki şekli | Neyle karışır |
|---|---|---|
| **Д** | Üstü sivri bir üçgen (Δ). D stilinde Latin **A**'ya çok benziyor. Örnek: НАЙДУ "НАЙАУ" gibi görünüyor, ДРУГАЯ "АРУГАЯ", ВЕДЁТ "ВЕАЁТ". | А, Λ |
| **Л** | Yunanca Λ gibi: tepesi sivri, iki bacaklı. | Д, А, Λ |
| **И** | D stilinde küçük **u** gibi. Örnek: ЗАХОДИ "ЗАХОАU" gibi görünüyor. | U, N (ters) |
| **Й** | И'nin üstünde küçük bir kavis. Kavis kaybolunca И'ye dönüşüyor. | И |
| **Е** | D stilinde yuvarlak **Є** şeklinde. | Є, С |
| **Ё** | Çoğu yerde **noktasız** (ВСЕ = всё). D ve E stillerinde noktalı yazılmış. | Е |
| **У** | D stilinde Latin **Y** gibi. | Y, Ч |
| **Р** | El yazısında kuyruklu. | P, Ф |
| **Я** | Ters R. | R |
| **Ы** | Ь ve I bitişik yazılınca iki harf sanılıyor. | ЬI, ЪI |
| **Ш / Щ** | Щ'nin küçük kuyruğu silik olunca Ш sanılıyor. | Ш |
| **Ж** | Ortası sıkışınca X gibi görünüyor. | Х, К |
| **Б / В** | El yazısı fontta birbirine çok yakın. | 6, В/Б |
| **З / Э** | Rakamlarla karışıyor. | 3 |
| **О** | Rakamla karışıyor. | 0 |
| **Ъ** | Seyrek (7 kez), Ь'ye çok benziyor. | Ь |

## 3. Sayfa ve balon tuzakları

- **Satır sonunda tireyle bölme** çok sık: НА-ДЕЖДЕ, ТРА-ДИЦИОННЫЕ, ПРО-ШЛО, ВЫ-НОСЛИВОСТЬ. Satır sonu tire + sonraki satır birleştirilecek. Bazen tire bile yok (СТ / ВУЮ).
- **Ses efektleri (SFX):**
  - Rusça olanlar: ХРЯСЬ, ВЖУХ, ЧАВК, ТУ-ДУМ, ДЁРГ, ЗВЯК, НЮХ, ГЬЯЯ, ЗЫРК.
  - Korece / Japonca / İngilizce olanlar: 버럭, ドン, GRAB, BEAM.
  - Rusça olmayanlar elenecek. Rusça olanlar "ses efekti" notuyla gösterilecek.
- **Bölünmüş ses efektleri:** ХРЯСЬ harfleri dikey ve dağınık duruyor (Х / Р / Я / С / Ь). Yazı bulucu bunları ayrı ayrı bulabilir; yakın ve tek harflik kutular birleştirilecek.
- **Çevirmen notları:** "ПРИМ.:", "ПП:", yıldızlı (*) küçük yazılar. Not olarak işaretlenecek.
- **Sayfa numaraları** (9, 10, 31, 32...) ve **sayılar** (81,920, 600, 3613) metin değil, elenecek ya da olduğu gibi bırakılacak.
- **Siyah zemin üstünde beyaz ve çerçeveli yazı** var (ПЕРЕД СВОЕЙ СМЕРТЬЮ...). Ön işlemede renk ters çevrilecek.
- **Noktalı (raster) arka plan** üstünde yazı var. Gürültü temizlenmeli.
- **Sansür:** "XXX" Latin harfiyle yazılmış, çevrilmeyecek.
- **Reklam bantları** (alttaki oyun reklamı) elenecek.
- **Tırnak türleri:** "…" ve «…». **Apostrof** de var: О'НИ.

## 4. Harf kapsamı (56 sayfada kaç kez görüldü)

Büyük harf: **33 harfin hepsi görüldü.** En seyrek olanlar: Ъ (7), Ф (21), Ц (40), Щ (56), Ё (63).

Küçük harf (C, D, E stillerindeki küçük yazılar): toplam yaklaşık 600 harf.
- **Hiç görülmedi:** ъ.
- **Çok az görüldü:** ф (1), щ (1), ё (2), э (3), ц (4), ю (4).

Eksik ve az görülen harfler için yapay eğitim görüntülerinde bunların payı özellikle artırılacak.
