package icu.nullptr.polyglot.core

import android.content.Context
import java.io.File

class FileManager(context: Context) {
    private val filesDir: File = context.filesDir.resolve("polyglotyt")

    val configDir: File = filesDir.resolve("config")
    val cacheDir: File = filesDir.resolve("cache")
    val logDir: File = filesDir.resolve("logs")

    init {
        configDir.mkdirs()
        cacheDir.mkdirs()
        logDir.mkdirs()
    }
}
