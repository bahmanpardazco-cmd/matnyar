package app.matnyar.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import app.matnyar.audio.SAMPLE_RATE
import app.matnyar.data.Word
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Uses the phone's own speech service (usually Google's). Experimental: file input needs
 * Android 13+, and a service without support for it silently opens the microphone instead.
 * We detect that by checking that somebody really reads the audio we send.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class GoogleEngine(private val context: Context) : Engine {
    override val maxSeconds = 30
    override val timed = false
    private val main = Handler(Looper.getMainLooper())

    override fun recognize(samples: ShortArray): List<Word> = spread(listen(samples), samples.size.toFloat() / SAMPLE_RATE)

    private fun listen(samples: ShortArray): String {
        // Trailing silence makes even short audio larger than the pipe's buffer.
        val bytes = ByteArray(maxOf(samples.size, MIN_SECONDS * SAMPLE_RATE) * 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)
        val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
        val session = Session()
        var recognizer: SpeechRecognizer? = null // only touched on the main thread
        try {
            thread { session.feed(writeEnd, bytes) }
            main.post {
                try {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                        setRecognitionListener(session)
                        startListening(request(readEnd))
                    }
                } catch (e: RuntimeException) {
                    session.fail("سرویس گفتار گوشی اجرا نشد")
                }
            }
            if (!session.reading.await(10, TimeUnit.SECONDS)) {
                throw IOException("سرویس گفتار این گوشی فایل صوتی را نمی‌پذیرد؛ از حالت دیگری استفاده کنید")
            }
            if (!session.finished.await(120, TimeUnit.SECONDS)) {
                throw IOException("سرویس گفتار گوشی پاسخ نداد")
            }
            session.error?.let { throw IOException(it) }
            return session.text.toString().trim()
        } finally {
            main.post { recognizer?.destroy() }
            readEnd.close()
        }
    }

    private fun request(audio: ParcelFileDescriptor) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audio)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)

    private class Session : RecognitionListener {
        val reading = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val text = StringBuffer()
        @Volatile var error: String? = null
        @Volatile private var allSent = false

        fun feed(pipe: ParcelFileDescriptor, bytes: ByteArray) {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe).use { out ->
                    var sent = 0
                    while (sent < bytes.size) {
                        val n = minOf(4096, bytes.size - sent)
                        out.write(bytes, sent, n) // blocks while the pipe is full
                        sent += n
                        if (sent > PIPE_BYTES) reading.countDown()
                    }
                    allSent = true
                }
            } catch (e: IOException) {
                // The service closed its end early; onResults checks allSent.
            }
        }

        fun fail(message: String) {
            error = message
            finish()
        }

        private fun finish() {
            finished.countDown()
            reading.countDown()
        }

        private fun add(results: Bundle?) {
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.let { text.append(it).append(' ') }
        }

        override fun onSegmentResults(results: Bundle) = add(results)
        override fun onEndOfSegmentedSession() = finish()

        override fun onResults(results: Bundle?) {
            // Services without segmented sessions stop at the first pause and drop the rest.
            if (!allSent) return fail("سرویس گفتار گوشی فقط بخشی از فایل را خواند؛ از حالت دیگری استفاده کنید")
            if (text.isEmpty()) add(results)
            finish()
        }

        override fun onError(code: Int) = when (code) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish()
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                fail("سرویس گفتار این گوشی فارسی را پشتیبانی نمی‌کند")
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                fail("اتصال اینترنت برقرار نشد")
            else -> fail("سرویس گفتار گوشی خطا داد ($code)")
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rms: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partial: Bundle?) {}
        override fun onEvent(type: Int, params: Bundle?) {}
    }

    private companion object {
        const val PIPE_BYTES = 64 * 1024
        const val MIN_SECONDS = 4
    }
}
