# 90s WJOL - v1 (Alpine theme test build)

A 90s car-radio simulator. Press a station button, it joins a random song already
"in progress" (random seek-in), plays to the end, then auto-advances to another
random song from the same station. No song-skip control - only station presets
and prev/next station, matching real radio.

This v1 build has **one theme (Alpine)**: frequency + station name, with a
scrolling "Artist - Song" marquee. The other 3 themes come after this core loop
is confirmed to feel right.

## 1. Get this code into a repo

1. Create a new **private** GitHub repo (e.g. `90s-WJOL`).
2. Upload everything in this zip to the repo root (so `app/`, `.github/`, `build.gradle.kts` etc. sit at the top level - not nested in an extra folder).
3. Commit to the `main` branch.

## 2. Build the APK (no Android Studio needed)

Pushing to `main` triggers `.github/workflows/android-build.yml` automatically.

1. Go to your repo's **Actions** tab.
2. Wait for the "Build 90s WJOL APK" run to go green (couple minutes).
3. Open the run → **Artifacts** → download `90sWJOL-debug-apk`.
4. Unzip it - you'll have `app-debug.apk`.

If you'd rather trigger it manually without pushing: Actions tab → "Build 90s WJOL APK" → **Run workflow**.

## 3. Install on your phone

1. Copy `app-debug.apk` to your phone (Google Drive, USB, email to yourself - whatever's easiest).
2. Tap it. You may need to allow "install from this source" once.
3. Open **90s WJOL**.

## 4. Get your songs onto the phone

YTGrab's CSV batch output already matches the folder structure this app expects - no renaming needed.

**Folder structure (exactly what YTGrab produces):**
```
WJOL/
  1995/
    Country/
      Shania Twain - Any Man of Mine.mp3
      ...
    Pop/
    Alternative Rock/
    Grunge/
    R&B/
    Hip-Hop/
  1996/
    ...
```

1. Copy your song folder (with the year subfolders) anywhere on your phone's storage - internal storage, SD card, wherever's convenient. Easiest path: plug phone into your PC via USB, drag the whole folder over in File Explorer.
2. Open the app, tap **SETUP** (bottom-right corner).
3. Tap **Choose Song Folder**, navigate to and select the folder itself (the one containing the year folders, not a year folder).
4. Pick a year.
5. Tap **Close**, then tap any station button.

The app remembers your folder choice and year between launches.

## Station Continuity (new)

Each station now tracks its own timeline in the background, even while you're
listening to a different one. Switch Country -> Pop -> back to Country and
you'll land further into whatever Country "would have" played in the
meantime - not a fresh random reroll. First time you ever tune a station
(or switch years) it's a fresh random join, same as before.

## Landscape Only (new)

The app is now locked to landscape - no portrait layout exists anymore.
Rotate your phone sideways before opening it.

## Faceplates (new)

Four themes, selectable in **SETUP**:
- **Alpine** - freq + station name + scrolling artist/song marquee
- **Kenwood** - frequency number only, nothing else
- **Panasonic** - freq + station name + live clock
- **Econobox** - bare minimum, plain number, no accent styling

## Commercials (new)

Drop a folder named **Commercials** at the top level of your song folder
(next to the year folders, not inside one):
```
<your song folder>/
  Commercials/
    Some Ad - 30 Second Spot.mp3
    Another Ad.mp3
  1990/
  1991/
  ...
```
Same naming rules as songs (`Artist - Title.mp3`), but a plain filename with
no " - " works fine too - it'll just show as "Commercial - <filename>".

Controlled in **SETUP** under Commercials: frequency (0-50% chance after
each song), max consecutive (1-3), and a separate volume from songs.

## Audio Effects

Both in **SETUP**, each with its own tunable sliders:
- **Static Interference** - noise is now layered ON TOP of the song (not a crossfade swap), so you still hear the music underneath. Sliders for volume, frequency, and min/max burst duration.
- **Lo-Fi Radio Tone** - bandpass filter + bit-crush. Intensity slider controls how strong the effect is, from barely-there to full crunch.

Both default **on**. All changes take effect almost instantly (next audio buffer).

This is the most technically fragile part of the app so far - real-time audio DSP wired into ExoPlayer's internals. If the build fails on this, paste the error and we'll adjust the specific API call.

## What to actually test

- Does the random seek-in feel convincing - like you're joining a song already playing?
- Does switching stations feel instant/clean?
- Does the scrolling artist/song marquee read okay on your screen?
- Any station with no songs shows "NO SONGS FOUND FOR THIS STATION" - that's expected if a genre folder is empty or missing for that year.

Report back anything that feels off and we'll iterate before building out the other 3 themes, commercials, and settings polish.
