package app.matnyar.speech

import java.util.concurrent.CancellationException
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GroqTest {
    private val server = MockWebServer()
    private val waits = ArrayList<Int>()
    private val groq by lazy { Groq("secret", {}, server.url("/v1").toString()) { waits.add(it) } }

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun answer(code: Int, body: String = "{}") = MockResponse().setResponseCode(code).setBody(body)
    private fun ask() = groq.post("chat", "application/json", "{}".toByteArray())
    private fun refusal() = assertThrows(Groq.Refusal::class.java) { ask() }.message!!

    @Test fun sendsTheKeyAndReadsTheAnswer() {
        server.enqueue(answer(200, """{"text": "سلام"}"""))
        assertEquals("سلام", groq.post("audio", "text/plain", "a".toByteArray(), "bc".toByteArray()).getString("text"))
        val request = server.takeRequest()
        assertEquals("/v1/audio", request.path)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertEquals("abc", request.body.readUtf8())
    }

    @Test fun waitsForTheAllowancePerMinute() {
        server.enqueue(answer(429).setHeader("retry-after", "3"))
        server.enqueue(answer(200))
        ask()
        assertEquals(listOf(4), waits)
    }

    @Test fun givesUpWhenTheDailyAllowanceIsGone() {
        server.enqueue(answer(429).setHeader("retry-after", "4000"))
        assertTrue(refusal().contains("سهمیه"))
        assertTrue(waits.isEmpty())
    }

    @Test fun repeatsAfterPassingFaults() {
        server.enqueue(answer(200, "<html>Please log in to this network</html>"))
        server.enqueue(answer(503))
        server.enqueue(answer(200))
        ask()
        assertEquals(listOf(2, 8), waits)
    }

    @Test fun givesUpAfterSeveralFaults() {
        repeat(4) { server.enqueue(answer(500)) }
        refusal()
        assertEquals(listOf(2, 8, 20), waits)
    }

    @Test fun saysWhenThereIsNoConnection() {
        groq // needs the address while the server still runs
        server.shutdown()
        assertTrue(refusal().contains("اینترنت"))
        assertEquals(listOf(2, 8, 20), waits)
    }

    @Test fun saysWhenTheKeyIsWrong() {
        server.enqueue(answer(401))
        assertTrue(refusal().contains("کلید"))
    }

    @Test fun stopsWhenCancelled() {
        val cancelled = Groq("secret", { throw CancellationException() }, server.url("/v1").toString()) {}
        assertThrows(CancellationException::class.java) { cancelled.post("chat", "application/json") }
        assertEquals(0, server.requestCount)
    }
}
