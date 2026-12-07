# VideoShrink

Made by Prem Singh

PureStatus-style video compressor for Android — shrink a video's size without
visibly losing quality.

## Features

- Pick any video from the phone (Storage Access Framework)
- Compress to **H.265 (HEVC)**, with automatic fallback to H.264 when the
  device has no HEVC encoder
- 3 quality levels: **High** (~50% of source bitrate), **Medium** (~35%),
  **Small** (~22%) — High looks the same, file is about half the size
- Optional downscale: 4K video can be reduced to 1080p
- **On-device only — no upload.** The video never leaves the phone.
- Output saved to **Movies/VideoShrink** as `<name>_small.mp4`
- After conversion, share directly to **WhatsApp** or **Instagram**
  (falls back to the generic share sheet if the app is not installed)
- Shows size before/after and % saved

## How it works

Pure Java + Android framework only — no external libraries, no Gradle,
no Kotlin. Transcoding is done with `MediaExtractor` → `MediaCodec`
(decoder → encoder input Surface) → `MediaMuxer`. Audio is passed through
for AAC/MP3.

## Build

Manual aapt2/javac/d8 toolchain (no Android Studio needed):

```bash
./build.sh
```

Requirements:

- Android SDK build-tools 34.0.0 + platform android-34
  (`~/workspace/android-sdk`)
- JDK 21
- The existing debug keystore at `~/workspace/voice-changer-app/debug.keystore`
  (reused so updates install without uninstall)

`build.sh` runs: `aapt2 compile` → `aapt2 link` → `javac -source 8 -target 8`
→ `d8` → `zipalign` → `apksigner sign` → `apksigner verify`, and writes the
signed APK to `~/workspace/your_files/video-shrink-app/videoshrink.apk`.

## Version

- v1.0 — first release (compress, 3 qualities, generic share)
- v1.1 — "Made by Prem Singh" credit + direct share to WhatsApp/Instagram
