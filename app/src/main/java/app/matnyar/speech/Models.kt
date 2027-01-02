package app.matnyar.speech

import android.content.Context
import app.matnyar.text.fa
import java.io.File
import java.io.IOException

/**
 * The models that come with the app. Inside the app file they are compressed; each is unpacked once,
 * because the speech library needs far less memory when it can open a real file.
 */
class Models(private val context: Context) {
    private val folder = File(context.noBackupFilesDir, "models")

    /** The path of a model from the app's assets/models folder. */
    fun path(name: String): String {
        val file = File(folder, name)
        if (!file.exists()) unpack(name, file)
        return file.path
    }


    private fun unpack(name: String, target: File) {
        folder.mkdirs()
        // Models of an earlier version of the app.
        folder.listFiles()?.filter { it.name !in NAMES }?.forEach { it.delete() }
        val fresh = File(target.path + ".new")
        context.assets.open("models/$name").use { input ->
            val needed = input.available() / 1_000_000 + 20
            if (folder.usableSpace / 1_000_000 < needed) {
                throw IOException("برای آماده‌سازی مدل‌ها ${needed.fa()} مگابایت جای خالی لازم است.")
            }
            fresh.outputStream().use { input.copyTo(it, 1 shl 16) }
        }
        fresh.renameTo(target)
    }

    companion object {
        const val SPEECH = "koochik-1.0-int8.onnx"
        const val TOKENS = "koochik-1.0-tokens.txt"
        const val SEGMENTATION = "segmentation-3.0.onnx"
        const val VOICES = "voices.onnx"
        private val NAMES = listOf(SPEECH, TOKENS, SEGMENTATION, VOICES)
    }
}
