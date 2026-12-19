# Mono 1.0.0

A local MP3 player for Android 11 and newer. Kotlin, Compose, Media3, Room and DataStore. No network permission, remote artwork lookup or scheduled scanner.

## Start listening

1. Choose a folder with the Android system picker and grant access. For multiple roots, open More → Settings → Add folder. Prefer a local Music directory.
2. Tap Scan folder. On later visits use More → Rescan. The minimum length defaults to 30 seconds. Change it in Settings before scanning to include shorter clips.
3. Tap a song for sequential playback or use the crossed arrows to start the displayed collection in a random order.
4. Tap the song title at the bottom to expand the player. Drag the thin line to seek. The queue continues in a circle. Its shuffle command preserves the current track. Repeat one stays on until toggled.
5. The leftmost value changes grouping and the adjacent value selects sort order. Open an artist, album, folder or playlist by tapping its name. Search the current view or check Search all music.
6. Long-press a row to select. In selection mode, tap the circles beside groups or open groups and tap individual tracks. Play and Shuffle replace the queue. Play next inserts the selection, moving existing entries. Use More to save, share or permanently delete selected files.
7. For saved lists, choose Playlist from the group menu. Open a playlist and use More to rename or delete it. In ascending Saved order, select tracks and use Move up or Move down. Removing entries preserves the original files. The expanded player also offers Save queue as playlist.

## Build

Install JDK 17 and Android SDK platform 35 with Build Tools 35.0.0, and point ANDROID_HOME at the SDK. With network access for the first dependency download, run:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

The debug APK is app/build/outputs/apk/debug/app-debug.apk. Without signing variables, assembleRelease produces an unsigned APK. To sign locally set KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD. Never commit keystores or credentials.

## Releases

GitHub Actions runs tests, lint and both builds on every push to main, develop and release/*, and on pull requests. Pushing a tag v followed by the version in app/build.gradle (for example v1.0.0) builds a signed APK and publishes it as a GitHub release with its SHA-256. The tag must match versionName. Configure these repository secrets first: KEYSTORE_BASE64 (the keystore file, base64 encoded), KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD.

Updates must be signed with the same key and carry a higher versionCode. Installing a build signed with a different key requires uninstalling first, which erases local data including playlists.

## Not goals

No streaming or network access, no formats other than MP3, no tag editing, no equalizer, no cloud sync.

## Design

- Data.kt manages the Room schema, manual recursive folder traversal and transactional index replacement. Files retain metadata and play counts by document identity. Moves across providers can change identity. Unavailable references stay in saved lists and reappear if the same document becomes available.
- Playback.kt owns the service, live ExoPlayer timeline and MediaSession. The Compose activity uses an in-process service binding. External transport buttons use the session. A conflated stream saves queue snapshots to Room. Restoration never initiates playback.
- Order.kt contains the pure ordering rules. A manual shuffle defers recently visited IDs when alternatives exist. Repeated manual shuffles can return previously heard tracks.
- MainActivity.kt hosts browsing, preferences, selection, sharing and file deletion. PlayerUI.kt renders the mini player and expanded player. Storage and playback use app-local data only.
- Version 1 stores ordered playlist and session IDs as a compact comma-separated field in Room, with one preference record for selected roots. Exported Room schema is under app/schemas. Add explicit migrations for future changes.

## Distribution

Project code uses the included MIT license. AndroidX, Kotlin and other dependencies retain their respective licenses. See VERIFICATION.md for tested behavior and remaining device checks.
