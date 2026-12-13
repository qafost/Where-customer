#!/usr/bin/env bash
# Razmera Locator - APK build. Toolchain: JDK 17 + Android SDK (build-tools 34.0.0, platform 34).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-/downloads/android-sdk}"
JAVA_HOME="${JAVA_HOME_17:-/downloads/android-tools/jdk-17.0.21.1+2}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"
export PATH="$JAVA_HOME/bin:$PATH"

VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0}"
OUT_APK="${OUT_APK:-$ROOT/Razmera-Locator-$VERSION_NAME.apk}"

cd "$ROOT"
rm -rf build && mkdir -p build/classes build/dex

echo "[1/6] javac"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$PLATFORM" -d build/classes java/com/razmera/locator/*.java

echo "[2/6] d8"
"$BT/d8" --lib "$PLATFORM" --min-api 21 --release --output build/dex build/classes/com/razmera/locator/*.class

# The Firebase web API key is not committed. Inject it into assets before packaging.
KEYFILE="${FIREBASE_KEY_FILE:-/downloads/keys/firebase-api-key.txt}"
if [ -f "$KEYFILE" ]; then
    printf "window.FIREBASE_API_KEY='%s';\n" "$(cat "$KEYFILE")" > assets/firebase-key.js
else
    echo "warning: no $KEYFILE — sync will not work in this build"
    printf "window.FIREBASE_API_KEY='REPLACE_WITH_FIREBASE_API_KEY';\n" > assets/firebase-key.js
fi

echo "[3/6] aapt2"
"$BT/aapt2" compile --dir res -o build/res.zip
# the manifest attributes win over aapt2's --version-* flags, so rewrite them here
sed -E "s/android:versionCode=\"[0-9]+\"/android:versionCode=\"$VERSION_CODE\"/; s/android:versionName=\"[^\"]*\"/android:versionName=\"$VERSION_NAME\"/" \
    AndroidManifest.xml > build/AndroidManifest.xml
"$BT/aapt2" link -o build/base.apk -I "$PLATFORM" \
    --manifest build/AndroidManifest.xml -R build/res.zip --auto-add-overlay \
    -A assets --min-sdk-version 21 --target-sdk-version 34 \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

echo "[4/6] add classes.dex"
( cd build/dex && zip -q -u ../base.apk classes.dex )

echo "[5/6] zipalign"
"$BT/zipalign" -f -p 4 build/base.apk build/aligned.apk

echo "[6/6] sign"
KEYSTORE="${KEYSTORE_PATH:-/downloads/keys/locator-release.jks}"
PASSFILE="${KEYSTORE_PASS_FILE:-/downloads/keys/keystore-password.txt}"
[ -f "$PASSFILE" ] || { echo "missing $PASSFILE"; exit 1; }
PASS="$(cat "$PASSFILE")"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias locator \
    --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
    --v1-signing-enabled true --v2-signing-enabled true \
    --out "$OUT_APK" build/aligned.apk
"$BT/apksigner" verify --print-certs "$OUT_APK" | head -6
echo "OK $OUT_APK"
