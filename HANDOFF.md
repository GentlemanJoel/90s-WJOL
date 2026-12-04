# 90s WJOL - Handoff

## Version
Set to **2.1.2** (versionCode 8) in this zip. RepoMate bumps the number again on push (2.0.2 shipped as 2.0.3), so what lands may be one tick higher.

## What changed in this version

### Setup screen, second pass (2.1.2)
- **Faceplate list trimmed to the photo ones**, now named **Version 1** and **Version 2** so more can be added later. The four drawn faceplates (Alpine, Kenwood, Panasonic, Econobox) are **hidden, not deleted** - they stay in the code as the fallback if a picture ever fails to load, and `Theme.selectable` in `Library.kt` brings them back.
- A theme saved before it stopped being offered now falls back to Version 1 instead of leaving the phone on a faceplate Setup can't show.
- **Two columns instead of four.** A narrow 210dp strip on the left holds Song Folder, Year and Faceplate, stacked. Everything audio lives in one wide column on the right.
- **Year is now a chip sized to the year**, not a full-width bar.
- **Static, Lo-Fi and Commercials are stacked in that one wide column**, each with its own expand/collapse, and **all three start collapsed** - so the whole list is visible at a glance and you open the one you came for. Commercials gained a chevron to match the other two.
- **Menus are branded.** Material's default dropdown is a white card with black text, which looked like a different app over the faceplate. The app now sets a dark color scheme, and the year and commercials menus use a shared `BrandedMenu` in the app's slate and green.

### Head Unit 2 (2.1.1)
A second photo faceplate using the same picture, with a stripped-back glass:
- **Station and genre only** - no year, no artist, no song title, no scrolling line.
- Those two lines are centred on the glass and sized up to use the room the removed lines freed (frequency at 0.46 of the glass height instead of 0.40).
- The top-right window **always reads 90s WJOL**, on or off, instead of switching to the station name.
- Its Android Auto art drops the year too; it still shows frequency, genre and 90s WJOL.
- **Head Unit** (the original) is unchanged - both are listed in Setup and you can switch freely.

### Head Unit faceplate (2.1.0)
- A fifth faceplate, **Head Unit**, picked in Setup like the other four. Unlike the drawn themes it replaces the **whole phone screen** with a photo of a car stereo and puts the real controls on top of the pictured ones.
- Mapping: the six pictured preset buttons are the six stations (the live one glows and shows its number), the two arrow buttons are station down/up, the round power button is PWR, and the **volume knob opens Setup** - the way a real head unit opens its menu. The green glass shows frequency, year, station name and a scrolling artist/song line. The blank plate above the presets shows the station name.
- Radio off: the glass goes dark, the power ring and the whole unit dim.
- The picture is 3:1 and the phone is about 2.17:1. It is fitted to the screen's width so no control gets cropped, and the leftover strips above and below are filled by **stretching the picture's own vinyl edges**, which hides the join instead of leaving black bars.
- All positions are stored as **fractions of the source picture** in `HeadUnitArt` (`HeadUnit.kt`). Swapping in a different picture of the same unit means editing those numbers and nothing else.

### Android Auto artwork for the Head Unit theme
- Worth being clear about the limit: **Android Auto does not let a media app draw the car screen.** The car runs Google's own media layout. The only picture the app controls there is the now-playing album art, which sits in a roughly **square** slot - so the car screen's resolution isn't what the art should be shaped around.
- With the Head Unit theme selected, that square art is now built from the same photo: a **close-up of the knob, glass and first presets**, with the live station text drawn into the glass. A whole 3:1 unit shrunk into a square leaves the display far too small to read at arm's length, which is why it crops in.
- Encoded as JPEG rather than PNG - the art is photographic and crosses a binder to the car that has a 1 MB ceiling.
- The other four themes' car art is unchanged.

### Full screen
- The status and navigation bars are now hidden across the whole app. A faceplate shouldn't have a phone clock sitting on it, and it gives Setup back about 48dp of height. Swiping in from an edge still shows the bars briefly.

### Setup screen rebuilt to stop the scrolling
Measured first: a landscape column had roughly **224dp** of usable height, against **~376dp** of Static controls and **~500dp** of Lo-Fi plus Commercials. Three separate causes, so three fixes:

| Change | Height saved |
|---|---|
| On/off switch moved into each card's header instead of its own row | ~40dp per card (3 cards) |
| Sliders shortened from Material's 48dp touch target to 34dp, tighter labels | ~15dp per slider (7 sliders) |
| Min Duration + Max Duration replaced by one **range slider** | ~58dp, and min can no longer cross max |
| Commercials moved into its own column (now four columns, uneven widths) | splits the worst column |
| Hint text shortened, "Max in a row" put on one line with its 1/2/3 buttons | ~40dp |
| Status/nav bars hidden | ~48dp |

