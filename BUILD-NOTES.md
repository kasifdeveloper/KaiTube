# KaiTube v8.0 (open source) — build notes

Source tree that produced `KaiTube-OpenSource-8.0.apk`, included here as
`apk/KaiTube-OpenSource-8.0.apk`.

| field | value |
|---|---|
| package | com.kaitube |
| versionCode | 52 (same as KaiTube Alpha 8.0) |
| versionName | 8.0 |
| app label | KaiTube |
| signing cert SHA-256 | 3ba801ce1077f8dfb3774ca8a50405d63f066c719b2c7a8de38488ed4ae8b1cb |

No keystore is included: this is the open-source distribution tree. Sign builds
with the project key and keep the same certificate, otherwise Android treats the
build as a different app.

Same package + same certificate + same versionCode as the Alpha build means
either APK installs over the other (data kept).

## Code base

This is the 7.6 source line relabelled 8.0. It does not contain the Alpha 8.0
additions (no `src/app/morphe/pot/...` PoToken helper, no `jniLibs/libpot.so`,
no `extractNativeLibs`).

## Fixes applied (the shipped export did not compile)

1. `PlayerActivity.openCommentsBottomSheet(...)` — mangled nested callback;
   rewritten in its original shape.
2. `PlayerActivity` subtitle parser — five literals had lost their backslashes
   (CR/LF split, newline append, XML Pattern quotes, &quot; unescape, \s+).
3. `PlayerActivity` — seven missing imports (Html, SpannableStringBuilder,
   Spanned, TextUtils, ForegroundColorSpan, StyleSpan, TypedValue).
4. `MainActivity` — broken empty-state literal.
5. `YouTubeRepository` — illegal `\d` escape in the date regex.
6. `KaiTubeModels.DownloadItem` — added `saveToPhoneStorage`, `progressPercent()`.
7. `UiKit` — 2-arg `primaryButton(Context, String)`.
8. `ChapterSeekBarView` — `setAccentColor(int)`, `OnSeekListener`.
9. `res/font` — added Inter Bold and ExtraBold.

## Dependencies

Media3 1.4.1 (exoplayer, hls, dash, session, datasource-okhttp), NewPipeExtractor
v0.26.4 (built from source), jsoup 1.22.2, rhino + rhino-engine 1.8.1,
protobuf-javalite 4.35.1, TeamNewPipe nanojson fork, okhttp 4.12.0 / okio 3.6.0,
guava 33.0.0-android, jsr305 3.0.2.

`fetch_libs.sh` still pins jsoup 1.18.1, nanojson 1.9 (com.grack) and rhino
1.7.15 — those do not work with NewPipeExtractor 0.26.4.

## Toolchain

JDK 17, build-tools 35.0.0, platform android-35. aapt2 -> javac (source 8) ->
R8/D8 (--release --min-api 29) -> zip -> zipalign -p 4 -> apksigner. 7 dex files.

## Verified

- signatures v1+v2+v3 valid, cert matches the Alpha build
- badging: com.kaitube, versionCode 52, versionName 8.0, label KaiTube,
  minSdk 29, targetSdk 35, launcher com.kaitube.MainActivity
- 7 dex files, 395 app classes, 8 animators, 38 drawables, 5 fonts

## Not verified

No emulator or device in the build environment; nothing was run.
