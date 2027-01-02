package app.matnyar.speech

import app.matnyar.data.Turn
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakersTest {
    /** A voice that speaks for [seconds]; the more the degrees differ, the less alike two voices sound. */
    private fun voice(degrees: Int, seconds: Float, from: Float = 0f) = Voice(
        listOf(Turn(from, from + seconds, 0)),
        floatArrayOf(cos(Math.toRadians(degrees.toDouble())).toFloat(), sin(Math.toRadians(degrees.toDouble())).toFloat()),
    )

    private fun groups(people: Int?, vararg voices: Voice) =
        samePeople(voices.toList(), people).map { own -> own.map { voices.indexOf(it) }.toSet() }.toSet()

    @Test fun joinsTheSameVoiceFromDifferentBlocks() {
        assertEquals(
            setOf(setOf(0, 2), setOf(1, 3)),
            groups(null, voice(0, 60f), voice(90, 40f), voice(10, 50f, 600f), voice(80, 70f, 600f)),
        )
    }

    @Test fun aFewWordsAreNotAnotherPerson() {
        assertEquals(setOf(setOf(0, 2), setOf(1)), groups(null, voice(0, 60f), voice(90, 40f), voice(44, 1.5f)))
        // Unless nobody says more than that.
        assertEquals(setOf(setOf(0), setOf(1)), groups(null, voice(0, 2f), voice(90, 1f)))
    }

    @Test fun findsAsManyPeopleAsTheUserSays() {
        val voices = arrayOf(voice(0, 60f), voice(90, 40f), voice(50, 9f), voice(10, 30f))
        assertEquals(setOf(setOf(0, 3), setOf(1, 2)), groups(2, *voices))
        assertEquals(1, groups(1, *voices).size)
        assertEquals(setOf(setOf(0), setOf(1)), groups(2, voice(0, 60f), voice(5, 1f)))
        assertEquals(setOf(setOf(0)), groups(3, voice(0, 60f)))
    }

    @Test fun aNoiseDoesNotTakeThePlaceOfAPerson() {
        assertEquals(setOf(setOf(0), setOf(1, 2)), groups(2, voice(0, 60f), voice(60, 40f), voice(180, 10f)))
        assertEquals(setOf(setOf(0), setOf(1, 2)), groups(null, voice(0, 1000f), voice(60, 500f), voice(180, 10f)))
        assertEquals(3, groups(null, voice(0, 60f), voice(60, 40f), voice(180, 10f)).size)
    }

    @Test fun nobodySpeaks() = assertTrue(samePeople(emptyList(), null).isEmpty() && samePeople(emptyList(), 2).isEmpty())
}
