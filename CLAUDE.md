# Puzyr

Android uygulaması: Rusça çizgi roman okurken ekranda duran baloncuk; yazıyı okur, okunuşunu,
çevirisini ve kelime anlamlarını gösterir. Önce çevrimdışı.

- Proje fişi (Axon): `Learning/Puzyr` (n:e245). Oturum başında `axon_start {action: "work", projet: "Learning/Puzyr"}`.
- Tasarım: `docs/tasarim.md`. OCR harf rehberi: `docs/ocr-harf-rehberi.md`.
- Test görüntüleri ve doğru metinleri: `ocr-samples/`.
- Derleme: `./gradlew assembleRelease` (JAVA_HOME = JDK 17, ANDROID_HOME = `%LOCALAPPDATA%\Android\Sdk`).
- Yayın: `scripts/release.ps1 <sürüm>` → GitHub Release `vX.Y.Z` + `puzyr.apk`. Uygulama bunu görüp "Güncelleme var" der.
- İmza anahtarı ve şifresi depoda DEĞİL: `C:\Users\Faruk\source\Puzyr-keys\`. Asla commit etme, Axon'a yazma.
- Kullanıcıyla Türkçe konuş.

## Kararlar (Faruk, 2026-11-29)
- Gerçek ekran görüntüleri (`ocr-samples/`) Tesseract eğitiminde KULLANILIR; eğitim ve ölçüm sayfaları ayrı tutulur. Kırpıntılar git'e girmez.
- GitHub deposu ŞİMDİLİK herkese açık kalır (telefonun otomatik güncellemesi şifresiz GitHub API'ye bağlı: `update/UpdateChecker.kt`).
  Uygulama tamamen bitince (güncellemeler bitince) depo GİZLİ yapılır.
- O zamana kadar gerçek sayfalarla eğitilmiş OCR modeli APK'ya ve depoya KONMAZ: Ayarlar'da "OCR modeli yükle" ile Faruk dosyayı telefona kendisi kopyalar.
  Depo gizli olunca model APK'ya konabilir; ama önce güncelleme kodu gizli depoda (salt okunur token ile) çalışacak şekilde değiştirilmeli.
- Claude API eklenmez (Faruk hesap açmak istemiyor). Bulutta Gemini kullanılır.
