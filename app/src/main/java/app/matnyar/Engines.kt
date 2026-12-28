package app.matnyar

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

interface Engine {
    /** Longest piece of audio this engine takes at once. */
    val maxSeconds: Int
    fun transcribe(samples: ShortArray): String
}

/** An engine that also tells when each word was spoken, in seconds from the start of the samples. */
interface TimedEngine : Engine {
    fun transcribeWords(samples: ShortArray): List<Word>
}

/** Runs the bundled Shenava model on the phone. */
class OfflineEngine(assets: AssetManager) : Engine {
    override val maxSeconds = 20

    private val recognizer = OfflineRecognizer(
        assets,
        OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                nemo = OfflineNemoEncDecCtcModelConfig(model = "model/model.onnx"),
                tokens = "model/tokens.txt",
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4),
            ),
        ),
    )

    fun release() = recognizer.release()

    override fun transcribe(samples: ShortArray): String {
        val stream = recognizer.createStream()
        try {
            // Very short turns get trailing silence, the model needs some context.
            val padded = samples.copyOf(maxOf(samples.size, SAMPLE_RATE))
            stream.acceptWaveform(FloatArray(padded.size) { padded[it] / 32768f }, SAMPLE_RATE)
            recognizer.decode(stream)
            return recognizer.getResult(stream).text
        } finally {
            stream.release()
        }
    }
}

/**
 * Sends audio to Groq's Whisper service with the user's own key.
 * [vocabulary] holds words the user corrected before, as a spelling hint.
 */
class GroqEngine(private val apiKey: String, private val vocabulary: Collection<String>) : TimedEngine {
    override val maxSeconds = 600 // about 19 MB of WAV; the free limit is 25 MB

    override fun transcribe(samples: ShortArray): String =
        request(samples, "response_format" to "json").getString("text")

    override fun transcribeWords(samples: ShortArray): List<Word> {
        val reply = request(samples, "response_format" to "verbose_json", "timestamp_granularities[]" to "word")
        val words = reply.optJSONArray("words")
        if (words == null) {
            if (reply.optString("text").isBlank()) return emptyList()
            throw IOException("سرویس آنلاین زمان کلمه‌ها را نفرستاد")
        }
        return List(words.length()) {
            val w = words.getJSONObject(it)
            Word(w.getString("word"), w.getDouble("start").toFloat(), w.getDouble("end").toFloat())
        }
    }

    private fun request(samples: ShortArray, vararg options: Pair<String, String>): JSONObject {
        val fields = mutableListOf("model" to "whisper-large-v3", "language" to "fa", *options)
        if (vocabulary.isNotEmpty()) fields.add("prompt" to vocabulary.distinct().takeLast(30).joinToString("، "))
        val boundary = "matnyar-${System.nanoTime()}"
        val head = buildString {
            for ((name, value) in fields) {
                append("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
            }
            append("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n")
            append("Content-Type: audio/wav\r\n\r\n")
        }.toByteArray()
        val wav = toWav(samples)
        val tail = "\r\n--$boundary--\r\n".toByteArray()

        val c = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 20_000
            c.readTimeout = 180_000
            c.setRequestProperty("Authorization", "Bearer $apiKey")
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.setFixedLengthStreamingMode(head.size + wav.size + tail.size)
            c.outputStream.use { it.write(head); it.write(wav); it.write(tail) }
            when (val code = c.responseCode) {
                200 -> return JSONObject(c.inputStream.bufferedReader().readText())
                401 -> throw IOException("کلید Groq درست نیست")
                403 -> throw IOException("Groq این درخواست را نپذیرفت؛ از حالت آفلاین استفاده کنید")
                429 -> throw IOException("سهمیهٔ رایگان فعلاً تمام شده؛ کمی بعد یا با حالت آفلاین امتحان کنید")
                else -> throw IOException("پاسخ نامعتبر از سرویس آنلاین ($code)")
            }
        } finally {
            c.disconnect()
        }
    }
}
