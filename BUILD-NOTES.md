# KaiTube v8.2 (open source) — build notes

Source tree that produced `KaiTube-OpenSource-8.2.apk`, included here at
`apk/KaiTube-OpenSource-8.2.apk`.

| field | value |
|---|---|
| package | com.kaitube |
| versionCode | 54 |
| versionName | 8.2 |
| app label | KaiTube |
| signing cert SHA-256 | 3ba801ce1077f8dfb3774ca8a50405d63f066c719b2c7a8de38488ed4ae8b1cb |

No keystore is included: this is the open-source distribution tree. Sign builds
with the project key and keep the same certificate across releases.

## Install / version note

versionCode 54 installs over the open-source 8.0 (52) / 8.1 (53) and Alpha 8.1
(53), but it is **lower** than the current Alpha line (8.9 = 61), so Android will
refuse to install it over Alpha 8.2+ (54 and above, equal or higher codes). Raise
versionCode to 61 (or higher) if this build must replace the latest Alpha.

## Code base

The 7.6 source line relabelled 8.2: `src/com` only — no `src/app/morphe/pot/...`
PoToken helper, no `jniLibs/libpot.so`, no `extractNativeLibs` in the manifest.

## Fixes applied (the shipped export did not compile)

1. `PlayerActivity.openCommentsBottomSheet(...)` — mangled nested callback;
   rewritten in its original shape.
2. `PlayerActivity` subtitle parser — five literals had lost their backslashes.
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

## Verified

- signatures v1+v2+v3 valid, cert matches the Alpha builds
- badging: com.kaitube, versionCode 54, versionName 8.2, label KaiTube,
  minSdk 29, targetSdk 35, launcher com.kaitube.MainActivity
- 7 dex files, 410 app classes, 8 animators, 38 drawables, 5 fonts

## Not verified

No emulator or device in the build environment; nothing was run.
