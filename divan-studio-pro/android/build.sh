#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${STUDIO_KEY:?Set STUDIO_KEY to your keystore}"
: "${STUDIO_PASS:?Set STUDIO_PASS}"
bt="$ANDROID_HOME/build-tools/35.0.0"
jar="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p build
work=$(mktemp -d "$PWD/build/run.XXXXXX")
mkdir -p "$work/classes" "$work/assets"
cp -r www/. "$work/assets"
cp android/offline/* "$work/assets/"
rm -f "$work/assets/engine.js" "$work/assets/core.html" "$work/assets/sw.js"
"$bt/aapt2" compile --dir android/res -o "$work/res.zip"
"$bt/aapt2" link -I "$jar" --manifest android/AndroidManifest.xml -A "$work/assets" -o "$work/app.apk" "$work/res.zip"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$jar:$bt/core-lambda-stubs.jar" -d "$work/classes" android/*.java
"$bt/d8" --min-api 26 --lib "$jar" --output "$work" $(find "$work/classes" -name '*.class')
(cd "$work"; zip -q app.apk classes.dex)
"$bt/zipalign" -f -p 4 "$work/app.apk" "$work/aligned.apk"
"$bt/apksigner" sign --ks "$STUDIO_KEY" --ks-pass env:STUDIO_PASS --out build/Divan-Studio-Pro.apk "$work/aligned.apk"
"$bt/apksigner" verify --verbose --print-certs build/Divan-Studio-Pro.apk
"$bt/aapt" dump badging build/Divan-Studio-Pro.apk | head -10 || true
rm -rf "$work"
