# dosos73 1.5.6 verification

The signed universal APK is **58,661,268 bytes**. Package SHA-256 is `73f63744b7d6daeffcdce12cde68a69174cb7e111991ab5742a2c4fbc5483468`.

| Check | Outcome |
|---|---|
| Android 10 through 16 | Passed install, launch and byte-verified direct MP4 download. Includes Android 12L. Native conversion passed on strict Android 16 with 16 KiB pages and on Android 10 x86. |
| Galaxy S23 Ultra | Confirmed update, RegiStar launch, copied-link review and byte-verified download. Back tap and TalkBack were checked on the handset. |
| Media | Verified a public YouTube MP3, offline playback and MP3 conversion, background playback, sleep timer and bookmark behavior. |
| Recovery | Recovered a transfer after network loss. With about 26.9 MB staging space, showed a storage error without publishing an incomplete file. Successfully downloaded after freeing space. |
| Widget and UI | Tested full and compact widgets, Arabic RTL, rotation and large text. |
| Android 11 captions | Regression test covers publishing a media file with its SRT in default storage. |
| Tools | 204 unit tests, 64 tooling tests and 208 Android tests passed. The initial Android 15 run skipped 11 opt-in cases. Follow-up verification covered Android 11 media and UI paths. Release Lint recorded 0 errors, 102 warnings and 1 hint. |

Runtime coverage includes ARM64, x86 and x86_64. ARM32 checks covered the packaged libraries. Short idle measurements were recorded on the phone while plugged in. The longer unplugged measurement had not returned when the release was prepared.

[Release notes](docs/RELEASE_1_5_6.md) · [Published checksum](https://github.com/taroq4-2/dosos73/releases/download/v1.5.6/SHA256SUMS.txt)
