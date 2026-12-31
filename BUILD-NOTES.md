# KaiTube v8.35.0 — Open-Source Edition (build notes)

Built from the open-source project zip you supplied (`KaiTube-v8.35.0-OpenSource.zip`).
The APK is at `apk/KaiTube-OpenSource-8.35.0.apk`.

| field | value |
|---|---|
| package | com.kaitube |
| versionCode | **154** |
| versionName | 8.35.0 |
| app label | **KaiTube** (open-source edition) |
| launcher activities | 9 themed launchers |
| signing cert SHA-256 | 3ba801ce1077f8dfb3774ca8a50405d63f066c719b2c7a8de38488ed4ae8b1cb (Alpha key) |
| native code | lib/arm64-v8a, armeabi-v7a, x86, x86_64 (`libpot.so`) |
| dex | 6 dex files (app + 5 library groups) |
| libraries | Media3 1.11.1, NewPipeExtractor v0.27.1, jsoup 1.24.1, protobuf-javalite 4.36.2, kotlin-stdlib 2.2.10, guava 33.3.1 |

## ⚠️ No keystore in this zip — by design

As with every open-source build: this zip contains **no keystore**. The APK is still
signed with the **Alpha key** (same cert as the KaiTube Alpha builds), so it installs
as an update over the Alpha app and shares its data.

## Install note

versionCode **154** — the highest so far; installs over KaiTube Open-Source 8.34.5
(153) and KaiTube Alpha 8.34.5 (153) and everything older, without uninstalling.

## What changed in 8.35.0 — in-app updates

- **New `AppUpdateManager`** — GitHub Releases in-app updater for
  `https://github.com/kasifdeveloper/KaiTube`:
  - silent 24-hour startup check (respects the auto-check toggle and a skipped version),
  - manual check from Settings (bypasses the cooldown and skipped tag),
  - optional pre-release channel toggle,
  - semantic version comparison + ABI-aware APK asset selection,
  - optional SHA-256 verification (`.sha256` asset or inline `sha256:` in the release
    notes),
  - in-app determinate download progress with cancel, then a safe install.
- **New `ApkUpdateProvider`** — a zero-dependency read-only `ContentProvider` serving
  downloaded update APKs from `<externalCacheDir>/updates/` to the package installer
  (no androidx FileProvider needed). Declared in the manifest as
  `com.kaitube.apkupdateprovider`, `exported="false"`, `grantUriPermissions="true"`.
- New permission in the manifest: `android.permission.REQUEST_INSTALL_PACKAGES`.
- `SettingsActivity` / `SettingsPane`: new **UPDATES** section showing the installed
  version and the check button; `MainActivity` and `OnboardingActivity`: wiring for the
  startup check.

## Repairs needed in this export

- **Missing drawable**: the widget layouts reference `@drawable/widget_shape_r18`
  which the zip does not contain — created `res/drawable/widget_shape_r18.xml`
  (white rectangle, 18 dp radius) so resources link.
- Same recurring code repairs as the Alpha builds: `MainActivity` toast literal,
  `RecommendationEngine` `split("\\s+")` regex, `ImageLoader` regex literals,
  `UiKit.showSheet(...)` alias, `MusicSettingsPane` `act.startService`,
  `YouTubeRepository` `EXEC = POOL` / `Description.content()` / single-method
  `PoTokenProvider`.
- Edition strings left as the open-source ones ("KaiTube v8.35.0").

## Build steps used

1. `aapt2 compile` + `aapt2 link`.
2. `src/app/morphe/pot/**` at Java 17 → 12 PoToken classes; `src/com` at Java 17
   (NewPipeExtractor 0.27.1 class files) → **1360 classes**.
3. `D8 --release --min-api 29` over app + PoToken classes +
   `newpipe-extractor-0.27.1.jar`, then five library dex groups → **6 dex files**.
4. `jniLibs/*/libpot.so` (4 ABIs) under `lib/`, `zipalign -p 4`, `apksigner` with the
   Alpha key.

## Verified

- signatures v1+v2+v3 valid; cert SHA-256 matches the Alpha builds
- badging: com.kaitube, versionCode 154, versionName 8.35.0, label "KaiTube",
  minSdk 29, targetSdk 35, 9 launchable activities,
  native-code: arm64-v8a, armeabi-v7a, x86, x86_64
- `REQUEST_INSTALL_PACKAGES` and the `com.kaitube.apkupdateprovider` provider present
  in the built manifest; widget provider and 23 layouts present
- 6 dex files + 4 `libpot.so`, 1360 app classes + 12 PoToken classes, APK 6.5 MB

## Not verified

No emulator or device in the build environment; nothing was run. On a device check
Settings → UPDATES: manual check against the GitHub release list, the pre-release
toggle, the download progress + cancel, and the install prompt (the
`REQUEST_INSTALL_PACKAGES` permission dialog on Android 12+).
