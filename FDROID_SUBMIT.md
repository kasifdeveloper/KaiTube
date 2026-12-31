# Submitting KaiTube to Official F-Droid

Your existing `./build.sh` workflow stays 100% unchanged. The added `build.gradle`, `settings.gradle`, and `gradle.properties` are used only by F-Droid's build server and GitHub Actions (and automatically read `versionCode` and `versionName` from `AndroidManifest.xml`).

## Status for v8.35.0 (`versionCode 154`)
- Full GPL-3.0 text is present in `LICENSE`.
- Phone screenshots (`1.png`–`5.png`), icon, descriptions, and `changelogs/154.txt` are present under `fastlane/metadata/android/en-US/`.
- **F-Droid Gradle Build Check** is green on `main` (from commit `b8f6477`, which upgrades `build.gradle` to Java 17, AGP 8.9.2, Gradle 8.11.1, `compileSdk 36`, Media3 1.11.1, NewPipeExtractor v0.27.1, and `jniLibs`).

## Before Submitting
1. **Resolve Tag vs. Gradle Fix Commit:**
   - The `v8.35.0` tag points to `bc6d0c5`, whereas the Gradle build fix landed in `b8f6477`.
   - `fdroid/com.kaitube.yml` currently pins `commit: b8f64777db586772905ae32e93f46ea913ad7531` for `v8.35.0`. For the next release (e.g. `v8.35.1`), tag directly from `main` so `UpdateCheckMode: Tags` builds cleanly.
2. **Prebuilt Native Binary (`jniLibs/*/libpot.so`):**
   - Official F-Droid policy forbids prebuilt `.so` binaries. Before opening an MR on `fdroid/fdroiddata`, either build `libpot.so` from source during the F-Droid recipe or provide a build flavor/strip step without it.
3. **Update Screenshots (Recommended):**
   - Refresh `fastlane/metadata/android/en-US/images/phoneScreenshots/` with `v8.35.0` Music Hub, Themes, and Widgets shots if desired.

## Submit to F-Droid on GitLab
- Fork `https://gitlab.com/fdroid/fdroiddata`, copy `fdroid/com.kaitube.yml` into `metadata/com.kaitube.yml`, and open a Merge Request.
- Or open a Request For Packaging issue at `https://gitlab.com/fdroid/rfp/-/issues` referencing `https://github.com/kasifdeveloper/KaiTube` and `fdroid/com.kaitube.yml`.
