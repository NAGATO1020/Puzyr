// Bilgisayardaki test için en küçük Android taklitleri: uygulamanın Dictionary.kt dosyası değiştirilmeden derlensin.
// Test sözlüğü Dictionary.loadFrom(klasör) ile yükler; bu sınıflar hiç çağrılmaz.
@file:Suppress("unused", "PackageDirectoryMismatch")

package android.content

import java.io.File
import java.io.InputStream

abstract class Context {
    abstract val filesDir: File
    abstract val assets: AssetManager
}

abstract class AssetManager {
    abstract fun open(name: String): InputStream
}
