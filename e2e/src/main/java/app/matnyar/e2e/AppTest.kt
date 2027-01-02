package app.matnyar.e2e

import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

private const val APP = "app.matnyar"
private const val LONG_WORK = 300 // seconds; an emulator is much slower than a phone

/** Goes the ways a user goes, on the finished app file, with real audio and the real models. */
@RunWith(AndroidJUnit4::class)
class AppTest {
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private var test = ""

    @get:Rule val watcher = object : TestWatcher() {
        override fun starting(description: Description) {
            test = description.methodName
        }

        override fun failed(e: Throwable, description: Description) = shot("FAILED")
    }

    @Before fun freshlyInstalled() {
        Configurator.getInstance().waitForIdleTimeout = 0 // a progress bar never stands still
        shell("pm clear $APP")
        device.wakeUp()
        device.setOrientationNatural()
    }

    @After fun upright() = device.unfreezeRotation()

    private fun shell(command: String): String = device.executeShellCommand(command)
    private fun shot(name: String) {
        SystemClock.sleep(700) // let movements end
        shell("screencap -p /data/local/tmp/shots/$test-$name.png")
    }

    private fun find(by: BySelector, seconds: Int): UiObject2? = device.wait(Until.findObject(by), seconds * 1000L)
    private fun see(by: BySelector, seconds: Int = 20): UiObject2 = find(by, seconds) ?: throw AssertionError("Not on the screen: $by")
    private fun see(text: String, seconds: Int = 20) = see(By.textContains(text), seconds)
    private fun gone(text: String, seconds: Int = 20) =
        assertTrue("Still on the screen: $text", device.wait(Until.gone(By.textContains(text)), seconds * 1000L))

    private fun tap(by: BySelector) {
        repeat(4) {
            try {
                see(by).click()
                SystemClock.sleep(400)
                return
            } catch (e: StaleObjectException) {
                // The screen was just drawn again.
            }
        }
        see(by).click()
    }

    private fun tap(text: String) = tap(By.text(text))
    private fun tapIcon(label: String) = tap(By.desc(label))

    /** Scrolls down until [by] can be seen. */
    private fun scrollTo(by: BySelector): UiObject2 {
        repeat(15) {
            find(by, 1)?.let { found -> if (found.visibleBounds.bottom < device.displayHeight * 0.85) return found }
            device.swipe(device.displayWidth / 2, device.displayHeight * 6 / 10, device.displayWidth / 2, device.displayHeight * 3 / 10, 25)
        }
        return see(by)
    }

    private fun write(field: Int, text: String) {
        see(By.clazz("android.widget.EditText"))
        device.findObjects(By.clazz("android.widget.EditText"))[field].text = text
        SystemClock.sleep(300)
    }

    private fun allow() {
        val yes = By.res(Pattern.compile(".*:id/permission_allow(_foreground_only)?_button"))
        repeat(2) { find(yes, 4)?.click() }
    }

