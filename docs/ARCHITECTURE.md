# Architecture

Yume is one Kotlin Multiplatform module (`shared`) with three small shells (`androidApp`, `iosApp`, `desktopApp`). The UI, state, networking, storage, downloads and most of the player are common code. Platform code covers only what the OS owns: the video surface, picture-in-picture, background execution, notifications and widgets.

```
┌──────────────────────────── shared/commonMain ────────────────────────────┐
│  feature/*        Compose screens + ViewModels (home, explore, detail,    │
│                   player, library, offline, schedule, stats, you)         │
│  core/nav         Navigator: tabs + a back stack of screens               │
│  data/            AnimeRepository, PlaybackResolver, DownloadManager,     │
│                   DocStore-backed stores, subtitles, backup               │
│  data/remote      AniList GraphQL client          data/source  WatchSource│
│  domain/          Plain models (Anime, Episode, PlayRequest, …)           │
│  di/              Koin modules                                            │
└───────────────▲───────────────────────────────────────────▲───────────────┘
                │ expect / interfaces                       │
   ┌────────────┴───────────┐                  ┌────────────┴────────────┐
   │ androidMain            │                  │ iosMain                 │
   │ ExoPlayer controller   │                  │ AVPlayer controller     │
   │ Foreground download    │                  │ Background URLSession   │
   │ service, notifications │                  │ Widget sync, lifecycle  │
   └────────────▲───────────┘                  └────────────▲────────────┘
   ┌────────────┴───────────┐                  ┌────────────┴────────────┐
   │ androidApp             │                  │ iosApp (Swift)          │
   │ MainActivity, PiP      │                  │ AppDelegate, SwiftUI    │
   │ actions, App widget    │                  │ host, WidgetKit         │
   └────────────────────────┘                  └─────────────────────────┘
```

Windows and Linux follow the same pattern: `desktopMain` holds the libmpv controller and the platform services, and `desktopApp` holds the window, the keyboard shortcuts and the installers.

### Desktop layout

The pages are the same composables everywhere; two composition locals decide what they look like:

- `LocalWindowControls` is set whenever the app runs in a window, so there is a mouse and a keyboard. Hover hints (`Modifier.tip`), right-click menus (`Modifier.rightClick`), scroll bars and row arrows depend on it. It is null on phones, where none of these exist.
- `LocalDesktop` is true when that window is at least 760 dp wide. `App` then shows `DesktopShell` (sidebar, toolbar, pages) in place of the phone's tab bar. A narrower window gets the phone layout.

`SheetHost` shows the same content as a sheet on a phone, and as a menu at the pointer or a dialog on a desktop. Keys that no text field or player wants go from `desktopApp`'s `Shortcuts.kt` through `ShellCommands` to the shell or the page that is showing.

## Catalogue

`AnimeRepository` is the only thing screens ask for catalogue data. It calls the AniList GraphQL API (`data/remote`) and:

- works out the current season,
- applies the "show 18+" setting,
- shares in-flight requests between callers (`SingleFlight`),
- keeps answers for a while (`TtlCache`), so going back to a screen costs nothing.

## Playback

1. A screen asks `PlaybackResolver` to play episode *n* of a show.
2. If a copy is saved on the device, that copy always wins. Otherwise each `WatchSource` is asked in turn, and within a source each server is tried until one answers. `MiruroSource` is the current source. A new source only has to implement the small `WatchSource` interface: find the show, list episodes, return media for an episode and audio mode.
3. The result is a `PlayRequest`: streams, subtitle tracks, and intro/outro ranges.
4. `PlayerSession` is the app's single player, and it outlives the player screen. Leaving the screen for the mini player or the system popup keeps the following running:
   - picture and sound,
   - progress saving,
   - server fall-over,
   - skip handling,
   - the up-next countdown and the sleep timer.

   It drives a platform `PlayerController`: ExoPlayer on Android, AVPlayer on iOS, libmpv on Windows and Linux.

### Subtitles

