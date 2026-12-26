#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
JAR="$ANDROID_HOME/platforms/android-34/android.jar"
[ -f "$JAR" ] || JAR=$(ls -d "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -1)
rm -rf out && mkdir -p out/classes
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link -o out/base.apk -I "$JAR" --manifest AndroidManifest.xml -A assets \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 9 --version-name 2.0 out/res.zip
javac -encoding UTF-8 -source 1.8 -target 1.8 -classpath "$JAR" -d out/classes java/*.java
"$BT/d8" --lib "$JAR" --min-api 26 --output out $(find out/classes -name '*.class')
(cd out && zip -q -j base.apk classes.dex)
"$BT/zipalign" -f 4 out/base.apk out/aligned.apk
echo "$KEYSTORE_B64" | base64 -d > out/key.p12
"$BT/apksigner" sign --ks out/key.p12 --ks-type PKCS12 --ks-pass env:KEYSTORE_PASS --out out/diary.apk out/aligned.apk
rm out/key.p12
