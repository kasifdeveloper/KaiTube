<div align="center">
  <img src="docs/showcase/KaiTube-main-banner.png" alt="KaiTube — YouTube without the noise" width="100%" />

  <h1>KaiTube</h1>
  <p><strong>YouTube, without the noise.</strong></p>
  <p>A native, account-free, ad-free YouTube client for Android — built for privacy, focus and offline freedom.</p>

  <p>
    <a href="https://github.com/kasifdeveloper/KaiTube/releases/latest"><img src="https://img.shields.io/github/v/release/kasifdeveloper/KaiTube?style=for-the-badge&color=ff2d55&label=LATEST%20RELEASE" alt="Latest release" /></a>
    <a href="https://github.com/kasifdeveloper/KaiTube/releases"><img src="https://img.shields.io/github/downloads/kasifdeveloper/KaiTube/total?style=for-the-badge&color=7c3aed&label=DOWNLOADS" alt="Downloads" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/LICENSE-GPL--3.0-22c55e?style=for-the-badge" alt="GPL-3.0 license" /></a>
  </p>
  <p>
    <a href="https://github.com/kasifdeveloper/KaiTube/releases/latest"><strong>Download APK</strong></a>
    &nbsp;&nbsp;·&nbsp;&nbsp;
    <a href="#-build-from-source"><strong>Build from source</strong></a>
    &nbsp;&nbsp;·&nbsp;&nbsp;
    <a href="#-screenshots"><strong>Explore screenshots</strong></a>
  </p>
</div>

---

## Why KaiTube?

KaiTube keeps the experience focused: no account wall, no ads, no tracking and no Shorts feed. Your history, subscriptions, playlists and downloads stay on your device — not on a KaiTube server.

<table>
  <tr>
    <td width="25%" align="center"><h3>NO ADS</h3><sub>Clean playback with zero advertising clutter.</sub></td>
    <td width="25%" align="center"><h3>NO TRACKERS</h3><sub>Zero telemetry. Your activity stays local.</sub></td>
    <td width="25%" align="center"><h3>NO ACCOUNT</h3><sub>Start watching without signing in.</sub></td>
    <td width="25%" align="center"><h3>NO SHORTS</h3><sub>A calmer, long-form-first feed.</sub></td>
  </tr>
</table>

## Feature highlights

| Playback & Music | Customization & Widgets | Downloads & Privacy |
|:---|:---|:---|
| 4K/60fps playback with Media3 ExoPlayer (`1.11.1`) | **12 adaptive player themes** + Wallpaper Editor | Parallel multi-worker video & audio downloads |
| Built-in **Music Hub**, mini-player & **Lyrics** (`lrclib.net`) | **12 home-screen widget styles** (23 layouts) | Isolated offline music storage & muxing progress |
| **5-band Equalizer**, Bass Boost & 10 audio presets | **5 app themes** (incl. OLED & Adaptive) + **8 accents** | No account, no ads, no telemetry |
| Background play, PiP, PO token support & gestures | **9 themed launcher icons** & custom typography | Local SQLite DB, Incognito mode & in-app updater |

## What's new in v8.35.0

