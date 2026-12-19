# Mono

A small offline MP3 player for Android. It plays the files in the folders you choose and does nothing else: no account, no streaming, no network permission.

Requires Android 11 or newer. Built with Kotlin, Jetpack Compose, Media3, Room and DataStore.

## Features

- Browse by songs, artist, album, folder or playlist, with sorting and search inside any view or across the whole library.
- Long-press to select songs or whole groups, then play, shuffle, play next, save as a playlist, share or delete the files.
- A queue that you can reorder, shuffle without losing the current track, and save as a playlist. The queue and your position survive restarts, and restoring never starts playback.
- Shuffle that avoids repeating recently heard songs.
- Media controls on the lock screen and notification, headset and Bluetooth buttons, audio focus handling.
- Light, dark and system themes, a black background option, and optional Material You or monochrome accent colours.
- Playlists keep their entries when a file goes missing and pick them up again if it comes back.

## Install

Download the latest APK from the [Releases](../../releases) page and verify it against the published SHA-256 file. Updates install over the previous version only when signed with the same key.

## Use

1. Open Mono, choose a music folder with the system picker, then tap Scan folder. More → Settings lets you add folders or change the minimum song length (30 seconds by default) before scanning.
2. Tap a song to play the list you are looking at, or use the shuffle button to play it in random order.
3. Tap the title at the bottom to open the full player. Drag the thin line in the mini player, or the slider in the full player, to seek.
4. Use the two chips at the top to change grouping and sort order. In ascending Saved order inside a playlist, selected songs can be moved up and down.
5. Rescan from More after you change your files.

Removing a song from a playlist never touches the file. Deleting files from a selection is permanent and asks first.

## Build

You need JDK 17 and Android SDK platform 35 with build-tools 35.0.0. Set `ANDROID_HOME` to the SDK, then:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

The debug APK lands in `app/build/outputs/apk/debug`. Without signing variables `assembleRelease` produces an unsigned APK. To sign locally set `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Never commit keystores or credentials.

## Releases

GitHub Actions runs tests, lint and both builds on pushes to `main`, `develop` and `release/*`, and on pull requests. Pushing a tag `v<version>` (for example `v1.0.0`) builds a signed release APK and publishes it with its SHA-256. The tag must equal `versionName` in `app/build.gradle`. Raise `versionCode` for every release.

The release job needs these repository secrets: `KEYSTORE_BASE64` (the keystore file, base64 encoded), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

## How it works

- `Data.kt` holds the Room schema, the folder scanner and the preference store. The scanner walks each granted folder through the document provider API and replaces the index in one transaction. Songs keep their play counts by document identity.
- `Playback.kt` is the media session service. It owns the player and the queue, publishes state to the UI and saves queue snapshots to Room.
- `Order.kt` has the pure queue rules (shuffle, insert, move) and is covered by unit tests.
- `MainActivity.kt` and `PlayerUI.kt` hold the screens.
- Playlists and the saved queue store song ids as a comma separated list. The Room schema is exported to `app/schemas`; any change to it needs an explicit migration.

## What Mono does not do

Streaming, network access, formats other than MP3, tag editing, an equalizer and cloud sync are out of scope.

## Testing

Unit tests cover the ordering and browsing rules. `VERIFICATION.md` records what has been tried on an emulator and the device checks that are still open.

## License

MIT. AndroidX, Kotlin and the other dependencies keep their own licenses.