Subtitles are drawn by Compose over the video while the app is on screen. The system popup can't show Compose, so for picture-in-picture on iOS `SubtitleWrapper` writes a small HLS wrapper: the original video variants plus a WebVTT subtitle rendition aligned with `X-TIMESTAMP-MAP`. The local media server serves it, and AVPlayer then shows the subtitles natively, including in the popup.

`SubtitleTranslator` translates cues in batches and caches the result. The wrapper's VTT is rewritten in place when the translation arrives.

### Picture-in-picture controls

- **Android:** `MainActivity` turns `PlayerSession.popup` into `RemoteAction`s (skip intro/outro or rewind, play/pause, next or fast-forward), delivered through a non-exported broadcast receiver.
- **iOS:** the popup's buttons are fixed by the system. Yume skips an intro automatically when the popup reaches one. If the user taps the popup's skip-forward button inside an intro or outro, the jump is extended to the end of that range. Next-track and skip commands are also exposed through `MPRemoteCommandCenter`.
- **Windows and Linux:** there is no system popup. `DesktopWindow` shrinks the app's one window to a small player that stays on top, and puts the old size and place back afterwards.

### Desktop player

`MpvPlayerController` calls libmpv through JNA. mpv draws each frame into memory and Compose draws that as an image, so the shared controls and subtitles sit on top as they do on the phones. The Windows installer packs mpv's own LGPL build, pinned by checksum in `desktopApp/build.gradle.kts`. The Linux packages depend on the distribution's libmpv.

FFmpeg, inside mpv, reads the start of every quality and every language of a stream before it shows anything, which takes about twenty seconds when there are twenty dubs. The controller therefore reads the master playlist itself and gives mpv one with only the chosen quality and language (`ChosenStream`). Picking another opens the stream again at the same moment.

## Downloads

`DownloadManager` (common) saves an HLS episode as plain files: playlists rewritten to local paths, segments, keys and subtitles.

- Segments are fetched through a `SegmentFetcher`.
  - **Android:** Ktor with a concurrency limit. Each segment is written to a `.part` file and then moved into place. `DownloadService` holds a foreground notification, so the process stays alive after the app is closed.
  - **Windows and Linux:** the same Ktor path as Android, while the app is open.
  - **iOS:** `IosBackgroundFetcher`, which uses a background `NSURLSession`. Each task records its target path in its description, so a file that finishes while the app isn't running still ends up in the right place. The app delegate forwards `handleEventsForBackgroundURLSession`.
- Downloads resume where they stopped. Files already on disk count as done, and partly processed `.raw` segments are finished on the next run.
- `StorageGuard` keeps saved episodes under the storage cap and can delete watched ones. Downloads honour the Wi-Fi-only setting through the platform network monitor.
- Saved episodes play through `LocalMediaServer`, a Ktor CIO server bound to `127.0.0.1` on a random port. AVPlayer won't open `file://` playlists, and a loopback server also lets both phone players use the same code path. On desktop, mpv opens the files directly.

## State and storage

Persistent state (settings, library, progress, history, downloads) lives in `DocStore<T>`: a `StateFlow` backed by a JSON file. All writes go through one writer coroutine that always saves the newest value and merges bursts of changes, so an older write can never land after a newer one. A write that fails is tried again until it works. `BackupManager` exports and restores these stores as a single JSON file.

## Widgets

- **Android:** `ContinueWidget` (an `AppWidgetProvider`) shows continue-watching entries.
- **iOS:** `WidgetSync` (iosMain) watches progress and publishes a small JSON snapshot. The Swift side saves it to a keychain item in a shared access group and reloads WidgetKit timelines. A keychain group is used instead of an App Group so that free developer accounts can build it. The widget links back into the app with `yume://resume/<key>` and `yume://anime/<id>`.

## Dependency injection

`di/Koin.kt` holds the common module. `AndroidModule`, `IosModule` and `DesktopModule` provide the platform pieces: `PlayerController` factories, the file system, network monitor, notifications, the `SegmentFetcher`, and so on. On iOS, `YumeIos.start()` starts Koin and the background services exactly once, from the app delegate, before any UI exists. This lets a background launch for a download finish without the UI.
