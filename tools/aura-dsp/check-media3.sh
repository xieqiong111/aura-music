#!/bin/sh
set -eu
BASE="$(CDPATH='' cd -- "$(dirname -- "$0")/../.." && pwd)"
: "${ANDROID_HOME:?use project Android SDK}"
CACHE="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
AAR="${MEDIA3_AAR:-$(find "$CACHE/androidx.media3/media3-common/1.11.1" -name '*.aar' -print | head -1)}"
GUAVA="${GUAVA_JAR:-$(find "$CACHE/com.google.guava/guava" -name '*-android.jar' -print | head -1)}"
AJ="${ANDROID_JAR:-$(find "$ANDROID_HOME/platforms" -name android.jar -print | sort | tail -1)}"
TMP="$(mktemp -d)"; trap 'rm -r "$TMP"' EXIT
[ -f "$AAR" ] && [ -f "$AJ" ] && [ -f "$GUAVA" ] || { echo 'Current project deps required. Build APK first.' >&2; exit 1; }
unzip -p "$AAR" classes.jar > "$TMP/media3.jar"
CP="$TMP:$TMP/media3.jar:$AJ:$GUAVA"
javac --release 17 -d "$TMP" -cp "$CP" "$BASE"/app/src/main/java/tv/prism/audio/dsp/*.java "$BASE/tools/aura-dsp/Media3AdapterCheck.java"
java -cp "$CP" tv.prism.audio.dsp.Media3AdapterCheck
