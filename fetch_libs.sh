#!/bin/bash
# ---------------------------------------------------------------------------
# KaiTube — One-time dependency fetcher for Gradle-free build.sh
# Downloads AndroidX Media3 (ExoPlayer) + NewPipeExtractor v0.26.4 + deps
# from Google Maven, Maven Central, and JitPack into libs/jars/
# ---------------------------------------------------------------------------
set -e
cd "$(dirname "$0")"
rm -rf libs/raw libs/jars
mkdir -p libs/raw libs/jars

fetch_aar() {
    local name="$1"
    local url="$2"
    echo "  [AAR] $name"
    curl -fsSL "$url" -o "libs/raw/${name}.aar"
    unzip -qo -j "libs/raw/${name}.aar" classes.jar -d libs/raw
    mv libs/raw/classes.jar "libs/jars/${name}.jar"
}

fetch_jar() {
    local name="$1"
    local url="$2"
    echo "  [JAR] $name"
    curl -fsSL "$url" -o "libs/jars/${name}.jar"
}

GM="https://dl.google.com/dl/android/maven2"
MC="https://repo1.maven.org/maven2"
JP="https://jitpack.io"
M3="1.4.1"
NPE="v0.26.4"

echo "Downloading AndroidX Media3 ($M3)..."
for mod in media3-common media3-container media3-database media3-datasource \
           media3-datasource-okhttp media3-decoder media3-exoplayer \
           media3-exoplayer-dash media3-exoplayer-hls media3-extractor media3-session; do
    fetch_aar "$mod" "$GM/androidx/media3/$mod/$M3/$mod-$M3.aar"
done

echo "Downloading NewPipeExtractor ($NPE) + runtime jars..."
fetch_jar "newpipe-extractor" "$JP/com/github/TeamNewPipe/NewPipeExtractor/$NPE/NewPipeExtractor-$NPE.jar"
fetch_jar "okhttp" "$MC/com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar"
fetch_jar "okio-jvm" "$MC/com/squareup/okio/okio-jvm/3.6.0/okio-jvm-3.6.0.jar"
fetch_jar "kotlin-stdlib" "$MC/org/jetbrains/kotlin/kotlin-stdlib/1.9.22/kotlin-stdlib-1.9.22.jar"
fetch_jar "jsoup" "$MC/org/jsoup/jsoup/1.18.1/jsoup-1.18.1.jar"
fetch_jar "nanojson" "$MC/com/grack/nanojson/1.9/nanojson-1.9.jar"
fetch_jar "rhino" "$MC/org/mozilla/rhino/1.7.15/rhino-1.7.15.jar"
fetch_jar "guava" "$MC/com/google/guava/guava/33.2.1-android/guava-33.2.1-android.jar"
fetch_jar "failureaccess" "$MC/com/google/guava/failureaccess/1.0.2/failureaccess-1.0.2.jar"
fetch_jar "androidx-annotation" "$GM/androidx/annotation/annotation-jvm/1.8.2/annotation-jvm-1.8.2.jar"

rm -rf libs/raw
echo "Done! $(ls libs/jars/*.jar | wc -l) jars ready in libs/jars/"
