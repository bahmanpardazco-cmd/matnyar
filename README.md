# اپ صورت جلسه

اپ اندروید برای تبدیل فایل صوتی فارسی به متن.

- **آفلاین:** مدل Shenava Koochik v1.0 (Apache-2.0) با کتابخانهٔ sherpa-onnx، روی خود گوشی
- **آنلاین:** مدل `whisper-large-v3` در Groq، با کلید رایگان خود کاربر
- **گوگل (آزمایشی):** سرویس گفتار خود گوشی، اندروید ۱۳ به بالا

امکانات: تفکیک گوینده‌ها با زمان و نام (مدل‌های pyannote segmentation 3.0 و WeSpeaker، روی خود گوشی) و اصلاح کلمه‌ها با به‌خاطرسپاری برای دفعه‌های بعد.

پیش از تبدیل می‌شود صدا را پخش و فقط بخشی از آن را انتخاب کرد. ساخت صورت‌جلسه از متن با مدل زبانی Groq (`openai/gpt-oss-120b`) و کلید خود کاربر انجام می‌شود؛ فقط متن فرستاده می‌شود، نه صدا.

بعد از هر Push به `main`، GitHub Actions نسخهٔ تازه را می‌سازد و در بخش Releases منتشر می‌کند. آخرین APK: [soorat-jalase.apk](https://github.com/bahmanpardazco-cmd/matnyar/releases/latest/download/soorat-jalase.apk)
