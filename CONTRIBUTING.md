# Contributing to Yume

Thanks for helping out. This guide covers how to set up the project, the conventions it follows, and what a good pull request looks like.

## Before you start

- **Bugs:** open an issue with the bug report template. Include the platform, the device and OS version, and steps to reproduce.
- **Features:** open an issue first so we can agree on the approach before you write code. Small fixes can go straight to a pull request.
- **Security problems:** don't open a public issue. See [SECURITY.md](SECURITY.md).

## Setup

Follow [Getting started](README.md#getting-started) in the README. In short, you need JDK 21 and Android Studio for Android, plus Xcode and XcodeGen for iOS. The desktop app needs only JDK 21, and libmpv on Linux.

## Where code goes

Yume shares as much as possible. Before adding platform code, check whether it can live in `shared/src/commonMain`.

| Kind of change | Location |
| --- | --- |
| Screens, view models, UI components | `shared/src/commonMain/.../feature/` and `core/ui/` |
| Data, networking, storage, downloads | `shared/src/commonMain/.../data/` |
| Models | `shared/src/commonMain/.../domain/` |
| Platform APIs (player, files, notifications) | An `expect`/interface in `commonMain`, implemented in `androidMain`, `iosMain` and `desktopMain` |
| Android entry point, PiP actions, widget | `androidApp/` |
| iOS app delegate, WidgetKit | `iosApp/` (Swift) |
| Desktop window, shortcuts, installers | `desktopApp/` |

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains the main flows.

## Conventions

- **Kotlin style:** the official Kotlin code style (`kotlin.code.style=official`), with 4-space indent and no wildcard imports.
- **Dependencies:** add versions to `gradle/libs.versions.toml` and reference them as `libs.*`. Don't hard-code versions in build files.
- **DI:** register new services in `di/Koin.kt` (common) or the platform modules (`AndroidModule`, `IosModule`, `DesktopModule`).
- **Comments:** explain *why*, not *what*, especially for platform quirks. A note like "AVPlayer will not open a file:// playlist" saves the next person an afternoon.
- **iOS project:** edit `iosApp/project.yml`, not the generated `.xcodeproj` (that one is git-ignored). Run `xcodegen generate` after changing it.
- **Strings in the UI:** keep them short, plain and consistent with the screens around them.

## Tests

- Add or update tests in `shared/src/commonTest` for logic changes. Use `androidUnitTest` only for tests that need the JVM.
- Tests must not touch the network. Use Ktor's `MockEngine`, the recorded fixtures, or Okio's `FakeFileSystem`.
- Run them before pushing:

  ```sh
  ./gradlew :shared:testDebugUnitTest :androidApp:assembleDebug
  ```

## Pull requests

1. Fork the repo and create a branch from `main` (`fix/player-seek`, `feat/anilist-login`, …).
2. Keep each PR focused on one change. Unrelated refactors belong in separate PRs.
3. Write commit messages in the imperative mood: "Add subtitle offset", not "Added subtitle offset".
4. Fill in the PR template. Add screenshots or a short recording for UI changes, ideally on both platforms.
5. CI must pass.

By contributing, you agree that your contributions are licensed under the [MIT License](LICENSE).
