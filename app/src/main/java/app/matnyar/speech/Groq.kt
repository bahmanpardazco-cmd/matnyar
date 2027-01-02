package app.matnyar.speech

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val PATIENCE = 120 // seconds; a longer wait means the hourly or daily allowance is used up
private val PAUSES = listOf(2, 8, 20) // seconds before trying again after a passing fault

/** Talks to Groq with the user's own key: waits for the allowance per minute and repeats after passing faults. */
class Groq(
    private val key: String,
    private val check: () -> Unit,
    private val base: String = "https://api.groq.com/openai/v1",
    private val sleep: (seconds: Int) -> Unit = { seconds ->
        repeat(seconds * 5) {
            check()
            Thread.sleep(200)
        }
    },
) {
    fun post(path: String, type: String, vararg body: ByteArray): JSONObject {
        var faults = 0
        while (true) {
            check()
            val c = URL("$base/$path").openConnection() as HttpURLConnection
            val wait = try {
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 20_000
                c.readTimeout = 180_000
                c.setRequestProperty("Authorization", "Bearer $key")
                c.setRequestProperty("Content-Type", type)
                c.outputStream.use { out -> body.forEach(out::write) }
                when (val code = c.responseCode) {
                    200 -> return JSONObject(c.inputStream.bufferedReader().readText())
                    429 -> {
                        val seconds = c.getHeaderField("retry-after")?.toDoubleOrNull()?.toInt() ?: 30
                        if (seconds > PATIENCE) throw Refusal("سهمیهٔ رایگان Groq فعلاً تمام شد؛ حدود ${minutes(seconds)} دیگر «ادامه» را بزنید.")
                        seconds + 1
                    }
                    401 -> throw Refusal("کلید Groq درست نیست؛ آن را در تنظیمات دوباره وارد کنید.")
                    403 -> throw Refusal("Groq این درخواست را نپذیرفت؛ شاید از این کشور یا شبکه در دسترس نباشد.")
                    413 -> throw Refusal("این درخواست برای Groq بیش از حد بزرگ بود.")
                    422, 498, in 500..599 ->
                        PAUSES.getOrNull(faults++) ?: throw Refusal("سرویس Groq فعلاً پاسخ نمی‌دهد ($code)؛ کمی بعد دوباره امتحان کنید.")
                    else -> throw Refusal("پاسخ نامعتبر از سرویس Groq ($code).")
                }
            } catch (e: Refusal) {
                throw e
            } catch (e: IOException) {
                PAUSES.getOrNull(faults++) ?: throw Refusal("اتصال به اینترنت یا به سرویس Groq برقرار نشد.")
            } catch (e: JSONException) { // cut off, or a page that the network put in between
                PAUSES.getOrNull(faults++) ?: throw Refusal("به‌جای پاسخ Groq چیز دیگری رسید؛ اتصال اینترنت را بررسی کنید.")
            } finally {
                c.disconnect()
            }
            sleep(wait)
        }
    }

    private fun minutes(seconds: Int) = if (seconds < 5400) "${(seconds + 59) / 60} دقیقه" else "${(seconds + 1800) / 3600} ساعت"

    /** A failure that trying again right away would not cure. The message is for the user. */
    class Refusal(message: String) : IOException(message)
}
