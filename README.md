# dosos73

**Video, MP3 and file downloads for Android, in Arabic and English.**

[Download the signed APK](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/dosos73.apk) · [Official site](https://taroq4-2.github.io/dosos73/en.html) · [العربية](README-ar.md) · [Release notes](docs/RELEASE_1_5_6.md)

**Version 1.5.6 · 58.66 MB · Android 10 and later · One APK for ARM64, ARM32, x86 and x86_64**

<p align="center">
  <img src="docs/assets/v1.5.6/home-en.webp" alt="dosos73 home screen in English" width="29%">
  <img src="docs/assets/v1.5.6/home-ar.webp" alt="dosos73 home screen in Arabic" width="29%">
  <img src="docs/assets/v1.5.6/files-ar.webp" alt="Downloaded files in the Arabic library" width="29%">
</p>

## From link to file

- **Review what the source offers.** Paste or share a link. Choose video or audio, format, quality and destination. The same workflow handles direct files and supported GitHub and F-Droid links.
- **Keep downloads organized.** Reorder jobs, pause and resume, recover from network interruptions, review batches and reuse saved presets. A matching earlier download can be opened from the review.
- **Manage the library.** Search, save filters, group files and share a selection. Export clips and use captions when the source supports them.
- **Play and convert offline.** Local audio can keep playing in the background. Convert video to MP3 on your phone, set a sleep timer or opt in to remembering playback positions.
- **Start from the home screen.** Use the widget or copied-link shortcut to open the review. For supported Samsung back tap, configure RegiStar from Quick Download settings. [Quick Download guide](docs/QUICK_DOWNLOAD.md)

## Install and verify

Open the APK on Android. If Android prompts you, allow installation from your browser or file manager. Updates signed with the same key preserve your app data and files.

[Release assets](https://github.com/taroq4-2/dosos73/releases/tag/v1.5.6) · [SHA-256](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/SHA256SUMS.txt) · [CycloneDX SBOM](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/SBOM.cdx.json) · [Native sources](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/dosos73-native-sources.zip)

The signed build passed download and file checks on Android 10–16, including Android 12L and strict 16 KiB on Android 16. It was also upgraded and exercised on a Galaxy S23 Ultra. [Verification and changes](docs/RELEASE_1_5_6.md)

## Build and contribute

Use JDK 17 or 21 and Android SDK 36. Run `./gradlew testDebugUnitTest lintRelease assembleRelease` or `gradlew.bat` on Windows. The universal APK adds the bundled media runtime through the [packaging workflow](docs/COMPACT_ENGINE.md).

dosos73 has no ads or accounts and collects no usage analytics. Download only material you have permission to save. The first-party source is licensed under GPL-3.0-or-later.

[Privacy](PRIVACY.md) · [License](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)
