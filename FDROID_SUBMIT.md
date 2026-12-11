# Submitting KaiTube to Official F-Droid

Your existing `./build.sh` workflow stays 100% unchanged. The added `build.gradle`, `settings.gradle`, and `gradle.properties` are used only by F-Droid's build server and GitHub Actions (and automatically read `versionCode` and `versionName` from `AndroidManifest.xml`).

## Before Submitting (3 Quick Steps)
1. **Replace `LICENSE` with full GPL-3.0 text**: Download the full official text from https://www.gnu.org/licenses/gpl-3.0.txt and save it as `LICENSE` in the repo root.
2. **Add 3–5 App Screenshots**: Put real phone screenshots (`1.png`, `2.png`, `3.png`, `4.png`) inside `fastlane/metadata/android/en-US/images/phoneScreenshots/`.
3. **Push & Tag `v8.3.1`**:
   - Push everything to `https://github.com/kasifdeveloper/KaiTube`.
   - Open the **Actions** tab on GitHub and confirm **F-Droid Gradle Build Check** shows a green checkmark.
   - Create Git Tag + Release `v8.3.1` (attach your `./build.sh` APK to the GitHub Release as usual).

## Submit to F-Droid on GitLab
- Fork `https://gitlab.com/fdroid/fdroiddata`, copy `fdroid/com.kaitube.yml` into `metadata/com.kaitube.yml`, and open a Merge Request.
- Or open a Request For Packaging issue at `https://gitlab.com/fdroid/rfp/-/issues` referencing `https://github.com/kasifdeveloper/KaiTube` and `fdroid/com.kaitube.yml`.
