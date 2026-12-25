<p align="center">
  <img src="assets/icon.svg" width="96" height="96" alt="Yume icon">
</p>

<h1 align="center">Yume</h1>

<p align="center">
  An anime app for Android, iOS, Windows and Linux, written once in Kotlin Multiplatform and Compose Multiplatform.
</p>

<p align="center">
  <a href="https://github.com/7HR4IZ3/Yume/actions/workflows/ci.yml"><img src="https://github.com/7HR4IZ3/Yume/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT license"></a>
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF.svg?logo=kotlin&logoColor=white" alt="Kotlin 2.2">
  <img src="https://img.shields.io/badge/platforms-Android%20%7C%20iOS%20%7C%20Windows%20%7C%20Linux-lightgrey.svg" alt="Android, iOS, Windows and Linux">
</p>

---

Yume gets its catalogue (titles, seasons, schedules, characters, recommendations) from [AniList](https://anilist.co). It finds episodes through a pluggable stream source. Nearly all of the app lives in one shared module: screens, player logic, downloads, storage and networking. Each platform adds only a thin native layer for the video player, picture-in-picture, background work and widgets.

## Features

**Discover**
- A home feed with continue watching, trending, seasonal and mood-based rows
- Explore and browse by genre, format, season, year and sort order
- An airing schedule with optional notifications when new episodes come out
- Detail pages with episodes, characters, relations and recommendations

**Watch**
- An HLS player built on ExoPlayer (Android), AVPlayer (iOS) and libmpv (Windows and Linux)
- Sub and dub, with quality and audio-track selection
- Skip intro and skip outro buttons, plus optional auto-skip and auto-play of the next episode
- Picture-in-picture:
  - Android: skip, play/pause and next-episode buttons in the popup.
  - iOS: subtitles in the popup, auto-skip, and a skip button that jumps past intros.
  - Windows and Linux: a small player window that stays above the others.
- Subtitles:
  - Styling and timing offset.
  - A second language shown at the same time.
  - Translation on the device into about 24 languages, with the option to keep the original line underneath.
- Gestures: double-tap to seek, hold for 2× speed, swipe for brightness, volume and scrubbing
- A mini player that keeps the episode going while you browse, a sleep timer, and a watch-later queue
- Resumes where you left off on every episode
- Remembers playback speed, and the subtitle delay for each show

**On the desktop**
- A layout of its own: a sidebar, a search field that is always at hand, and pages that use the width of the window. A narrow window gets the phone layout.
- Made for a mouse: right-click menus on covers and episodes, arrows on rows, hover hints, the wheel for volume in the player
- Keyboard control and full screen ([shortcuts](#keyboard-shortcuts))

**Offline**
- Download whole episodes for offline viewing, with live progress and pause/resume
- iOS uses a background download session, so downloads keep going when the app is closed
- Can download the next episodes automatically and delete watched ones
- A Wi-Fi-only option, quality choice, a storage cap, and a local media server that plays saved HLS

**Library and you**
- Watchlist and history, plus watch statistics
- Backup and restore of your library and progress
- Home-screen widgets on Android and iOS (small, medium, large and Lock Screen) to jump back into an episode

## Tech stack

| Area | Library |
| --- | --- |
| Language | Kotlin 2.2 (Multiplatform), Swift for the iOS shell |
| UI | Compose Multiplatform 1.9, Material 3 |
| Networking | Ktor 3 (OkHttp on Android and desktop, Darwin on iOS), kotlinx.serialization |
| Images | Coil 3 |
| DI | Koin 4 |
| Storage | Okio, JSON document store |
| Playback | AndroidX Media3 / ExoPlayer, AVFoundation, libmpv through JNA |
| Local server | Ktor CIO (serves saved episodes and subtitle tracks to the player) |
| iOS project | [XcodeGen](https://github.com/yonaskolb/XcodeGen) |

## Project layout

```
.
├── shared/               Kotlin Multiplatform module: almost all of the app
│   └── src/
│       ├── commonMain/   UI (feature/*), data, domain, DI, player logic
│       ├── androidMain/  Android players, storage and platform services
│       ├── iosMain/      AVPlayer bridge, background downloads, widget sync
│       ├── desktopMain/  libmpv player, storage and platform services for Windows and Linux
│       └── commonTest/   Unit tests (androidUnitTest holds JVM-only ones)
├── androidApp/           Android entry point: activity, PiP actions, widget
├── desktopApp/           Windows and Linux entry point: window, shortcuts, installers
├── iosApp/               iOS shell: SwiftUI host, WidgetKit extension, project.yml
├── assets/               App icon source
├── docs/                 Architecture notes
└── reference/            A standalone TypeScript prototype kept for reference (not part of the app build)
```

For how the pieces fit together, see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Getting started

### Requirements

- **JDK 21** (Gradle and the Kotlin toolchain; newer JDKs are not supported yet)
- **Android Studio** (Narwhal or newer) with Android SDK 36
- For iOS: **macOS**, **Xcode 16+** and **XcodeGen** (`brew install xcodegen`)

### Android

```sh
./gradlew :androidApp:installDebug          # build and install on a connected device or emulator
```

Or open the project in Android Studio and run the `androidApp` configuration. Requires Android 8.0 (API 26) or newer.

### iOS

```sh
cd iosApp
xcodegen generate                            # creates iosApp.xcodeproj (it is not checked in)
open iosApp.xcodeproj
```

In Xcode, choose your team under **Signing & Capabilities** for both the `iosApp` and `YumeWidget` targets, then run. A build phase compiles the shared Kotlin framework with Gradle, so the first build takes a few minutes. Requires iOS 16 or newer; the widget needs iOS 17.

To build from the command line:

```sh
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -destination 'generic/platform=iOS' DEVELOPMENT_TEAM=<your team id> \
  -allowProvisioningUpdates build
```

> **Free Apple developer accounts:** these can't register App Groups, so the app and widget share data through a keychain access group instead. A free profile also allows only three sideloaded apps per device.

### Windows and Linux

```sh
./gradlew :desktopApp:run                    # run from source
```

On Linux, install libmpv first: `libmpv2` (Debian, Ubuntu), `mpv-libs` (Fedora) or `mpv` (Arch). On Windows the build downloads it.

An installer can only be built on the system it is for:

```sh
./gradlew :desktopApp:packageDeb :desktopApp:packageRpm      # on Linux; needs dpkg, fakeroot and rpm-build
./gradlew :desktopApp:packageMsi :desktopApp:packageExe      # on Windows
```

To try a change you do not need a package: `./gradlew :desktopApp:createDistributable` makes the same program, unpacked, in `desktopApp/build/compose/binaries/main/app/`. For a local `.rpm`, put `XDG_CONFIG_HOME="$PWD/desktopApp"` before the command to use much faster compression (rpm 6 and later; leave it out for packages you give to others).

They end up in `desktopApp/build/compose/binaries/main/`. The Desktop workflow builds all of them on every push to `main` and keeps them as artifacts.

> **Packages for other people:** build them with [Temurin](https://adoptium.net) 21 (point `JAVA_HOME` at it). The Java that Linux distributions ship uses that distribution's own image and font libraries, so a package made with it may not start anywhere else. Run `./gradlew :desktopApp:clean` after switching, or the old Java is packed again.

To check a finished build, run it with `--self-test`: it opens the window, plays a short clip that is packed with the app, and exits with 0 if that worked.

#### Keyboard shortcuts

| Key | Anywhere |
| --- | --- |
| Ctrl K or Ctrl F | Search |
| Ctrl 1 to Ctrl 6 | Go to a section of the sidebar |
| F5 or Ctrl R | Refresh the page |
| Esc or Alt ← | Back |
| F11 | Full screen |
| Ctrl Q | Quit |

| Key | While an episode is open |
| --- | --- |
| Space or K | Play or pause |
| ← → or J L | Back and forward |
| ↑ ↓ | Volume |
| M | Mute |
| N | Next episode |
| S | Skip the intro or outro |
| C | Subtitles |
| F | Full screen |
| Esc | Leave the small window or full screen, then go back |

## Testing

```sh
./gradlew :shared:testDebugUnitTest          # JVM tests (the ones CI runs)
./gradlew :shared:desktopTest                # the same tests for the desktop build (no Android SDK packages needed)
./gradlew :shared:iosSimulatorArm64Test      # the same tests on Kotlin/Native (needs an iOS simulator runtime)
```

Tests use recorded fixtures and Ktor's mock engine, so they don't touch the network. One end-to-end test does call the real stream source, and it only runs when asked:

```sh
YUME_LIVE=1 ./gradlew :shared:testDebugUnitTest --tests '*LiveMiruro*'
```

## Contributing

Issues and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) before you start.

## Disclaimer

Yume is a personal, non-commercial project for learning and research. It does not host, store or distribute any video. Catalogue data comes from the public AniList API, and episodes are fetched from third-party sites that the project has no connection with. You are responsible for following the laws of your country and the terms of the services you use. If you own content and have a concern, please [open an issue](https://github.com/7HR4IZ3/Yume/issues).

## License

[MIT](LICENSE)
