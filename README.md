<div dir="rtl">

# اپ صورت جلسه

صدای جلسه را به **متن فارسی** و **صورت‌جلسهٔ رسمی** تبدیل می‌کند؛ روی خود گوشی و بدون اینترنت. رایگان است، تبلیغ ندارد و ثبت‌نام نمی‌خواهد.

### [⬇️ دانلود برای اندروید](https://github.com/bahmanpardazco-cmd/matnyar/releases/latest/download/soorat-jalase.apk)

اندروید ۷ به بالا، حدود SIZE مگابایت (مدل‌های گفتار داخل خود اپ است).

SHOTS

## چه کارهایی می‌کند

- **ضبط جلسه** با خود اپ، یا گرفتن فایل صدا و ویدیو از حافظهٔ گوشی و از پیام‌رسان‌ها با دکمهٔ اشتراک‌گذاری
- **تبدیل کل صدا یا فقط یک بخش** از آن
- **جدا کردن گوینده‌ها**: حرف هر نفر در سطر خودش با زمان؛ می‌شود برای هر نفر نام گذاشت
- **گوش دادن همراه متن**: با زدن روی هر سطر، همان‌جای صدا پخش می‌شود
- **اصلاح کلمه‌ها** در یک جا یا در همهٔ متن، و به خاطر سپردن آن برای جلسه‌های بعد
- **فرم رسمی صورت‌جلسه** با تصمیم‌ها، کارها، مسئول، مهلت و جای امضا؛ دستی یا با هوش مصنوعی
- **خروجی Word، PDF و متن ساده**
- **کار در پس‌زمینه**: می‌شود از اپ بیرون رفت؛ کار نیمه‌تمام هم از همان‌جا ادامه پیدا می‌کند
- **بایگانی و جست‌وجو** در همهٔ جلسه‌ها

## نصب

۱. روی لینک دانلود بالا بزنید و فایل `soorat-jalase.apk` را باز کنید.

۲. گوشی می‌پرسد که مرورگر اجازهٔ نصب برنامه دارد یا نه؛ اجازه بدهید و برگردید.

۳. شاید Play Protect هشدار بدهد، چون اپ از فروشگاه نیامده است. اگر فایل را از همین صفحه گرفته‌اید، «نصب» را بزنید.

نسخه‌های بعدی روی همین نسخه نصب می‌شوند و جلسه‌ها می‌مانند. اپ روزی یک بار نگاه می‌کند که نسخهٔ تازه آمده است یا نه؛ این را می‌شود در تنظیمات خاموش کرد.

## سه روش تبدیل

| روش | اینترنت | صدا کجا می‌رود |
| --- | --- | --- |
| **روی همین گوشی** (پیش‌فرض) | لازم نیست | هیچ‌جا |
| **آنلاین با Groq** | لازم است، با کلید رایگان خودتان | سرور Groq |
| **گفتار خود گوشی** (آزمایشی، اندروید ۱۳ به بالا) | بسته به گوشی | سرویس گفتار گوشی، معمولاً گوگل |

نوشتن صورت‌جلسه با هوش مصنوعی هم از Groq استفاده می‌کند و فقط **متن** گفت‌وگو را می‌فرستد، نه صدا را.

## چقدر دقیق است؟

متن خودکار بی‌غلط نیست و باید خوانده شود.

- **متن:** روش «روی همین گوشی» را با ۹۰۰ تکه صدای کوتاه از دو مجموعهٔ آزمون عمومی فارسی سنجیدیم. از هر ۱۰۰ کلمه ۱۷ تا ۱۹ کلمه با متن مرجع فرق داشت؛ بخشی از آن فقط تفاوت املا و فاصله است. صدای جلسهٔ واقعی معمولاً سخت‌تر است و غلط بیشتری دارد.
- **گوینده‌ها:** در ۴۰ ضبط واقعی (جلسه، تلفن و ویدیو)، تعداد گوینده‌ها در حدود سه‌چهارم آن‌ها درست پیدا شد. اگر تعداد را می‌دانید، خودتان انتخاب کنید.

برای نتیجهٔ بهتر گوشی را وسط میز و نزدیک گوینده‌ها بگذارید. صدای شلوغ و حرف زدن هم‌زمان نتیجه را بدتر می‌کند.

## حریم خصوصی

- صدا، متن و صورت‌جلسه فقط روی گوشی خودتان نگه داشته می‌شود؛ با پاک کردن اپ هم از بین می‌رود.
- اپ حساب کاربری، تبلیغ و آمارگیری ندارد.
- کلید Groq رمزشده روی گوشی می‌ماند.
- پیش از ضبط به حاضران خبر بدهید.

</div>

---

## For developers

Kotlin, Jetpack Compose and Material 3; speech recognition and speaker separation run on the phone with [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx).

| Folder | What it holds |
| --- | --- |
| `app/…/audio` | decoding, resampling, playing |
| `app/…/speech` | the engines, the models, telling speakers apart |
| `app/…/text` | joining words into lines, corrections, Persian writing rules |
| `app/…/minutes` | the form, the language model, Word and PDF |
| `app/…/work` | background work and recording |
| `app/…/data` | meetings on disk, settings |
| `app/…/ui` | the screens |
| `e2e` | a second app that uses the finished one like a person would, on an emulator |

```bash
bash scripts/fetch-deps.sh                 # the library, the models and the font; about 500 MB, once
gradle :app:testReleaseUnitTest            # tests of the parts
gradle :app:assembleRelease                # app/build/outputs/apk/release
```

Every push runs the unit tests and uses the app on emulated phones with Android 7 and 15. A push to `main` then publishes a release with the notes in [NEWS.md](NEWS.md); a push to `beta` publishes a pre-release.

### Made with

| Part | Licence |
| --- | --- |
| [Shenava Koochik v1.0](https://huggingface.co/Reza2kn/Shenava-Koochik-v1.0-sherpa-onnx), Persian speech recognition by Reza2kn, quantized to 8 bits here | Apache-2.0 |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | Apache-2.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | MIT |
| [pyannote segmentation 3.0](https://huggingface.co/pyannote/segmentation-3.0) | MIT |
| [WeSpeaker CAM++](https://github.com/wenet-e2e/wespeaker), trained on VoxCeleb | CC BY 4.0 |
| [Vazirmatn](https://github.com/rastikerdar/vazirmatn) by Saber Rastikerdar | OFL 1.1 |
