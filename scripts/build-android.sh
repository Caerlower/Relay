#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
edition=${1:-mirror}
case "$edition" in mirror|control) ;; *) echo "Expected mirror or control" >&2; exit 2;; esac
bt=${BUILD_TOOLS:-"${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"}
sdk=${ANDROID_JAR:-"${ANDROID_HOME:?Set ANDROID_HOME}/platforms/android-37/android.jar"}
zxing=${ZXING_JAR:?Set ZXING_JAR to the ZXing Core 3.5.3 jar}
src=android/src
j=java/local/relay/screen
mkdir -p build
tmp=$(mktemp -d "$PWD/build/android.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex"
javac --release 17 -cp "$sdk:$zxing" -d "$tmp/classes" "$src/main/$j"/*.java "$src/$edition/$j"/*.java
jar cf "$tmp/app.jar" -C "$tmp/classes" .
"$bt/d8" --min-api 34 --lib "$sdk" --output "$tmp/dex" "$tmp/app.jar" "$zxing"
cp -R "$src/main/res" "$tmp/res"
if [[ -d "$src/$edition/res" ]]; then cp -R "$src/$edition/res/." "$tmp/res/"; fi
"$bt/aapt2" compile --dir "$tmp/res" -o "$tmp/res.zip"
"$bt/aapt2" link "$tmp/res.zip" -I "$sdk" --manifest "$src/$edition/AndroidManifest.xml" -o "$tmp/base.apk"
zip -jq "$tmp/base.apk" "$tmp/dex/classes.dex"
out="build/Relay-$edition-unsigned.apk"
"$bt/zipalign" -f 4 "$tmp/base.apk" "$out"
"$bt/aapt" dump permissions "$out"
echo "$out"
