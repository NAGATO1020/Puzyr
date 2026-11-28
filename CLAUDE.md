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
