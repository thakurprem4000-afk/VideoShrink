#!/bin/bash
# VideoShrink v1.1 APK build — manual toolchain (aapt2/javac/d8/zipalign/apksigner)
# package com.prem.videoshrink, versionCode 2, versionName 1.1
# Pure Java + Android framework only (MediaCodec + MediaMuxer, no libs, no Gradle)
set -e
BT="$HOME/workspace/android-sdk/build-tools/34.0.0"
PLAT="$HOME/workspace/android-sdk/platforms/android-34/android.jar"
PROJ="$HOME/workspace/video-shrink-app/app/src/main"
WORK="/tmp/videoshrink-build"
OUT="$HOME/workspace/your_files/video-shrink-app/videoshrink.apk"
KS="$HOME/workspace/voice-changer-app/debug.keystore"

rm -rf "$WORK"
mkdir -p "$WORK/gen" "$WORK/classes" "$WORK/dexout" "$(dirname "$OUT")"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$PROJ/res" -o "$WORK/compiled_res.zip"

echo "== aapt2 link (versionCode 2 / 1.1) =="
"$BT/aapt2" link -o "$WORK/app-unsigned.apk" \
  --manifest "$PROJ/AndroidManifest.xml" \
  -I "$PLAT" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 2 --version-name "1.1" \
  --java "$WORK/gen" \
  "$WORK/compiled_res.zip"

echo "== javac =="
find "$PROJ/java" "$WORK/gen" -name "*.java" > "$WORK/sources.txt"
cat "$WORK/sources.txt"
javac -source 8 -target 8 -nowarn -classpath "$PLAT" -d "$WORK/classes" @"$WORK/sources.txt"

echo "== d8 =="
"$BT/d8" --min-api 26 --lib "$PLAT" --output "$WORK/dexout" $(find "$WORK/classes" -name "*.class")
ls -la "$WORK/dexout/classes.dex"

echo "== add classes.dex to APK =="
cp "$WORK/dexout/classes.dex" "$WORK/classes.dex"
cd "$WORK"
zip -q app-unsigned.apk classes.dex
unzip -l app-unsigned.apk | grep -E "classes.dex"

echo "== zipalign =="
"$BT/zipalign" -f 4 "$WORK/app-unsigned.apk" "$WORK/app-aligned.apk"

echo "== apksigner sign (existing keystore, reuse) =="
"$BT/apksigner" sign \
  --ks "$KS" --ks-type JKS --ks-pass pass:android \
  --ks-key-alias androiddebugkey --key-pass pass:android \
  --out "$OUT" "$WORK/app-aligned.apk"

echo "== verify =="
"$BT/apksigner" verify "$OUT" && echo "SIGNATURE OK"
"$BT/aapt" dump badging "$OUT" | grep -E "^package|launchable-activity|application-label|uses-permission"
ls -la "$OUT"
echo "BUILD COMPLETE"
