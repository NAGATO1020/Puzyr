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
