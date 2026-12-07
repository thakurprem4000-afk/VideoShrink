#!/bin/bash
# VideoShrink v1.2 APK build — MANUAL AAR toolchain (aapt2/javac/d8/zipalign/apksigner)
# package com.prem.videoshrink, versionCode 3, versionName 1.2
# Pure Java + AdMob (play-services-ads 23.6.0) + Play Billing (billingclient 7.1.1).
#
# WHY MANUAL: Gradle does NOT work in this sandbox — the Gradle daemon protocol
# needs Java-to-Java loopback TCP, which the sandbox blocks for Java processes
# ("Other TCP connections is turned off", other_tcp: Deny). The daemon starts,
# the client connects, and the connection is reset before any message arrives.
# So dependencies are resolved by hand: libs/*.aar|*.jar (see libs/kept.txt),
# AAR res/ compiled with aapt2, manifests hand-merged into AndroidManifest.xml,
# classes.jar + jars dexed with d8. Same keystore as v1.0/v1.1, so updates install.
set -e
BT="$HOME/workspace/android-sdk/build-tools/34.0.0"
PLAT="$HOME/workspace/android-sdk/platforms/android-34/android.jar"
JAVAC="$HOME/workspace/jdk17/bin/javac"
PROJ="$HOME/workspace/video-shrink-app"
LIBS="$PROJ/libs"
WORK="/tmp/videoshrink-build"
OUT="$HOME/workspace/your_files/video-shrink-app/videoshrink.apk"
KS="$HOME/workspace/voice-changer-app/debug.keystore"

rm -rf "$WORK"
mkdir -p "$WORK/gen" "$WORK/classes" "$WORK/dexout" "$WORK/compiled" "$WORK/aar" "$(dirname "$OUT")"

echo "== extract AARs =="
for aar in "$LIBS"/*.aar; do
  name=$(basename "$aar" .aar)
  mkdir -p "$WORK/aar/$name"
  unzip -o -q "$aar" -d "$WORK/aar/$name"
done
ls "$WORK/aar" | wc -l

echo "== aapt2 compile (app res + each AAR res) =="
"$BT/aapt2" compile --dir "$PROJ/app/src/main/res" -o "$WORK/compiled/app.zip"
for d in "$WORK"/aar/*/; do
  name=$(basename "$d")
  if [ -d "$d/res" ]; then
    "$BT/aapt2" compile --dir "$d/res" -o "$WORK/compiled/$name.zip"
  fi
done
ls "$WORK/compiled" | wc -l

echo "== aapt2 link (versionCode 3 / 1.2) =="
# --extra-packages: generate R.java for every library package whose code
# references its own R class (aapt2 links all res into the app package, so
# without this the library R classes would not exist in the dex).
EXTRA_PKGS="androidx.privacysandbox.ads.adservices:androidx.privacysandbox.ads.adservices.java:androidx.annotation.experimental:com.android.billingclient:androidx.browser:androidx.coordinatorlayout:androidx.core:androidx.core.ktx:androidx.lifecycle.runtime:androidx.lifecycle.viewmodel:com.google.android.gms.ads.impl:com.google.android.gms.ads:com.google.android.gms.base:com.google.android.gms.common:androidx.savedstate:androidx.startup:androidx.webkit:androidx.work"
"$BT/aapt2" link -o "$WORK/app-unsigned.apk" \
  --manifest "$PROJ/app/src/main/AndroidManifest.xml" \
  -I "$PLAT" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 3 --version-name "1.2" \
  --java "$WORK/gen" \
  --extra-packages "$EXTRA_PKGS" \
  --auto-add-overlay \
  "$WORK"/compiled/*.zip
echo "-- R.java files generated: $(find "$WORK/gen" -name 'R.java' | wc -l)"

echo "== javac (JDK 17) =="
CP="$PLAT"
for j in "$WORK"/aar/*/classes.jar "$LIBS"/*.jar; do
  CP="$CP:$j"
done
find "$PROJ/app/src/main/java" "$WORK/gen" -name "*.java" > "$WORK/sources.txt"
wc -l "$WORK/sources.txt"
"$JAVAC" -encoding UTF-8 -source 8 -target 8 -nowarn -classpath "$CP" -d "$WORK/classes" @"$WORK/sources.txt"
echo "-- app classes: $(find "$WORK/classes" -name '*.class' | wc -l)"

echo "== d8 =="
DEX_INPUTS=$(find "$WORK/classes" -name "*.class")
for j in "$WORK"/aar/*/classes.jar "$LIBS"/*.jar; do
  DEX_INPUTS="$DEX_INPUTS $j"
done
# shellcheck disable=SC2086
"$BT/d8" --min-api 26 --lib "$PLAT" --output "$WORK/dexout" $DEX_INPUTS
ls -la "$WORK/dexout/"

echo "== add classes.dex files to APK (multi-dex: method count > 64K) =="
# d8 splits into classes.dex, classes2.dex, ... when the 64K method limit is
# exceeded — ALL of them must go into the APK (API 26+ loads multi-dex natively).
cp "$WORK"/dexout/classes*.dex "$WORK/"
cd "$WORK"
zip -q app-unsigned.apk classes*.dex
unzip -l app-unsigned.apk | grep -E "classes[0-9]*\.dex"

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
