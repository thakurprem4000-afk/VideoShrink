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

Pure Java + Android framework — no Kotlin. Transcoding is done with
`MediaExtractor` → `MediaCodec` (decoder → encoder input Surface) →
`MediaMuxer`. Audio is passed through for AAC/MP3. AdMob
(play-services-ads 23.6.0) and Play Billing (billingclient 7.1.1) come in
as AARs in `libs/` (see `libs/kept.txt` for the full resolved tree).

## Build

**v1.2 uses the manual toolchain** (`./build.sh` — aapt2/javac/d8/
zipalign/apksigner). Gradle does NOT work in this sandbox: the Gradle
daemon protocol needs Java-to-Java loopback TCP, which the sandbox blocks
for Java processes (the daemon starts, the client connects, the connection
is reset before any message arrives). So the ads/billing AARs are resolved
by hand (`libs/*.aar|*.jar`), their `res/` compiled with aapt2, their
manifest entries hand-merged into `AndroidManifest.xml`, and everything
dexed with d8. The APK is multi-dex (`classes.dex` + `classes2.dex` —
method count exceeds 64K), which API 26+ loads natively.

> Note: `libs/` (the AAR/JAR binaries) is not in this repo — fetch
> play-services-ads 23.6.0 + billingclient 7.1.1 and their transitive
> dependencies from Google Maven into `libs/` before building; the exact
> resolved list is in `libs/kept.txt`.

```bash
./build.sh
```

Requirements:

- Android SDK build-tools 34.0.0 + platform android-34
  (`~/workspace/android-sdk`)
- JDK 17 (`~/workspace/jdk17`)
- The existing debug keystore at `~/workspace/voice-changer-app/debug.keystore`
  (reused so updates install without uninstall)

`build.sh` writes the signed APK to
`~/workspace/your_files/video-shrink-app/videoshrink.apk`.

(`build-gradle.sh` is kept for reference but cannot run here — see above.
On a normal machine with Gradle working, it would build the same v1.2.)

## Monetization (v1.2)

- **AdMob ads**: banner at the bottom + interstitial after a successful
  compression. The code currently uses **Google's TEST ad unit IDs** —
  replace them with real IDs from an AdMob account before publishing
  (`ADMOB_APP_ID`, `BANNER_AD_UNIT_ID`, `INTERSTITIAL_AD_UNIT_ID` in
  `MainActivity.java` and the `APPLICATION_ID` meta-data in
  `AndroidManifest.xml`).
- **Ad-Free subscription — ₹10/month**: Google Play Billing product
  `adfree_monthly` (type SUBS). Subscribers see no banner/interstitial and
  get an "AD-FREE ✓" label. The product must be created in Play Console
  first — until then the app hides the subscribe button and shows
  "Ad-free jald aayega".

## Version

- v1.0 — first release (compress, 3 qualities, generic share)
- v1.1 — "Made by Prem Singh" credit + direct share to WhatsApp/Instagram
- v1.2 — AdMob banner + interstitial, ₹10/month ad-free subscription (manual AAR build)
