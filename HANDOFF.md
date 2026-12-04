# 90s WJOL - Handoff

## Version
**2.0.2** (versionCode 4) - Setup screen redesign + commercial preview.

## What changed in this version (2.0.2)
- **Setup screen decluttered**, to fit more on screen without scrolling:
  - **Year** is now a single-line dropdown instead of a 2-row button grid.
  - **Song Folder** control is now one compact row (label + Change/Choose button) instead of stacked text + full-width button.
  - **Faceplate theme** picker is now a horizontal row of 4 compact chips instead of 4 stacked full-width buttons.
  - **Static Interference** and **Lo-Fi Radio Tone** cards now have their own collapse/expand chevron in the header, independent of their on/off switch - so you can tuck away an enabled effect's sliders without turning it off.
- **Preview a commercial** button added inside the Commercials card in Setup - plays a random ad from your Commercials folder through a separate one-off player, so you can audition ads without it touching the radio's own playback or station continuity.
- Only `MainActivity.kt` and `app/build.gradle.kts` changed - everything else (engine, Android Auto service, audio effects, artwork) is untouched.

## What changed in 2.0.0 / 2.0.1 (for reference)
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
1. Confirm Android Auto itself in the Traverse (build is green and installs fine; in-car behavior not yet confirmed).
2. Static settings rework: "X minutes of static per hour" + burst length range (logged, not built).
3. "Check for update" button in Setup that opens the GitHub Actions page.
4. Confirm YTGrab v2.2 downloads correctly; full 10-year batch.
5. Re-encode the song library to 128 kbps (`Compress-Audio.ps1` delivered).
6. Remaining theme polish.
7. Future: 6-disc CD changer mode; image-based faceplate overlay (Krea 2 prompt drafted, no code started - see below).

## Image faceplate overlay - design notes so far (not built)
- Target art: a vintage single-DIN head unit (Alpine/Kenwood-inspired, no real brand names/logos) set into a black vinyl dashboard background, full S26 Ultra landscape frame (1440x3120 native, ~19.5:9).
- Generation plan: ComfyUI + Krea 2, generate at 1456x672 (same aspect ratio, comfortable size for the model), then upscale to the exact 3120x1440 target.
- Buttons/display must be generated **blank** (no text/numbers baked in) - the app draws real labels and the LCD text on top in Compose at render time, since diffusion models render small text badly.
- Not wired into the app yet: there is no image-based faceplate slot today (`Faceplate` composable and `Artwork.kt` draw everything live via Canvas). Turning a finished image into an actual faceplate is a separate, not-yet-scoped build.

## Known bugs / untested
- 2.0.2 (this version) has not been through a GitHub Actions build yet - next push will be its first real build/install test.
- Android Auto itself not yet confirmed tested in the Traverse.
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
