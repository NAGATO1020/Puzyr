package app.puzyr.ocr.paddle

/** Okuma modelinin çıktı sınıfı sayısı karakter listesine uyuyor mu (liste + boş + boşluk). */
fun validClasses(outputClasses: Long, chars: Int): Boolean = outputClasses == chars + 2L
