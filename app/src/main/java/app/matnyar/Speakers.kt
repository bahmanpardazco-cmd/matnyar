package app.matnyar

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val MAX_MINUTES = 40 // the model needs the whole recording in memory

/** Finds who speaks when, on the phone. [speakers] is null when the number is unknown. */
fun findTurns(assets: AssetManager, pcm: File, speakers: Int?, onProgress: (Int) -> Unit): List<Turn> {
    if (pcm.length() / 2 > MAX_MINUTES * 60L * SAMPLE_RATE) {
        throw IOException("تفکیک گوینده برای فایل‌های تا $MAX_MINUTES دقیقه ممکن است؛ آن را خاموش کنید یا فایل را کوتاه‌تر کنید")
    }
    val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
    val diarization = OfflineSpeakerDiarization(
        assets,
        OfflineSpeakerDiarizationConfig(
            segmentation = OfflineSpeakerSegmentationModelConfig(
                pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(model = "speakers/segmentation.onnx"),
                numThreads = threads,
            ),
            embedding = SpeakerEmbeddingExtractorConfig(model = "speakers/embedding.onnx", numThreads = threads),
            // Lower thresholds split one person into several: 0.5 found 8 speakers in a real two-person talk.
            clustering = FastClusteringConfig(numClusters = speakers ?: -1, threshold = 0.8f),
        ),
    )
    try {
        val segments = diarization.processWithCallback(readFloats(pcm), { done, total, _ ->
            onProgress(done * 100 / maxOf(total, 1))
            0
        })
        return mergeTurns(segments.map { Turn(it.start, it.end, it.speaker) })
    } finally {
        diarization.release()
    }
}

private fun readFloats(pcm: File): FloatArray {
    val samples = FloatArray((pcm.length() / 2).toInt())
    val bytes = ByteArray(1 shl 16)
    pcm.inputStream().buffered(bytes.size).use { input ->
        var i = 0
        while (i < samples.size) {
            val wanted = minOf(bytes.size, (samples.size - i) * 2)
            var got = 0
            while (got < wanted) {
                val n = input.read(bytes, got, wanted - got)
                if (n < 0) throw IOException("فایل موقت صدا ناقص است")
                got += n
            }
            val shorts = ByteBuffer.wrap(bytes, 0, got).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            repeat(got / 2) { samples[i++] = shorts.get() / 32768f }
        }
    }
    return samples
}
