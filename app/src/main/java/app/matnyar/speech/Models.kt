package app.matnyar.speech

import android.content.Context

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

    val ready get() = NAMES.all { File(folder, it).exists() }

    private fun unpack(name: String, target: File) {
        folder.mkdirs()
        // Models of an earlier version of the app.
        folder.listFiles()?.filter { it.name !in NAMES }?.forEach { it.delete() }
        if (folder.usableSpace < SPACE) throw IOException("برای آماده‌سازی مدل‌ها حدود ۲۵۰ مگابایت جای خالی لازم است.")
        val fresh = File(target.path + ".new")
        context.assets.open("models/$name").use { input -> fresh.outputStream().use { input.copyTo(it, 1 shl 16) } }
        fresh.renameTo(target)
    }

    companion object {
        const val SPEECH = "koochik-1.0-int8.onnx"
        const val TOKENS = "koochik-1.0-tokens.txt"
        const val SEGMENTATION = "segmentation-3.0.onnx"
        const val VOICES = "voices.onnx"
        private val NAMES = listOf(SPEECH, TOKENS, SEGMENTATION, VOICES)
        private const val SPACE = 250_000_000L
    }
}
