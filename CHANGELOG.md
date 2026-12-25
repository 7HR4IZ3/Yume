# Changelog

All notable changes to this project are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added
- Windows and Linux app, with a libmpv player, keyboard shortcuts, full screen and a small player window that stays on top.
- A desktop layout for it: sidebar, search field, two-pane settings, a week-wide schedule, right-click menus, a control bar in the player, and keyboard shortcuts throughout.

### Fixed
- Swiping back from the left edge no longer goes off by accident: it takes a clear sideways swipe, and going back twice from one swipe on Android is fixed.
- Filipino audio is no longer listed as Finnish.
- A failed write no longer stops settings, progress and downloads from being saved for the rest of the session.
- An episode queued just as the previous download finished could wait forever.
- Continue watching opens a saved episode at once when there is no connection.

## [0.1.0] - 2026-12-11

First public version.

### Added
- Catalogue from AniList: home feed, explore and browse, airing schedule, detail pages.
- HLS player for Android (ExoPlayer) and iOS (AVPlayer):
  - Sub and dub, quality and audio tracks.
  - Gestures, playback speed, sleep timer, mini player.
  - Skip intro and outro, auto-play of the next episode.
- Picture-in-picture:
  - Android: skip, play/pause and next buttons.
  - iOS: subtitles in the popup and auto-skip of intros.
- Subtitles: styling, delay, a second language, and translation on the device.
- Offline downloads with progress, pause/resume, Wi-Fi-only and a storage cap. iOS uses a background download session.
- Library, history, watch statistics, backup and restore.
- Home-screen widgets on Android and iOS.

[Unreleased]: https://github.com/7HR4IZ3/Yume/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/7HR4IZ3/Yume/releases/tag/v0.1.0
