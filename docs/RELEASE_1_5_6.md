# dosos73 1.5.6

[تنزيل APK الموحّد](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/dosos73.apk) ·
[الموقع الرسمي](https://taroq4-2.github.io/dosos73/) ·
[Download for Android](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/dosos73.apk)

## العربية

يحفظ هذا الإصدار ملفات الترجمة SRT بجانب الفيديو على Android 11 باستخدام مجلد التنزيلات الافتراضي.

حزمة موقّعة واحدة بحجم **58.66 ميغابايت** لأجهزة **Android 10 فأحدث**، وتضم ARM64 وARM32 وx86 وx86_64. يمكنك الترقية من إصدار موقّع بالمفتاح نفسه مع الاحتفاظ بملفاتك.

- واجهة عربية وإنجليزية أُعيد ترتيبها لتسهيل اللصق ومراجعة الجودة والصيغة والحجم ومكان الحفظ.
- تنزيل فيديو وصوت **MP3** وملفات مباشرة، مع استئناف عند عودة الشبكة وطابور يدعم ترتيب المهام.
- تنبيه عند تكرار التنزيل، وإعدادات محفوظة للصيغة والجودة والمجلد، ومراجعة الدفعات.
- مكتبة بمرشحات محفوظة، وتحديد متعدد للمشاركة والمجموعات، وأدوات لقص الوسائط والترجمات التي يتيحها المصدر.
- تشغيل محلي في الخلفية دون اتصال، وتحويل فيديو محفوظ إلى MP3، مع مؤقت نوم وحفظ اختياري لموضع التشغيل.
- ودجت كامل ومصغّر، واختصار للرابط المنسوخ. على هواتف Galaxy التي تدعم النقر الخلفي، يفتح زر الإعداد وحدة RegiStar المثبّتة لربط الإيماءة.

## English

This release fixes saving SRT captions alongside video in the default downloads folder on Android 11.

One signed **58.66 MB** APK for **Android 10 and later**, covering ARM64, ARM32, x86 and x86_64. It can update an installation signed with the same key and retain your files.

- A redesigned Arabic and English workspace puts Paste, format, quality, size and destination together.
- Download video, **MP3 audio** and direct files, with queue ordering and recovery after a connection drop.
- Review batches, reuse named download presets and see a warning when a matching download is already available.
- Organize files with saved filters, groups and multi-select sharing. Export clips and use captions when the source offers them.
- Play local media in the background and convert video to MP3 offline. Set a sleep timer or opt in to saving playback positions.
- Use the full or compact widget and the copied-link shortcut. On supported Galaxy phones, open installed RegiStar from the app to assign back tap.

## التحقق · Verification

The release line was exercised on Android 10–16, including 12L and strict 16 KiB on Android 16, and upgraded on a Galaxy S23 Ultra. Checks included byte-identical direct downloads, a public YouTube audio sample, offline playback and conversion, storage exhaustion and recovery, and the widget. Three architectures were exercised at runtime. ARM32 libraries were inspected in the package.

The automated checks recorded 204 unit tests, 64 tooling tests and 208 Android cases passed. Eleven opt-in cases were skipped in the Android suite. The CycloneDX SBOM identifies the published APK, and the attached native source archive accompanies the bundled runtime.

[SHA-256](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/SHA256SUMS.txt) ·
[SBOM](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/SBOM.cdx.json) ·
[Native sources and notices](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/dosos73-native-sources.zip)
