#!/usr/bin/env bash
# MixxDeck manual build (no Gradle): aapt2 -> javac -> d8 -> zipalign -> apksigner
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD"
TOOLS="${TOOLS:-$HOME/workspace/tools}"
export JAVA_HOME="$TOOLS/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$TOOLS/android-sdk/build-tools/android-14"
ANDROID_JAR="$TOOLS/android-sdk/platforms/android-34/android.jar"
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/mixxdeck-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml --java "$OUT/gen" "$OUT/res.zip"

find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

"$BT/d8" --lib "$ANDROID_JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

cd "$OUT"
cp mixxdeck-unsigned.apk mixxdeck-with-dex.apk
zip -q -j mixxdeck-with-dex.apk dex/classes.dex
"$BT/zipalign" -f 4 mixxdeck-with-dex.apk mixxdeck-aligned.apk

KS="$ROOT/debug.keystore"
if [ ! -f "$KS" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass android \
    -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=MixxDeck Debug,O=MixxDeck,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out mixxdeck-0.1.18.apk mixxdeck-aligned.apk
"$BT/apksigner" verify --verbose mixxdeck-0.1.18.apk | head -3 || true
"$BT/aapt2" dump badging mixxdeck-0.1.18.apk | head -4 || true
ls -l mixxdeck-0.1.18.apk
sha256sum mixxdeck-0.1.18.apk
