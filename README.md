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

| Playback | Downloads | Privacy & control |
|:---|:---|:---|
| 4K and 60fps playback with Media3 ExoPlayer | Parallel multi-worker downloads | No account, ads or telemetry |
| VP9 + Opus streaming with SABR chunking | Video and audio-only saves | Local SQLite history and playlists |
| Background playback and Picture-in-Picture | Live muxing progress | Incognito mode and local storage |
| Double-tap seek, horizontal scrub and pinch-to-zoom | In-app or phone-storage export | Material You adaptive icon support |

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

### Latest stable build — v8.3

<a href="https://github.com/kasifdeveloper/KaiTube/releases/download/v8.3/KaiTube-OpenSource-8.3.apk"><img src="https://img.shields.io/badge/DOWNLOAD%20KAI%20TUBE%20v8.3-ff2d55?style=for-the-badge&logo=android&logoColor=white" alt="Download KaiTube v8.3 APK" /></a>

The APK is published on the [GitHub Releases page](https://github.com/kasifdeveloper/KaiTube/releases). For source archives, checksums and release notes, open the version page.

</div>

## Build from source

KaiTube intentionally uses a small, transparent build setup: **100% Pure Java 8 + XML**, with no Gradle and no Kotlin.

```bash
# 1. Fetch the pinned third-party dependencies
./fetch_libs.sh

# 2. Build and sign the APK
./build.sh
```

The generated APK and build details are documented in [`BUILD-NOTES.md`](BUILD-NOTES.md). The build scripts are designed to keep the process inspectable and easy to reproduce.

## Technical foundation

- **Language:** Pure Java 8
- **UI:** Android XML layouts
- **Playback:** AndroidX Media3 / ExoPlayer
- **Extraction:** NewPipeExtractor
- **Networking:** OkHttp
- **Storage:** Local SQLite database
- **Distribution:** GPL-3.0-or-later

## Project principles

KaiTube is built around a simple promise: the app should work for you, not profile you. The feed runs on your phone, personal data remains local, and the interface stays focused on watching, listening and saving.

## Credits

KaiTube is made possible by these open-source projects:

- [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) — GPL-3.0
- [AndroidX Media3](https://github.com/androidx/media) — Apache-2.0
- [OkHttp](https://square.github.io/okhttp/) — Apache-2.0

## License

Distributed under the **GNU General Public License v3.0 or later**. See [`LICENSE`](LICENSE) for the full license text.

<div align="center">
  <br />
  <sub>Made for focused watching. Built for private devices.</sub>
</div>
