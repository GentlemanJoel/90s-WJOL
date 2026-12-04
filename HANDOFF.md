# 90s WJOL - Handoff

## Version
**2.0.0** (versionCode 2) - first Android Auto build.

## What changed in this version
- **Android Auto support.** New `RadioService` (Media3 `MediaLibraryService`) that Android Auto connects to:
  - Browse tabs: **Stations** (6 preset tiles) and **Year** (1990-1999).
  - Now playing: song, artist, "101.5 Grunge · 1994" line, and faceplate artwork drawn in the chosen theme (`Artwork.kt`).
  - Skip back / forward (screen + steering wheel) = station down / up. Play / pause = PWR.
  - Custom buttons: **Static** and **Lo-Fi** on/off (icons change with state).
  - Voice search: matches station names, genres, frequencies and a 1990-1999 year in the spoken request.
  - No seek bar, no scrubbing, no queue (`StationPlayer.kt`).
- **Background playback.** Playback lives in the media service, so it keeps going with the screen off or other apps open (media notification appears). This was a backlog item.
- **One shared engine.** The radio engine moved out of the phone UI into `RadioEngine.kt` (one per app process). Phone and car always show and control the same station, year, and power state.
- **PWR = pause, not mute.** Stations keep running on the real clock while off; turning on lands at the live position. Unplugging / Bluetooth disconnect / another app taking audio also turns the radio off.
- **Remembers the last station** between launches (year and folder were already remembered).
- **Version shown** next to SETUP on the setup screen.
- **Build:** GitHub workflow now signs with the shared keystore when the repo secrets exist, and names the artifact `90sWJOL-v<version>`.
- Also includes the earlier, never-pushed updates: power button, full-screen Setup, stronger Lo-Fi, softer static.

## Files
| File | Role |
|---|---|
| `MainActivity.kt` | Phone UI only (faceplates, presets, Setup). Talks to the engine. |
| `RadioEngine.kt` | The radio: stations, continuity, commercials, power, song loading. |
| `RadioService.kt` | Android Auto / media session: browse tree, buttons, voice, artwork. |
| `StationPlayer.kt` | Maps media buttons to radio controls; hides seek / queue. |
| `Artwork.kt` | Draws the now-playing faceplate picture. |
| `Library.kt` | Stations, years, themes, prefs keys, song and commercial caches. |
| `AudioEffects.kt` | Static and Lo-Fi DSP + settings. |
| `res/drawable-nodpi/station_tile_*.png` | Station tiles for the car's browse grid. |
| `res/drawable/ic_static_*.xml`, `ic_lofi_*.xml` | Car button icons. |
| `res/xml/automotive_app_desc.xml` | Declares a media app to Android Auto. |

## Open backlog
1. Confirm this build is green and test it on the phone and in the Traverse.
2. Static settings rework: "X minutes of static per hour" + burst length range (logged, not built).
3. "Check for update" button in Setup that opens the GitHub Actions page.
4. Confirm YTGrab v2.2 downloads correctly; full 10-year batch.
5. Re-encode the song library to 128 kbps (`Compress-Audio.ps1` delivered).
6. Remaining theme polish.
7. Future: 6-disc CD changer mode; image faceplate overlay (Krea2 tests).

## Known bugs / untested
- Not yet built on GitHub Actions. It was compile-checked offline against the Android 34 and Media3 1.4.1 APIs, but the Compose UI was only checked against stand-in signatures.
- Not yet tested in a car.
- If Static/Lo-Fi is toggled from the car while the phone's Setup screen is open, the phone's switch won't update until Setup is reopened.
- Voice requests depend on Google recognizing the app name for a sideloaded app.

## Key decisions and naming rules
- App name **90s WJOL**, package `com.joel.wjol`. Landscape-only phone UI.
- Song folder layout: `<root>/<Year>/<Genre>/Artist - Song.mp3`; commercials in `<root>/Commercials/`.
- Genre folders: Country, Pop, Alternative Rock, Grunge, R&B, Hip-Hop.
- No song skip anywhere - only station presets and station up/down.
- Android Auto shows Google's media player; the custom faceplate stays on the phone (Route A). A custom car screen would need the map-surface workaround (Route C) and is not planned.
- Media IDs: `root`, `stations`, `years`, `station:<0-5>[@year]`, `year:<1990-1999>`, `setup`.
- Debug build (`assembleDebug`) signed with the shared keystore via secrets `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Sideloaded, so Android Auto needs **Developer settings → Unknown sources** on the phone.
- Toolchain pinned: Gradle 8.9, AGP 8.5.2, Kotlin 1.9.24, compileSdk 34, Media3 1.4.1.
- Always extract update zips with PowerShell `Expand-Archive -Force` (Explorer silently skips overwrites).