- **Music Hub & Player:** Dedicated music experience with local taste onboarding, on-device recommendation engine & taste graph (`MusicBrainEngine`), InnerTube music browsing, synced lyrics via `lrclib.net`, offline music library, and CSV playlist import (Google Takeout, Spotify, Apple Music, JioSaavn, Exportify, TuneMyMusic).
- **Theme Studio & Wallpaper Editor:** 12 adaptive player themes (`Classic Default`, `Blob Neumorph`, `Cinematic Wave`, `Spectrum Bars`, `Gradient Glass`, `Arc Dial`, `Card Stack`, `Sheet + Wave`, `Lyric Stage`, `Vinyl Disc`, `Bento Grid`, `Studio Lighting`), custom seekbars/buttons, audio-reactive visuals, mood-mapped colors, and custom wallpapers.
- **Home-Screen Widgets & Icons:** 12 widget styles including Material You Expressive and NT-series designs (Big Type, Wavy Seek, Mega Play, Control Pad, Progress Pill, Mood Chips, Clock + Music, Search Bar, Volume Deck, Queue Timeline, Arc Gauge), plus 9 switchable launcher icons.
- **In-App Updates:** Built-in GitHub Releases updater (`Settings → UPDATES`) with silent 24-hour check, optional pre-release toggle, ABI-aware APK selection, SHA-256 verification, and download progress with cancel.
- **PO Token & Engine Upgrades:** Integrated Morphe PotHelper with native `libpot.so` (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`), upgraded to Media3 `1.11.1` and NewPipeExtractor `v0.27.1`, plus improved feed/playback architecture.

## Screenshots

### A focused first launch

<div align="center">
  <table>
    <tr>
      <td align="center"><img src="docs/showcase/KaiTube-store-onboarding.png" alt="KaiTube onboarding" width="245" /></td>
      <td align="center"><img src="docs/showcase/KaiTube-store-video-quality.png" alt="KaiTube video quality controls" width="245" /></td>
      <td align="center"><img src="docs/showcase/KaiTube-store-audio-mode.png" alt="KaiTube audio-only mode" width="245" /></td>
    </tr>
    <tr>
      <td align="center"><sub><strong>Onboarding</strong><br />Private by default</sub></td>
      <td align="center"><sub><strong>Video quality</strong><br />Choose the experience you want</sub></td>
      <td align="center"><sub><strong>Audio mode</strong><br />Listen with the screen off</sub></td>
    </tr>
  </table>
</div>

### Save once. Watch anywhere.

<div align="center">
  <table>
    <tr>
      <td align="center"><img src="docs/showcase/KaiTube-store-downloads.png" alt="KaiTube downloads" width="245" /></td>
      <td align="center"><img src="docs/showcase/KaiTube-store-download-sheet.png" alt="KaiTube download sheet" width="245" /></td>
      <td align="center"><img src="docs/showcase/KaiTube-store-subscriptions.png" alt="KaiTube subscriptions" width="245" /></td>
    </tr>
    <tr>
      <td align="center"><sub><strong>Downloads</strong><br />Offline playback, no sign-in</sub></td>
      <td align="center"><sub><strong>Download sheet</strong><br />Pick quality and format</sub></td>
      <td align="center"><sub><strong>Subscriptions</strong><br />Your feed, stored locally</sub></td>
    </tr>
  </table>
</div>

## Download

<div align="center">

### Latest stable build — v8.35.0 (`versionCode 154`)

<a href="https://github.com/kasifdeveloper/KaiTube/releases/download/v8.35.0/KaiTube-OpenSource-8.35.0.apk"><img src="https://img.shields.io/badge/DOWNLOAD%20KAI%20TUBE%20v8.35.0-ff2d55?style=for-the-badge&logo=android&logoColor=white" alt="Download KaiTube v8.35.0 APK" /></a>

<sub>Android 10+ (API 29–35) &nbsp;·&nbsp; 6.47 MB &nbsp;·&nbsp; Universal APK (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`)</sub>

```text
SHA-256: 02b68281ae2de9e5f5b4f8e9a03be1f842518de8d5ffb36a8d267cc63c5ff36a
```

The APK is published on the [GitHub Releases page](https://github.com/kasifdeveloper/KaiTube/releases/tag/v8.35.0). Installs cleanly over KaiTube Open-Source and Alpha `v8.34.5` and older without uninstalling.

</div>

## Build from source

KaiTube intentionally uses a small, transparent build setup: **Pure Java + XML**, compiled with `javac` (Java 17 → D8 desugared for API 29+) — no Gradle required and no Kotlin.

```bash
# 1. Fetch the pinned third-party dependencies
./fetch_libs.sh

# 2. Build and sign the APK
./build.sh
```

The generated APK, library versions, and build details are documented in [`BUILD-NOTES.md`](BUILD-NOTES.md).

## Technical foundation

- **Language:** Pure Java (compiled with Java 17, D8-desugared for API 29+)
- **UI:** Android XML layouts (`minSdk 29`, `targetSdk 35`)
- **Playback:** AndroidX Media3 / ExoPlayer `1.11.1`
- **Extraction & PO Tokens:** NewPipeExtractor `v0.27.1` + Morphe PotHelper (`libpot.so`)
- **Networking & Lyrics:** OkHttp + `lrclib.net`
- **Storage:** Local SQLite database + isolated offline media storage
- **Updates:** Built-in GitHub Releases updater with SHA-256 verification
- **Distribution:** GPL-3.0-or-later

## Project principles

KaiTube is built around a simple promise: the app should work for you, not profile you. The feed runs on your phone, personal data remains local, and the interface stays focused on watching, listening and saving.

## Credits

KaiTube is made possible by these open-source projects:

- [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) — GPL-3.0
- [AndroidX Media3](https://github.com/androidx/media) — Apache-2.0
- [OkHttp](https://square.github.io/okhttp/) — Apache-2.0
- [Morphe PotHelper](https://github.com/MorpheApp/PotHelper) — Apache-2.0
- [LRCLIB](https://lrclib.net/) — Synced lyrics API

## License

Distributed under the **GNU General Public License v3.0 or later**. See [`LICENSE`](LICENSE) for the full license text.

<div align="center">
  <br />
  <sub>Made for focused watching. Built for private devices.</sub>
</div>
