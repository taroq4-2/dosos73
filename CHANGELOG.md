# سجل التغييرات · Changelog

## Unreleased

Prepared and measured on the 1.4.0 base as "1.4.1", which was never released. Merged onto 1.5.6; the version stays 1.5.6 until the next release is numbered.

- Media downloads start from the analysis' `info.json` (app-private, 30 minutes) instead of extracting the page again. Emulator, 1.4.0 base, yt-dlp 2026.10.21, 2 runs each: first progress after 8.7 s before, 1.2 s after.
- The pinned yt-dlp is expanded once and Python keeps its bytecode in a private cache. Engine start plus import on the emulator: about 0.78 s before, 0.20 s after. Uses about 16 MB more app storage.
- The runtime is prepared in the background after the first launch following an install or update.
- yt-dlp 2026.11.23 (`SHA2-256SUMS` signature verified), EJS 0.8.0. The SBOM generator and the OSV lookup scope name this version.
- Gradle 9.9.2, AGP 9.5.2, Kotlin 2.4.21 and build-tools 36.0.0, which fixes GHSA-r937-wjx7-w2jp. The 2.0.21 exception that expires on 2 December 2026 is removed.
- `-PtargetAbi` and `assemble_universal.py --abi` accept several ABIs. The released package layout is unchanged.

## 1.5.6 · Build 30

- إصلاح حفظ ترجمات SRT في التنزيلات على Android 11.

- واجهة عربية وإنجليزية محدّثة، وودجت كامل ومصغّر.
- تنزيل MP3، واستئناف بعد انقطاع الشبكة، ومراجعة الدفعات والإعدادات المحفوظة.
- تشغيل محلي في الخلفية، ومؤقت نوم، وحفظ موضع التشغيل، وتحويل فيديو إلى MP3 دون اتصال.
- مكتبة بمرشحات محفوظة وتحديد متعدد، وفتح إعدادات RegiStar مباشرة على أجهزة Samsung المدعومة.
- One signed universal APK for Android 10 and later, with verified downloads and strict Android 16 16 KiB compatibility.

[تفاصيل الإصدار وفحوصه · Full release notes and verification](docs/RELEASE_1_5_6.md)
