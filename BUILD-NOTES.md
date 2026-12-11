# KaiTube v8.3.1 (open source / F-Droid) — build notes

Source tree that produced `KaiTube-OpenSource-8.3.1.apk`, included here at
`apk/KaiTube-OpenSource-8.3.1.apk`.

| field | value |
|---|---|
| package | com.kaitube |
| versionCode | 56 |
| versionName | 8.3.1 |
| app label | KaiTube |
| signing cert SHA-256 | 3ba801ce1077f8dfb3774ca8a50405d63f066c719b2c7a8de38488ed4ae8b1cb |

**No keystore is included** — this is the open-source / F-Droid distribution tree.
Sign builds with the project key and keep the same certificate across releases.

## Install / version note

versionCode 56 continues the open-source line (8.0 = 52, 8.1 = 53, 8.2 = 54,
8.3 = 55, 8.3.1 = 56). It installs over open-source 8.0–8.3 and over any Alpha up
to 8.3 (55). It will **not** install over Alpha 8.4+ (56 and above) or over the
11.0 release (82) — Android blocks downgrades.

## What this tree is

The F-Droid flavour: `src/com` only — no `src/app/morphe/pot/...` PoToken helper,
no `jniLibs/libpot.so`, no `extractNativeLibs` in the manifest. It also carries
the F-Droid packaging metadata (`build.gradle`, `settings.gradle`,
`gradle.properties`, `fastlane/`, `fdroid/com.kaitube.yml`, `FDROID_SUBMIT.md`)
and `LICENSE`.

The version shown in Settings comes from `APP_VERSION` in `SettingsActivity`
("8.3.1"), so it matches the manifest without editing.

## Fixes applied to this tree (it did not compile)

1. `UiKit` — 2-arg `primaryButton(Context, String)` overload added.
2. `res/font/inter_bold.ttf`, `inter_extrabold.ttf` — added (missing from export).

The rest of the usual repairs were already present in this export (comments
sheet, subtitle escapes, player imports, empty-state literal, seek-bar API,
`DownloadItem` fields, date regex).

## Build steps

1. aapt2 compile/link against `android.jar` (minSdk 29, targetSdk 35).
2. javac `-source 8 -target 8` with the dependency jars on the classpath — no
   second (Java 17) stage is needed because this tree has no `src/app` module.
3. D8 `--release --min-api 29` for the app classes; library dex passes are
   reused from the standard build.
4. zip the dex files into the linked resources APK, `zipalign -p 4`, then
   `apksigner sign` with the project key.

## Dependencies

Media3 1.4.1 (exoplayer, hls, dash, session, datasource-okhttp), NewPipeExtractor
v0.26.4 (built from source), jsoup 1.22.2, rhino + rhino-engine 1.8.1,
protobuf-javalite 4.35.1, TeamNewPipe nanojson fork, okhttp 4.12.0 / okio 3.6.0,
guava 33.0.0-android, jsr305 3.0.2.

`fetch_libs.sh` still pins jsoup 1.18.1, nanojson 1.9 (com.grack) and rhino
1.7.15 — those do not work with NewPipeExtractor 0.26.4.

## Verified

- signatures v1+v2+v3 valid, cert matches the Alpha builds
- badging: com.kaitube, versionCode 56, versionName 8.3.1, label KaiTube,
  minSdk 29, targetSdk 35, launcher com.kaitube.MainActivity
- 7 dex files, no native libraries, 417 app classes, 8 animators,
  38 drawables, 5 fonts

## Not verified

No emulator or device in the build environment; nothing was run.
