package app.matnyar.speech

import app.matnyar.audio.SAMPLE_RATE
import app.matnyar.audio.toM4a
import app.matnyar.audio.toWav
import app.matnyar.data.Word
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.io.File
import java.io.IOException

interface Engine {
    /** Longest piece of audio this engine takes at once. */
    val maxSeconds: Int

    /** Whether the times of the words are measured, not guessed. */
    val timed: Boolean

    /** What is said in the samples; times are seconds from their start. */
    fun recognize(samples: ShortArray): List<Word>
}

/** As many as the fast cores of a phone. */
val THREADS = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)

private const val TOKEN_SECONDS = 0.08f // the model's time step

// The model reports words a little late, which gave the last word of a turn to the next speaker.
private const val TOKEN_DELAY = 0.3f

/** Joins word pieces into words; a piece that starts a word carries a leading space. */
fun joinTokens(tokens: List<String>, times: List<Float>): List<Word> {
    val words = ArrayList<Word>()
    for ((token, time) in tokens.zip(times)) {
        val text = token.replace('▁', ' ')
        val last = words.lastOrNull()
        if (last == null || text.startsWith(" ")) words.add(Word(text.trim(), time, time + TOKEN_SECONDS))
        else words[words.lastIndex] = Word(last.text + text.trim(), last.start, time + TOKEN_SECONDS)
    }
    return words.filter { it.text.isNotEmpty() }
}

/** Gives words without known times an equal pace over [seconds]. */
fun spread(text: String, seconds: Float): List<Word> {
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val letters = words.sumOf { it.length }
    var said = 0
    return words.map { word ->
        val start = seconds * said / letters
        said += word.length
        Word(word, start, seconds * said / letters)
    }
}

/** Runs the bundled Shenava model on the phone. */
class OfflineEngine(models: Models) : Engine {
    override val maxSeconds = 20
    override val timed = true

    private val recognizer = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                nemo = OfflineNemoEncDecCtcModelConfig(model = models.path(Models.SPEECH)),
                tokens = models.path(Models.TOKENS),
                numThreads = THREADS,
            ),
        ),
    )

    fun release() = recognizer.release()

    override fun recognize(samples: ShortArray): List<Word> {
        val stream = recognizer.createStream()
        try {
            // Very short audio gets trailing silence, the model needs some context.
            val padded = FloatArray(maxOf(samples.size, SAMPLE_RATE))
            for (i in samples.indices) padded[i] = samples[i] / 32768f
            stream.acceptWaveform(padded, SAMPLE_RATE)
            recognizer.decode(stream)
            val result = recognizer.getResult(stream)
            return joinTokens(result.tokens.toList(), result.timestamps.map { maxOf(0f, it - TOKEN_DELAY) })
        } finally {
            stream.release()
        }
    }
}

/**
 * Sends audio to Groq's Whisper service.
 * [vocabulary] holds words the user corrected before, as a spelling hint.
 */
class GroqEngine(private val groq: Groq, private val vocabulary: Collection<String>, private val temp: File) : Engine {
    override val maxSeconds = 300 // short enough to lose little when the connection breaks
    override val timed = true

    override fun recognize(samples: ShortArray): List<Word> {
        val (name, audio) = packed(samples)
        val fields = mutableListOf(
            "model" to "whisper-large-v3",
            "language" to "fa",
            "response_format" to "verbose_json",
            "timestamp_granularities[]" to "word",
        )
        if (vocabulary.isNotEmpty()) fields.add("prompt" to vocabulary.distinct().takeLast(30).joinToString("، "))
        val boundary = "minutes-${System.nanoTime()}"
        val head = buildString {
            for ((field, value) in fields) {
                append("--$boundary\r\nContent-Disposition: form-data; name=\"$field\"\r\n\r\n$value\r\n")
            }
            append("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n")
            append("Content-Type: application/octet-stream\r\n\r\n")
        }.toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()
        val reply = groq.post("audio/transcriptions", "multipart/form-data; boundary=$boundary", head, audio, tail)
        val words = reply.optJSONArray("words")
        if (words == null) {
            if (reply.optString("text").isBlank()) return emptyList()
            throw IOException("سرویس آنلاین زمان کلمه‌ها را نفرستاد.")
        }
        return List(words.length()) {
            val w = words.getJSONObject(it)
            Word(w.getString("word").trim(), w.getDouble("start").toFloat(), w.getDouble("end").toFloat())
        }.filter { it.text.isNotEmpty() }
    }

    /** Compressed, to save the user's data allowance; as WAV if the phone's encoder fails. */
    private fun packed(samples: ShortArray): Pair<String, ByteArray> {
        val file = File.createTempFile("upload", ".m4a", temp)
        return try {
            toM4a(samples, file)
            "audio.m4a" to file.readBytes()
        } catch (e: Exception) {
            "audio.wav" to toWav(samples)
        } finally {
            file.delete()
        }
    }
}