    private fun open() {
        context.startActivity(context.packageManager.getLaunchIntentForPackage(APP)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        see(By.pkg(APP))
    }

    /** Sends a recording to the app, as a messenger does. */
    private fun share(name: String, type: String) {
        val file = File(context.filesDir, name)
        context.assets.open(name).use { input -> file.outputStream().use { input.copyTo(it) } }
        val uri = FileProvider.getUriForFile(context, "app.matnyar.e2e.files", file)
        context.startActivity(
            Intent(Intent.ACTION_SEND).setType(type).setPackage(APP).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
        see("آماده‌سازی")
    }

    private fun begin() {
        tap("شروع تبدیل به متن")
        if (Build.VERSION.SDK_INT >= 33) allow()
    }

    @Test fun aFileBecomesTextAndMinutes() {
        open()
        see("صدای جلسه را به متن")
        shot("1-welcome")
        share("talk.m4a", "audio/mp4")
        see("کل صدا تبدیل می‌شود")
        SystemClock.sleep(3000) // the picture of the sound
        shot("2-setup")
        see(By.descContains("بخش انتخاب‌شده")).click()
        tap("شروع از این‌جا")
        see("فقط")
        shot("3-part")
        tap("انتخاب کل صدا")
        see("کل صدا تبدیل می‌شود")
        scrollTo(By.text("۲")).click()
        shot("4-speakers")
        begin()
        shot("5-working")
        see("برای نام‌گذاری", LONG_WORK)
        see("شخص ۱")
        see("شخص ۲")
        shot("6-text")

        tapIcon("نام‌گذاری")
        write(0, "رضا")
        tap("ذخیره")
        see("رضا")

        tapIcon("گزینه‌های این سطر")
        shot("7-line")
        tap("ویرایش متن")
        val field = see(By.clazz("android.widget.EditText"))
        val old = field.text
        assertTrue(old, old.any { it in 'ا'..'ی' })
        field.text = "آزمایش " + old.substringAfter(' ')
        shot("8-edit")
        tap("ذخیره")
        see("این اصلاح جای دیگری هم لازم است؟")
        tap("برای جلسه‌های بعدی هم به خاطر بسپار")
        shot("9-correction")
        tap("تأیید")
        see(By.textStartsWith("آزمایش ")).click()
        see(By.desc("مکث"))
        shot("10-playing")
        tapIcon("مکث")

        tap("صورت‌جلسه")
        shot("11-no-minutes")
        tap("پر کردن فرم (بدون اینترنت)")
        see("موضوع جلسه")
        write(0, "بررسی نسخهٔ تازهٔ اپ")
        shot("12-form")
        scrollTo(By.text("افزودن تصمیم")).click()
        SystemClock.sleep(500)
        shot("13-decision")
        scrollTo(By.text("خروجی Word و PDF")).click()
        tap("هر دو")
        shot("14-export")
        for (format in listOf("PDF", "Word")) {
            if (format == "Word") {
                scrollTo(By.text("خروجی Word و PDF")).click()
                tap("هر دو")
            }
            tap(format)
            tap("ذخیره در گوشی")
            val save = see(By.res("android:id/button1"))
            if (format == "PDF") shot("15-save")
            save.click()
            see("خروجی Word و PDF")
        }
        device.setOrientationLeft()
        shot("16-sideways")
        device.setOrientationNatural()
        device.pressBack()
        see("صورت‌جلسه دارد")
        shot("17-home")

        // A look at the setup must not cost the text.
        tap("صورت‌جلسه دارد")
        tapIcon("گزینه‌ها")
        tap("تبدیل دوباره")
        see("آماده‌سازی")
        device.pressBack()
        see("رضا")
    }

    @Test fun workGoesOnAfterTheAppWasKilled() {
        share("long.mp3", "audio/mpeg")
        begin()
        see(By.text(Pattern.compile("نوشتن متن: [۲-۹][۰-۹]٪.*")), LONG_WORK)
        device.pressHome()
        device.openNotification()
        shot("1-notification")
        device.pressBack()
        shell("am force-stop $APP")
        open()
        see("نیمه‌تمام")
        shot("2-stopped")
        tap("نیمه‌تمام")
        tap("ادامه")
        see("برای نام‌گذاری", LONG_WORK)
        shot("3-finished")
        tapIcon("گزینه‌های این سطر")
        tap("تصمیم")
        see("به «تصمیم‌ها» اضافه شد")
        SystemClock.sleep(1500)
        see("به «تصمیم‌ها» اضافه شد", 1) // messages stay long enough to be read
        shot("4-added")
        tap("صورت‌جلسه")
        see("تصمیم ۱")
    }

    @Test fun aBrokenFileIsExplained() {
        share("broken.mp3", "audio/mpeg")
        see("نمی‌تواند این فایل را پخش کند")
        begin()
        see("فایل صوتی باز نشد", 60)
        shot("1-explained")
    }

    @Test fun workCanBeStopped() {
        share("long.mp3", "audio/mpeg")
        begin()
        see("نوشتن متن", LONG_WORK)
        tap("توقف")
        see("تبدیل نیمه‌تمام ماند", 60)
        shot("1-stopped")
        if (find(By.text("همین متن کافی است"), 2) != null) tap("همین متن کافی است")
    }

    @Test fun aMeetingIsRecorded() {
        open()
        tap("ضبط جلسه")
        allow()
        see("در حال ضبط")
        SystemClock.sleep(4000)
        shot("1-recording")
        tap("مکث")
        see("ادامه")
        tap("ادامه")
        device.pressHome()
        SystemClock.sleep(3000)
        open()
        see("در حال ضبط")
        tap("پایان")
        see("آماده‌سازی")
        see("کل صدا تبدیل می‌شود")
        shot("2-setup")
        begin()
        gone("شروع تبدیل به متن")
        assertTrue(device.wait(Until.gone(By.text("توقف")), LONG_WORK * 1000L))
        shot("3-result")
    }

    @Test fun meetingsAreFoundRenamedAndDeleted() {
        share("voice.ogg", "audio/ogg")
        see("کل صدا تبدیل می‌شود")
        device.pressBack()
        see("آمادهٔ شروع")
        tapIcon("گزینه‌ها")
        tap("تغییر نام")
        write(0, "جلسهٔ فروش")
        tap("ذخیره")
        see("جلسهٔ فروش")
        tapIcon("جست‌وجو")
        write(0, "خرید")
        see("چیزی پیدا نشد.")
        write(0, "فروش")
        see(By.text("جلسهٔ فروش"))
        device.pressBack()
        tapIcon("گزینه‌ها")
        tap("حذف")
        see("برای همیشه پاک می‌شود")
        tap("حذف")
        see("صدای جلسه را به متن")
    }

    /** Many people set their phone to large letters. Every button must still be there; the pictures show the rest. */
    @Test fun largeLettersFit() {
        shell("settings put system font_scale 1.5")
        try {
            open()
            see("صدای جلسه را به متن")
            shot("1-welcome")
            share("voice.ogg", "audio/ogg")
            see("کل صدا تبدیل می‌شود")
            shot("2-setup")
            scrollTo(By.text("۱۰"))
            shot("3-speakers")
            begin()
            see(By.desc("گزینه‌های این سطر"), LONG_WORK).click()
            shot("4-line")
            scrollTo(By.text("تصمیم")).click()
            tap("صورت‌جلسه")
            see("موضوع جلسه")
            shot("5-form")
            scrollTo(By.text("خروجی Word و PDF")).click()
            see("با چه قالبی؟")
            shot("6-export")
            tap("PDF")
            see("ذخیره در گوشی")
            device.pressBack()
            device.pressBack()
            see("صورت‌جلسه دارد")
            shot("7-home")
            tapIcon("تنظیمات")
            see("ظاهر")
            shot("8-settings")
        } finally {
            shell("settings put system font_scale 1.0")
        }
    }

    /** What was chosen for a recording is still there when the work starts another day. */
    @Test fun choicesAreKept() {
        share("voice.ogg", "audio/ogg")
        see("کل صدا تبدیل می‌شود")
        write(0, "جلسهٔ فردا")
        scrollTo(By.text("۳")).click()
        device.pressBack()
        see("آمادهٔ شروع")
        shell("am force-stop $APP")
        open()
        tap("جلسهٔ فردا")
        see("کل صدا تبدیل می‌شود")
        assertTrue(scrollTo(By.text("۳")).let { chip -> generateSequence(chip) { it.parent }.take(3).any { it.isSelected || it.isChecked } })
    }

    @Test fun settingsAreKept() {
        open()
        tapIcon("تنظیمات")
        tap("تیره")
        shot("1-dark")
        tap("وارد کردن کلید")
        shot("2-key")
        tap("انصراف")
        scrollTo(By.text("سازنده‌های قطعه‌ها")).click()
        tap("sherpa-onnx")
        see("Apache License")
        tap("بستن")
        shell("am force-stop $APP")
        open()
        shot("3-still-dark")
    }

    @Test fun theSystemsFilePickerWorks() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "picked-${System.currentTimeMillis()}.m4a")
            put(MediaStore.Downloads.MIME_TYPE, "audio/mp4")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
        context.assets.open("talk.m4a").use { input -> context.contentResolver.openOutputStream(uri)!!.use { input.copyTo(it) } }
        open()
        tap("انتخاب فایل")
        val picked = By.textStartsWith("picked-")
        if (find(picked, 5) == null) { // not among the recent files
            tapIcon("Show roots")
            tap("Downloads")
        }
        shot("1-picker")
        see(picked).click()
        see("آماده‌سازی")
        see("کل صدا تبدیل می‌شود")
        // The permission to read the file must outlive the app.
        shell("am force-stop $APP")
        open()
        tap("آمادهٔ شروع")
        see("کل صدا تبدیل می‌شود")
        assertFalse(device.hasObject(By.textContains("نمی‌تواند این فایل را پخش کند")))
    }
}
