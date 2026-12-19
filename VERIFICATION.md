# Release checks

Target package dev.mono.offline, version name 1.0.0, code 1, minimum API 30, target API 35.

The build uses Gradle 8.11.1, JDK 17, Android SDK 35 and R8. The local build completed testDebugUnitTest, lintDebug and assembleRelease. All seven JVM tests passed. Android Lint reported zero errors and ten warnings (nine newer dependency versions and the Android 11 backup compatibility attribute). Android backups are disabled in the manifest.

OrderTest covers unique IDs during 100 shuffles per test size including 50,000, recent-track deferral, insertion and existing-item moves, 5,000 randomized edits, selected-block moves, scoped search, Unicode titles and saved-list order. These tests exercise Kotlin data structures. They do not measure loading or playing 50,000 real MP3s.

The release was signed with a dedicated certificate and checked using apksigner verify. The merged APK has no INTERNET permission. A dependency declares ACCESS_NETWORK_STATE, which is distinct from internet access.

## Physical-device acceptance checks still required

- Test on Xiaomi Android 13 and Android 11, and a newer Android device. Test sleep, background restrictions, notification controls, audio focus, calls and disconnection with real Bluetooth earbuds.
- Check uninterrupted output and gapless transitions by ear. Play an extended session with the screen locked. Measure battery drain, memory and startup against the targets in the specification.
- Scan a real large library including damaged files, mixed scripts, missing tags, variable bitrate and embedded covers. Check rescans after moves and interrupted folder access.
- Check real-device queue transitions during rapid navigation, long selection sequences, playlist changes, system process reclamation and rotation.
- Only use disposable copies when testing permanent file deletion. Verify the provider's refusal path as well as a successful deletion.

## Release APK on Android 13

The exact signed release was installed and launched on an x86_64 Android 13 AOSP emulator running without hardware acceleration or host audio. The first boot produced System UI and media provider timeouts while the emulator initialized. The shared storage service recovered. The test used the normal Android folder picker and Music directory, with five generated one-minute MP3s in a nested samples folder. The scanner read all five titles, artists and durations. The library shuffle started playback. Android MediaSession reported state 3 (playing) and a progressing timer. Queue shuffle changed the order without changing Signal 1, the active item. Pause reported state 2 at 13,281 ms. After force-stopping the app, changing to dark mode and restarting, the queue order, paused track and elapsed position were restored. Screenshots from the emulator are in verification/. Timing on this software emulator is unsuitable for performance claims.

APK SHA-256: d7bfe4573638392bb1d0062b7c4d3317a07b72ca0e5b956af8cc4e7db95634ca

Signer certificate SHA-256: bf5e83f54fe2ed6321207117ad485e9195f25901814abd81f9146c53b568d57b

The release also passed a selection smoke test. Long-press entered selection mode, Select all and individual toggles left two tracks selected, and Save as playlist created Night with a displayed count of two. See selection.png and playlist.png.
