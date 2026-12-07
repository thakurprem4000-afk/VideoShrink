#!/bin/bash
# VideoShrink v1.2 APK build — Gradle (AGP 8.5.2 + Gradle 8.7, JDK 17)
# package com.prem.videoshrink, versionCode 3, versionName 1.2
# Deps: play-services-ads 23.6.0 (Google TEST ids — replace with real AdMob ids),
#       billingclient 7.1.1 (product "adfree_monthly", SUBS, Rs 10/month)
# Signs with the SAME debug keystore as v1.0/v1.1 so updates install without uninstall.
set -e
export JAVA_HOME="$HOME/workspace/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
export GRADLE_OPTS="-Xmx1024m -XX:MaxMetaspaceSize=256m"
GRADLE="$HOME/workspace/gradle/gradle-8.7/bin/gradle"
PROJ="$HOME/workspace/video-shrink-app"
OUT="$HOME/workspace/your_files/video-shrink-app/videoshrink.apk"
BT="$HOME/workspace/android-sdk/build-tools/34.0.0"

cd "$PROJ"
echo "== gradle assembleRelease (JDK: $(java -version 2>&1 | head -1)) =="
"$GRADLE" --gradle-user-home "$HOME/workspace/gradle-home" --no-daemon --max-workers=1 assembleRelease

cp "$PROJ/app/build/outputs/apk/release/app-release.apk" "$OUT"

echo "== verify =="
"$BT/apksigner" verify "$OUT" && echo "SIGNATURE OK"
"$BT/aapt" dump badging "$OUT" | grep -E "^package|launchable-activity|application-label|uses-permission"
ls -la "$OUT"
echo "BUILD COMPLETE"
