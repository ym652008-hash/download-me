# Download me

تطبيق أندرويد لتحميل الفيديو والصوت من يوتيوب وغيرها من المواقع، بواجهة عربية أولاً.

An Android video/audio downloader with an Arabic-first interface.

## المميزات / Features

- الصق لينك أو شارك لينك من أي تطبيق (يوتيوب، فيسبوك، تيك توك، المتصفح).
- التطبيق بيسأل قبل ما يحمّل: «تحب تحمّل الفيديو ده؟» مع الصورة والعنوان.
- اختيار الجودة: أعلى جودة، كل ارتفاع متاح (الفيديو بيتدمج مع الصوت في ملف MP4)، أو صوت فقط M4A / MP3.
- قائمة تحميلات بحالة مباشرة، سرعة، إلغاء، وإعادة محاولة، وبتفضل موجودة بعد إغلاق التطبيق.
- اختيار مجلد التحميل من ملفات الجهاز.
- بدون إعلانات، بدون تحليلات، بدون تتبع.
- عربي أولاً مع تبديل للإنجليزي، واتجاه RTL مضبوط.
- من تصميم يوسف محمود.

## المحرك / Engine

مبني على [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (yt-dlp + Python + ffmpeg) — نفس المحرك اللي بيستخدمه Seal.
عشان المواقع بتتغير، فيه زر «حدّث المحرك» في الإعدادات بيجيب آخر إصدار yt-dlp.

## التحميل / Download

الملف الجاهز موجود في صفحة الإصدارات:
<https://github.com/ym652008-hash/download-me/releases>

## ملاحظة

التطبيق مش على Google Play، وبيتثبّت من ملف APK. الأذونات المستخدمة: إنترنت، حالة الشبكة، إشعارات، وخدمة تحميل في الخلفية — مفيش أي إذن تاني.

## القواعد عن بعد / Remote rules

التطبيق بيقرأ قواعد التحميل من `config/download-me-config.json` في كل مرة يفتح، ولو النت قطع بيكمل بآخر نسخة صحيحة محفوظة عنده.
The app reads its download rules from `config/download-me-config.json` at every launch and falls back to the last good saved copy.

- عدّل الملف واعمل commit، والتطبيق هياخد التعديل من غير تحديث APK.
- أي ملف غلط أو حقل خارج المدى بيترمي بالكامل، والتطبيق بيكمل بالقواعد القديمة.
- A malformed or out-of-range file is rejected whole; the app keeps its previous rules.

| الحقل / Field | المعنى / Meaning |
| --- | --- |
| `extractor_args` | وسائط yt-dlp لاستخراج الموقع، زي `youtube:player_client=default,web_safari` |
| `extra_args` | أي وسائط إضافية لـ yt-dlp، كل واحدة بتبدأ بـ `--` |
| `best_selector` / `video_suffix` / `audio_m4a_selector` / `audio_mp3_selector` | اختيار الجودات |
| `merge_format`, `audio_quality` | صيغة الدمج وجودة الصوت |
| `concurrent_fragments`, `retries`, `socket_timeout` | سرعة التحميل وإعادة المحاولة والمهلة |
| `min_ytdlp`, `engine_check_hours` | أقل إصدار للمحرك، والتطبيق بيحدّثه تلقائيًا |
| `kill_switch`, `kill_message` | إيقاف التحميل برسالة لو حصل عطل كبير |

الحاجات اللي لسه محتاجة APK جديد: أي تعديل في كود التطبيق نفسه، أو تحديث محرك محتاج Python أو مكتبة أحدث، أو تغيير في شكل بيانات yt-dlp، أو ميزة جديدة.
What still needs a new APK: app code changes, an engine update needing a newer Python or library, a change in yt-dlp's data shape, or a new feature.
