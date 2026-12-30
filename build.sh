#!/usr/bin/env bash
# Build Orbit all-in-one APK, dependency-free: aapt2 + javac + d8 + zipalign + apksigner.
set -euo pipefail
cd "$(dirname "$0")"

if [ -f "$HOME/workspace/android-toolchain/env.sh" ]; then
  # shellcheck disable=SC1091
  source "$HOME/workspace/android-toolchain/env.sh"
fi
: "${JAVA_HOME:?JAVA_HOME not set}"
: "${ANDROID_HOME:?ANDROID_HOME not set}"

API=35
BT="$ANDROID_HOME/build-tools/35.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-$API/android.jar"
# Deliverable naming (Ahmed, 2026-12-20): Orbit-V<version>.apk,
# version read from the manifest so it can never drift.
VERSION="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml | head -1)"
OUT_APK="${1:-$HOME/workspace/your_files/Orbit-V${VERSION}.apk}"

rm -rf build
mkdir -p build/compiled build/gen build/classes build/dex "$(dirname "$OUT_APK")"

echo "==> aapt2 compile resources"
"$BT/aapt2" compile --dir res -o build/compiled/res.zip

echo "==> aapt2 link"
"$BT/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java build/gen \
  -o build/base.apk \
  build/compiled/res.zip

echo "==> javac"
find src build/gen -name '*.java' > build/sources.txt
javac -source 8 -target 8 -encoding UTF-8 \
  -classpath "$ANDROID_JAR" \
  -d build/classes @build/sources.txt

echo "==> d8"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 \
  --output build/dex $(find build/classes -name '*.class')

echo "==> package"
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)

echo "==> zipalign"
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk

if [ ! -f debug.keystore ]; then
  echo "==> generating debug keystore"
  keytool -genkeypair -v \
    -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=zen debug,O=zen,C=AE" >/dev/null
fi

echo "==> apksigner"
"$BT/apksigner" sign \
  --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out "$OUT_APK" build/aligned.apk

echo "==> verify"
"$BT/apksigner" verify --verbose "$OUT_APK" | head -5
"$BT/zipalign" -c 4 "$OUT_APK" && echo "zipalign OK"
ls -lh "$OUT_APK"
sha256sum "$OUT_APK"
echo "DONE: $OUT_APK"
