#!/bin/bash
# ---------------------------------------------------------------------------
# KaiTube — Pure Java, Gradle-free Android build (Media3 + NewPipeExtractor).
# Pipeline: aapt2 -> javac -> d8 (R8) -> zip -> zipalign -> apksigner
#
# First time: ./fetch_libs.sh
# Debug build: ./build.sh
# Release build:
#   KEYSTORE=/path/to/release.keystore \
#   KEYSTORE_PASS='your-store-pass' \
#   KEY_ALIAS='your-key-alias' \
#   KEY_PASS='your-key-pass' \
#   ./build.sh
# ---------------------------------------------------------------------------
set -e

cd "$(dirname "$0")"

JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(which javac)")")")}"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-35.0.0}"
BT="$SDK/build-tools/$BUILD_TOOLS_VERSION"
PLATFORM="$SDK/platforms/android-35/android.jar"
R8_JAR="${R8_JAR:-$BT/lib/d8.jar}"
KS="${KEYSTORE:-build/debug.keystore}"
KS_PASS="${KEYSTORE_PASS:-android}"
KEY_ALIAS="${KEY_ALIAS:-kaitube-debug}"
KEY_PASS="${KEY_PASS:-$KS_PASS}"
OUT_DIR="${OUT_DIR:-build/output}"
VERSION="8.34.5"

export PATH="$JAVA_HOME/bin:$PATH"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:--Xmx512m -Xms64m -Xss1m -XX:+UseSerialGC -XX:MaxMetaspaceSize=192m}"

if [ ! -d "libs/jars" ] || [ -z "$(ls -A libs/jars/*.jar 2>/dev/null)" ]; then
    echo "ERROR: libs/jars/ is empty. Run ./fetch_libs.sh once to fetch Media3 & NewPipeExtractor."
    exit 1
fi

if [ ! -f "$PLATFORM" ]; then
    echo "ERROR: Android platform jar not found at $PLATFORM"
    echo "Set ANDROID_SDK_ROOT (with platforms/android-35 and build-tools/$BUILD_TOOLS_VERSION)."
    exit 1
fi

rm -rf build
mkdir -p build/gen build/classes build/dex

if [ ! -f "$KS" ]; then
    echo "[0/6] generating local debug keystore at $KS"
    mkdir -p "$(dirname "$KS")"
    keytool -genkeypair -v -keystore "$KS" -storepass "$KS_PASS" -keypass "$KEY_PASS" \
        -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=KaiTube Debug, O=KaiTube, C=IN"
fi

CP=$(printf "%s:" libs/jars/*.jar)
CP="${CP%:}"

echo "[1/6] resources (aapt2)"
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$PLATFORM" \
    --manifest AndroidManifest.xml -R build/res.zip \
    --java build/gen \
    --min-sdk-version 29 --target-sdk-version 35 \
    --auto-add-overlay

echo "[2/6] javac (Java 17 -> D8 desugared for API 29+)"
find src build/gen -name "*.java" > build/sources.txt
javac -nowarn -source 17 -target 17 -encoding UTF-8 \
      -cp "$PLATFORM:$CP" -d build/classes @build/sources.txt

echo "[3/6] dex (d8 multi-dex)"
find build/classes -name "*.class" > build/classes.txt
java -cp "$R8_JAR" com.android.tools.r8.D8 \
     --release --min-api 29 --lib "$PLATFORM" \
     --output build/dex @build/classes.txt libs/jars/*.jar

echo "[4/6] package (dex + jar classpath resources)"
mkdir -p build/jarres
for j in libs/jars/*.jar; do
    unzip -q -o "$j" -d build/jarres -x "*.class" "META-INF/*" "AndroidManifest.xml" "res/*" "resources.arsc" "classes*.dex" 2>/dev/null || true
done
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes*.dex)
if [ -n "$(ls -A build/jarres 2>/dev/null)" ]; then
    (cd build/jarres && zip -q -r ../unsigned.apk .)
fi
if [ -d "jniLibs" ]; then
    mkdir -p build/native/lib
    cp -r jniLibs/* build/native/lib/
    (cd build/native && zip -q -0 -r ../unsigned.apk lib)
fi
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

echo "[5/6] sign"
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
    --ks-key-alias "$KEY_ALIAS" --out "build/KaiTube-v$VERSION.apk" build/aligned.apk

echo "[6/6] verify"
"$BT/apksigner" verify --print-certs "build/KaiTube-v$VERSION.apk" | head -4
"$BT/aapt" dump badging "build/KaiTube-v$VERSION.apk" | grep -E "^package|launchable-activity|sdkVersion|targetSdkVersion"

mkdir -p "$OUT_DIR"
cp "build/KaiTube-v$VERSION.apk" "$OUT_DIR/KaiTube-v$VERSION.apk"
echo "built: $OUT_DIR/KaiTube-v$VERSION.apk"
