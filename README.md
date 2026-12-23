# Mono

A small offline MP3 player for Android. It plays the files in the folders you choose and does nothing else: no account, no streaming, no network permission.

Requires Android 11 or newer. Built with Kotlin, Jetpack Compose, Media3, Room and DataStore.

## Features

- Browse by songs, artist, album, folder or playlist, with sorting and search inside any view or across the whole library.
- Long-press to select songs or whole groups, then play, shuffle, play next, add to a playlist, share or delete the files.
- An add button for the playing song and for any selection, which shows the playlists that already have it.
- A queue that you can reorder by dragging, shuffle without losing the current track, and save as a playlist. The queue and your position survive restarts, and restoring never starts playback.
- Shuffle that avoids repeating recently heard songs.
- Media controls on the lock screen and notification, headset and Bluetooth buttons, audio focus handling.
- Light, dark and system themes, a black background option, and optional Material You or monochrome accent colours.
- A handle at the edge of long lists that crosses the whole library in one drag.
- Playlists keep their entries when a file goes missing and pick them up again if it comes back.

## Install

Download the latest APK from the [Releases](../../releases) page and verify it against the published SHA-256 file. Updates install over the previous version only when signed with the same key.

## Use

1. Open Mono and choose a music folder with the system picker. Mono scans it right away. More → Settings lets you add or forget folders, restore lost access and change the minimum song length (30 seconds by default).
2. Tap a song to play the list you are looking at, or use the shuffle button to play it in random order.
3. Tap the title at the bottom to open the full player. Drag the thin line in the mini player, or the seek bar in the full player, to seek. In the full player the queue scrolls with the player, which collapses into a bar at the top; tap the song title to centre the playing song in the queue. Long-press a queue song to select it, then drag the handles to reorder, or remove the selection, add it to a playlist or share it. The add button next to the title puts the playing song in a playlist. In landscape the player and the queue sit side by side.
4. Use the two text buttons at the top to change grouping and sort order. In ascending Saved order inside a playlist, long-press a song and drag the handles to reorder. Move up and Move down in the selection menu do the same without dragging.
5. Rescan from More after you change your files.

Removing a song from a playlist never touches the file. Deleting files from a selection is permanent and asks first.

## Build

You need JDK 17 and Android SDK platform 35 with build-tools 35.0.0. Set `ANDROID_HOME` to the SDK, then:

```sh
./gradlew spotlessCheck testDebugUnitTest lintDebug assembleDebug assembleRelease
```

The debug APK lands in `app/build/outputs/apk/debug`. Without signing variables `assembleRelease` produces an unsigned APK. To sign locally set `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Never commit keystores or credentials.

## Releases

Three workflows run on GitHub Actions, with every action pinned by commit.

- `verify` checks formatting, runs the unit tests, lints both variants, builds both APKs, checks that the release APK is under 15 MB and asks for no network permission, and checks that the exported Room schema is committed. It writes test, lint and size tables to the run summary.
- `smoke` installs the debug APK on an emulator, opens it, kills it, opens it again, and fails on a crash, an ANR or a lost foreground.
- `Android CI` runs both on pushes to `main`, `develop` and `release/*`, and on pull requests.

Pushing a tag `v<version>` runs `Release`: verify, then smoke on API 30, 34 and 36, then a signed build, then a separate publish job. The tag must equal `versionName` in `app/build.gradle.kts`, point at the checked-out commit and be on `main`. The APK is signature-checked, attested and published with its SHA-256; an existing release is never overwritten. Raise `versionCode` for every release.

The release needs these repository secrets: `KEYSTORE_BASE64` (the keystore file, base64 encoded), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

## How it works

One Gradle module, four packages under `dev.mono`:

- `core` is pure Kotlin with no Android imports: queue operations, browsing and search, selection, the play-count rule and text folding. It runs in plain JVM unit tests.
- `data` holds the Room database (`roots`, `songs`, `root_songs`, `playlists`, `playlist_items`, `queue_items`, `playback_state`), the settings store, the scanner and the library repository. A scan stages its result in memory and commits it in one transaction, so a cancelled or failed scan keeps the previous index. Only entries confirmed missing become unavailable.
- `playback` is a Media3 session service that owns the player. The UI talks to it through a `MediaController` and a few custom session commands. The live player timeline is the queue, and a snapshot of it is saved so the queue comes back paused after the process dies.
- `ui` holds the Compose screens and the view models that expose `StateFlow`.

The Room schema is exported to `app/schemas`; any change to it needs an explicit migration.

## What Mono does not do

Streaming, network access, formats other than MP3, tag editing, an equalizer and cloud sync are out of scope.

## Testing

All tests are in `app/src/test` and run with `./gradlew testDebugUnitTest`. Those for `core` are plain JVM tests: queue, browsing, sorting, selection, text folding and play-count rules. `PlaybackTest` runs the real playback service and `ScreensTest` drives the real activity by touch, both on Robolectric, which downloads its Android runtime on first use. Bluetooth, audio focus and the lock screen itself still need a check on a phone.

## License

MIT. AndroidX, Kotlin and the other dependencies keep their own licenses.
