# KaiTube

A lightweight, privacy-first, ad-free YouTube client for Android built in **100% Pure Java 8 + XML** (zero Gradle, zero Kotlin, zero Google login).

## Features
- **Instant Playback**: Coalesced NewPipeExtractor + WebM (VP9 + Opus) streaming with AndroidX Media3 (ExoPlayer) & 2MB SABR chunking
- **Flagship Player UI**: Cinematic gradient scrims, frosted glass transport controls, landscape top title, auto-hide, screen lock pill, Audio-only mode, PiP, and background playback
- **Gestures**: Fullscreen brightness & volume bars, double-tap seek, horizontal scrub, pinch-to-zoom, 2x long-press, swipe-down minimize
- **Fast Downloads**: Multi-worker parallel downloads (Video up to 4K + Audio-only) with live muxing progress & In-App or Phone Storage export
- **Material You Adaptive Icon**: Wallpaper-themed monochrome launcher icon support (Android 13+)
- **Privacy First**: Zero ads, zero telemetry, incognito mode, local SQLite history/subscriptions/playlists

## Build (Gradle-Free)
1. Download dependencies once:
   ```bash
   ./fetch_libs.sh
   ```
2. Build & sign APK:
   ```bash
   ./build.sh
   ```

## Credits
- [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0)
- [AndroidX Media3](https://github.com/androidx/media) (Apache-2.0)
- [OkHttp](https://square.github.io/okhttp/) (Apache-2.0)

## License
Distributed under the **GNU General Public License v3.0 or later** (`GPL-3.0-or-later`).