Every group should now sit on screen at once. The collapse chevrons stay as an escape valve on shorter screens.

## Files
| File | Role |
|---|---|
| `MainActivity.kt` | Phone UI, Setup, full-screen handling. Routes photo themes to `HeadUnit.kt`. |
| `HeadUnit.kt` | Photo faceplates: hotspot fractions, the full-screen composable, and the per-variant glass rules (`GlassStyle`). |
| `RadioEngine.kt` | The radio: stations, continuity, commercials, power, song loading. |
| `RadioService.kt` | Android Auto / media session: browse tree, buttons, voice, artwork. |
| `StationPlayer.kt` | Maps media buttons to radio controls; hides seek / queue. |
| `Artwork.kt` | Car album art - drawn faceplate, or the photo close-up for Head Unit. |
| `Library.kt` | Stations, years, themes, prefs keys, song and commercial caches. |
| `AudioEffects.kt` | Static and Lo-Fi DSP + settings. |
| `res/drawable-nodpi/headunit_on.webp` | **New.** The faceplate picture (374 KB). |
| `res/drawable-nodpi/headunit_edge_*.webp` | **New.** Vinyl slices that fill above and below. |

## Swapping in a new faceplate picture
1. Generate it (ComfyUI / Krea 2), keeping the unit in roughly the same place in frame.
2. Save as WebP quality ~90 to `res/drawable-nodpi/headunit_on.webp`, plus the top and bottom 40-pixel slices as `headunit_edge_top.webp` and `headunit_edge_bottom.webp`.
3. Update `IMG_W` / `IMG_H` and the measured rectangles in `HeadUnitArt` (`HeadUnit.kt`) to the new picture's pixel coordinates - they are written in source pixels and converted to fractions in one place.
4. If the new picture has an unlit variant, the off state can use it instead of the current dimming overlay; that's a small addition to `HeadUnitFaceplate`.

Keeping the PNG as-is would have cost 2.8 MB; WebP quality 90 is 374 KB for the same picture.

## Open backlog
1. Confirm Android Auto in the Traverse (the build is green and installs; in-car behavior still unconfirmed).
2. Static settings rework: "X minutes of static per hour" + burst length range. The burst range half is now built; the minutes-per-hour half is not.
3. "Check for update" button in Setup that opens the GitHub Actions page.
4. Confirm YTGrab v2.2 downloads correctly; full 10-year batch.
5. Re-encode the song library to 128 kbps (`Compress-Audio.ps1` delivered).
6. Remaining theme polish.
7. Future: 6-disc CD changer mode; an off-state picture for the Head Unit themes; more faceplate photos.

## Known bugs / untested
- 2.1.2 has not been through a GitHub Actions build yet. It was compile-checked offline against the Android 34 APIs, with the Compose UI checked against stand-in signatures - that catches type and syntax errors, not layout.
- The Setup screen was measured in a browser mock at 891x360dp: both columns fit with room to spare when the sections are collapsed. Opening all three audio sections at once will scroll, which is what collapsing is for.
- The Head Unit hotspots were measured against this exact picture; a different picture needs the numbers re-measured.
- Android Auto itself not yet confirmed tested in the Traverse.
- If Static/Lo-Fi is toggled from the car while the phone's Setup screen is open, the phone's switch won't update until Setup is reopened.
- Voice requests depend on Google recognizing the app name for a sideloaded app.

## Key decisions and naming rules
- App name **90s WJOL**, package `com.joel.wjol`. Landscape-only phone UI, full screen.
- Song folder layout: `<root>/<Year>/<Genre>/Artist - Song.mp3`; commercials in `<root>/Commercials/`.
- Genre folders: Country, Pop, Alternative Rock, Grunge, R&B, Hip-Hop.
- No song skip anywhere - only station presets and station up/down.
- Android Auto shows Google's media player; a custom car screen would need the map-surface workaround (Route C) and is not planned. The app's only picture on the car screen is the square now-playing art.
- Faceplate pictures carry no real manufacturer name, logo or wordmark.
- Photo themes share one picture and differ only in what the glass shows (`GlassStyle` in `HeadUnit.kt`). Adding a third variant is a line in that function plus an enum entry.
- Media IDs: `root`, `stations`, `years`, `station:<0-5>[@year]`, `year:<1990-1999>`, `setup`.
- Debug build (`assembleDebug`) signed with the shared keystore via secrets `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Keystore lives at `C:\Users\Joel\.androidkeys\shared-release.jks`, alias `shared`.
- Sideloaded, so Android Auto needs **Developer settings → Unknown sources** on the phone.
- Toolchain pinned: Gradle 8.9, AGP 8.5.2, Kotlin 1.9.24, compileSdk 34, Media3 1.4.1.
- Always extract update zips with PowerShell `Expand-Archive -Force` (Explorer silently skips overwrites).
