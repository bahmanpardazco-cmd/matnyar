package app.matnyar.speech

import app.matnyar.audio.Pcm
import app.matnyar.audio.SAMPLE_RATE
import app.matnyar.data.Turn
import app.matnyar.text.mergeTurns
import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.util.concurrent.CancellationException
import kotlin.math.sqrt

// Measured on 5 hours of real meetings, phone calls and videos.
private const val BLOCK = 10 * 60 // seconds heard at once; more needs more memory than small phones have
private const val STEP = 0.5f // how far the listening window moves on, as a share of its length
private const val CAREFUL = 0.8f // how different sentences of one person may sound within a block
private const val SAME = 0.3f // voices closer to each other than this are one person
private const val LEAST = 8f // seconds of speech that are enough to recognise a voice in another block
private const val RARE = 0.01f // share of all speech; noise and far-away talk stay below it
private const val SAMPLE = 30 // seconds of speech that describe a voice
private const val PIECE = 10 // seconds of one segment at most, so that one noisy segment is not everything

/** What one person says within a block, and the sound of the voice as a vector of length 1. */
class Voice(val turns: List<Turn>, val sound: FloatArray) {
    val seconds = turns.sumOf { (it.end - it.start).toDouble() }.toFloat()
}

/**
 * Finds who speaks when, on the phone. A long recording is heard in blocks; afterwards the voices of
 * all blocks are compared as a whole, which is far more reliable than comparing single sentences.
 * [people] is null when their number is unknown.
 */
fun findTurns(models: Models, pcm: Pcm, people: Int?, onPercent: (Int) -> Unit): List<Turn> {
    val embedding = SpeakerEmbeddingExtractorConfig(model = models.path(Models.VOICES), numThreads = THREADS)
    val splitter = OfflineSpeakerDiarization(
        config = OfflineSpeakerDiarizationConfig(
            segmentation = OfflineSpeakerSegmentationModelConfig(
                pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(models.path(Models.SEGMENTATION), STEP),
                numThreads = THREADS,
            ),
            embedding = embedding,
            clustering = FastClusteringConfig(threshold = CAREFUL),
        ),
    )
    val extractor = SpeakerEmbeddingExtractor(config = embedding)
    val voices = ArrayList<Voice>()
    try {
        var from = 0L
        while (from < pcm.size) {
            val to = if (pcm.size - from < BLOCK * SAMPLE_RATE * 5L / 4) pcm.size else pcm.cut(from, pcm.size, BLOCK)
            val samples = pcm.readFloats(from, to)
            var stop: CancellationException? = null
            val segments = splitter.processWithCallback(samples, { done, total, _ ->
                try {
                    onPercent(((from + (to - from) * done / maxOf(total, 1)) * 100 / pcm.size).toInt())
                } catch (e: CancellationException) {
                    stop = e // it must not pass through the native code that is calling us
                }
                0
            })
            stop?.let { throw it }
            val offset = from.toFloat() / SAMPLE_RATE
            for (own in segments.groupBy { it.speaker }.values) {
                val sound = soundOf(extractor, samples, own.map { it.start..it.end })
                voices.add(Voice(own.map { Turn(it.start + offset, it.end + offset, 0) }, sound))
            }
            from = to
        }
    } finally {
        splitter.release()
        extractor.release()
    }
    return mergeTurns(
        samePeople(voices, people).flatMapIndexed { person, own -> own.flatMap { it.turns }.map { it.copy(speaker = person) } },
    )
}

/** Describes a voice by its longest segments. */
private fun soundOf(extractor: SpeakerEmbeddingExtractor, samples: FloatArray, segments: List<ClosedFloatingPointRange<Float>>): FloatArray {
    val pieces = ArrayList<FloatArray>()
    for (s in segments.sortedByDescending { it.endInclusive - it.start }) {
        if (pieces.sumOf { it.size } >= SAMPLE * SAMPLE_RATE) break
        val from = (s.start * SAMPLE_RATE).toInt().coerceIn(0, samples.size)
        val to = (minOf(s.endInclusive, s.start + PIECE) * SAMPLE_RATE).toInt().coerceIn(from, samples.size)
        pieces.add(samples.copyOfRange(from, to))
    }
    val speech = FloatArray(maxOf(pieces.sumOf { it.size }, SAMPLE_RATE / 2)) // the model needs half a second
    var at = 0
    for (piece in pieces) {
        piece.copyInto(speech, at)
        at += piece.size
    }
    val stream = extractor.createStream()
    try {
        stream.acceptWaveform(speech, SAMPLE_RATE)
        stream.inputFinished()
        return extractor.compute(stream).also { v ->
            val length = sqrt(dot(v, v))
            for (i in v.indices) v[i] /= length
        }
    } finally {
        stream.release()
    }
}

/** Puts together the voices that belong to one person, most similar ones first. */
fun samePeople(voices: List<Voice>, people: Int?): List<List<Voice>> {
    class Person(voice: Voice) {
        val own = mutableListOf(voice) // not "voices": within this class that would still mean all of them
        val sound = FloatArray(voice.sound.size) { voice.sound[it] * minOf(voice.seconds, SAMPLE.toFloat()) }
        val seconds get() = own.sumOf { it.seconds.toDouble() }
        fun distance(other: FloatArray) = 1 - dot(sound, other) / sqrt(dot(sound, sound) * dot(other, other))
    }
    val all = voices.sumOf { it.seconds.toDouble() }.toFloat()
    // A few words are too little to tell who it is; such voices only join the others at the end.
    val bySpeech = voices.sortedByDescending { it.seconds }
    val clear = bySpeech.count { it.seconds >= minOf(LEAST, all / 10) }
    val persons = bySpeech.take(maxOf(clear, people ?: 1)).mapTo(ArrayList()) { Person(it) }
    while (persons.size > (people ?: 1)) {
        var best = Float.MAX_VALUE
        var pair = 0 to 0
        for (i in persons.indices) for (j in 0 until i) {
            val distance = persons[i].distance(persons[j].sound)
            if (distance < best) {
                best = distance
                pair = j to i
            }
        }
        if (best > SAME) break
        val (kept, other) = persons[pair.first] to persons.removeAt(pair.second)
        kept.own += other.own
        for (i in kept.sound.indices) kept.sound[i] += other.sound[i]
    }
    // Too many are left? Those who say most are the people. Joining the most similar ones instead would
    // make one person out of two, and leave a noise as the other.
    persons.sortByDescending { it.seconds }
    val real = persons.take(people ?: maxOf(1, persons.count { it.seconds >= RARE * all }))
    for (voice in voices - real.flatMap { it.own }.toSet()) real.minBy { it.distance(voice.sound) }.own += voice
    return real.map { it.own }
}

private fun dot(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    for (i in a.indices) sum += a[i] * b[i]
    return sum
}
