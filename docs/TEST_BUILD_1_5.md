# dosos73 1.5.0 · universal test build

Based on 1.4.0 (b329755). Android 10 and newer, version code 24. The APK is signed with the existing release certificate. The immutable candidate name and digest are recorded in `tools/signed-candidate.json`.

| Feature | Behavior |
| --- | --- |
| Clip export | Select a time range in media format review or open Export a clip in the local player. Direct MP4 can seek through verified byte ranges with a strong ETag. Other supported formats can be trimmed from a complete local copy. Stream-copy video can start at a nearby keyframe. |
| Space preview | The review screen estimates staging space at the selected quality and shows internal free space. Unknown source sizes are labelled. Custom document-provider quotas can differ. |
| Automatic filing | Set an exact domain or a file extension in Settings. A domain rule takes precedence. A rule can set a document-tree folder and a library collection. |
| Captions | Select a language offered by the extractor. A local SRT is saved with the video. The local player can display it from a permitted local URI. |
| Quiet transfers | Limit the active direct download to an aggregate 256 KiB/s for up to 30 minutes through its notification. Tap again to restore speed. |
| Batch review | Preview known bytes, unknown sizes and previous downloads, select missing items and adjust individual choices before enqueueing. |
| Recovery and integrity | Retry failed direct tasks with a replacement URL. A retained prefix requires matching resource identity, strong ETag and exact byte range. Prior ambiguous 1.4.0 checkpoints restart from zero. When a GitHub release candidate supplies a SHA-256 digest, verify original bytes before clipping or saving. |
| Diagnostics | A failed task can display and share a short report of app version, Android API, ABI, stage and error code. The user previews the report before sharing. |

The pinned universal runtime is stored in this checkout. The assembler verifies its digest and member hashes. Signed acceptance takes a tag, asset and SHA-256 as inputs. An APK test report is specific to its digest. The companion release folder contains the SBOM, signature, native alignment and device evidence.

The emulator runs do not measure physical ARM64 battery life or test a Samsung back-tap gesture. The signed download fixtures exercise public MP4/MP3 files. Live YouTube availability depends on the source and network.
