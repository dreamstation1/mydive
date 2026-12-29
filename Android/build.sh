#!/usr/bin/env bash
# Builds without Gradle: the app has no libraries. Usage: build.sh <source dir> <out.apk> [pretend server]
set -euo pipefail
src=$(realpath "$1"); out=$(realpath -m "$2"); api=${3:-}
tools=$(ls -d "$ANDROID_HOME"/build-tools/3[5-9]* | grep -v rc | sort -V | tail -1)
jar=$(ls -d "$ANDROID_HOME"/platforms/android-3[5-9]*/android.jar | sort -V | tail -1)
work=$(mktemp -d); cp -r "$src"/. "$work"; cd "$work"; mkdir -p gen classes dex
if [ -n "$api" ]; then
  sed -i "s#https://api.anthropic.com#$api#" src/app/mydive/Place.java
  sed -i 's/usesCleartextTraffic="false"/usesCleartextTraffic="true"/' AndroidManifest.xml
fi
"$tools/aapt2" compile --dir res -o res.zip
"$tools/aapt2" link -I "$jar" --manifest AndroidManifest.xml --java gen --min-sdk-version 30 --target-sdk-version 34 \
  --version-code "${VERSION:-1}" --version-name "1.${VERSION:-1}" -o app.apk res.zip
javac -encoding UTF-8 --release 17 -Xlint:all,-serial -cp "$jar" -d classes $(find src gen -name '*.java')
if [ -d check/talk ]; then javac -encoding UTF-8 -d talk src/app/mydive/Talk.java check/talk/Check.java; java -cp talk app.mydive.Check; fi
"$tools/d8" --release --min-api 30 --lib "$jar" --output dex $(find classes -name '*.class')
(cd dex && zip -q ../app.apk classes.dex)
"$tools/zipalign" -p -f 4 app.apk aligned.apk
"$tools/apksigner" sign --ks "$KEYSTORE" --ks-pass env:KEYPASS --key-pass env:KEYPASS --out "$out" aligned.apk
"$tools/apksigner" verify --verbose --print-certs "$out" | grep -E 'Verified using|SHA-256' | head -5
"$tools/aapt2" dump badging "$out" | grep -E 'package:|Sdk|supports-screens'
ls -l "$out"
