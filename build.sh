#!/bin/bash
# ---------------------------------------------------------------------------
# KaiTube — Pure Java, Gradle-free build (Media3 + NewPipeExtractor).
# aapt2 (resources) -> javac -> d8 (R8) -> zip -> zipalign -> apksigner
#
# First time: ./fetch_libs.sh
# Build:      ./build.sh
# ---------------------------------------------------------------------------
set -e

JAVA_HOME="${JAVA_HOME:-/scratch/work/jdk}"
SDK="${ANDROID_SDK_ROOT:-/scratch/work/sdk}"
BT="$SDK/build-tools/35.0.0"
PLATFORM="$SDK/platforms/android-35/android.jar"
R8_JAR="${R8_JAR:-/scratch/work/dl/r8.jar}"
KS="${KEYSTORE:-/scratch/work/kaitube.keystore}"
OUT_DIR="${OUT_DIR:-/scratch/output}"
VERSION="8.3.1"

export PATH="$JAVA_HOME/bin:$PATH"
export JAVA_TOOL_OPTIONS="-Xmx512m -Xms64m -Xss1m -XX:+UseSerialGC -XX:MaxMetaspaceSize=192m"

cd "$(dirname "$0")"

if [ ! -d "libs/jars" ] || [ -z "$(ls -A libs/jars/*.jar 2>/dev/null)" ]; then
    echo "ERROR: libs/jars/ is empty. Run ./fetch_libs.sh once to fetch Media3 & NewPipeExtractor."
    exit 1
fi

if [ ! -f "$KS" ]; then
    mkdir -p "$(dirname "$KS")"
    keytool -genkeypair -v -keystore "$KS" -storepass android -keypass android \
        -alias kaitube -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=KaiTube, O=KaiTube, C=IN"
fi

rm -rf build
mkdir -p build/gen build/classes build/dex

CP=$(printf "%s:" libs/jars/*.jar)
CP="${CP%:}"

echo "[1/6] resources (aapt2)"
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$PLATFORM" \
    --manifest AndroidManifest.xml -R build/res.zip \
    --java build/gen \
    --min-sdk-version 29 --target-sdk-version 35 \
    --auto-add-overlay

echo "[2/6] javac (Pure Java 8)"
find src build/gen -name "*.java" > build/sources.txt
javac -nowarn -source 8 -target 8 -encoding UTF-8 \
      -bootclasspath "$PLATFORM" -cp "$CP" -d build/classes @build/sources.txt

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
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

echo "[5/6] sign"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias kaitube --out "build/KaiTube-$VERSION.apk" build/aligned.apk

echo "[6/6] verify"
"$BT/apksigner" verify --print-certs "build/KaiTube-$VERSION.apk" | head -4
"$BT/aapt" dump badging "build/KaiTube-$VERSION.apk" | grep -E "^package|launchable-activity|sdkVersion|targetSdkVersion"

mkdir -p "$OUT_DIR"
cp "build/KaiTube-$VERSION.apk" "$OUT_DIR/KaiTube-$VERSION.apk"
echo "built: $OUT_DIR/KaiTube-$VERSION.apk"
