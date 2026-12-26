# Offlineify

A starter Android offline music player built with Kotlin, Jetpack Compose and AndroidX Media3.

## Included in this starter
- Dark custom UI with Home, Library and Playlists tabs
- Import multiple audio files through Android's document picker
- Import an entire folder tree (including subfolders where the provider exposes them)
- Playback queue, previous/next, play/pause
- Repeat off / repeat all / repeat one
- Shuffle
- MediaSessionService for background playback and system media controls

## Build an APK
1. Install Android Studio (latest stable) and Android SDK Platform 35.
2. Open this folder in Android Studio.
3. Let Gradle sync finish.
4. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. The debug APK is normally at `app/build/outputs/apk/debug/app-debug.apk`.

## Notes / next steps
This is a functional starter, not a finished Play Store release.
- Playlists are currently session-only and need local persistence (Room/DataStore).
- Imported track metadata currently uses the filename as the title; add MediaMetadataRetriever for artist, album and duration.
- Add a proper Now Playing screen with seek slider, album art extraction and queue management.
- Test folder import on the target phone: some Android document providers expose nested folders differently.
- For Android 13+, request notification permission at runtime if you want the media notification to appear consistently.
- Add app icon, privacy policy and release signing before distribution.
