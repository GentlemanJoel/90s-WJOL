# 90s WJOL - v2.6.0

A 90s car-radio simulator. Press a station button, it joins a random song already
"in progress" (random seek-in), plays to the end, then auto-advances to another
random song from the same station. No song-skip control - only station presets
and prev/next station, matching real radio.

**New in v2.6.0:** the Setup update button now updates the app itself - it checks the latest GitHub Release, downloads the APK and opens Android's installer.
**In v2.5.0:** presets run in dial order (three stations moved: R&B 93.3, Country 100.9, Alt Rock 105.5), press-hold-release on an arrow now scans to the next station (wraps), the faceplate's vinyl surround is near-black, and the app icon was rebuilt.
**In v2.4.0:** the dial has been renumbered and every station has call
letters (98.5 WKIX, 102.7 WFLY, 99.1 WXRX, 89.7 WFLN, 95.7 WJAM, 97.9 WFLO),
with a new call-letter faceplate as the default. **Hold** an arrow instead of
tapping it and the dial rolls under a wash of static until you let go, when
it drops onto the nearest station. Commercials are about 6 dB louder than
songs now instead of 2. Static is set as a share of airtime ("4-10% of the
time") with a loudness range rather than one fixed level.
**In v2.3.0:** sound effects - a crackle on power on/off, a brief static
blip on station change, and a subtle click on the main controls - a "Check for
update" button in Setup, a new app icon built from the "90s WJOL" badge art,
and a second Setup polish pass (two-tone audio cards, a narrower left column,
a green border on the active faceplate, more breathing room around the
Commercials controls, and stepped Static Volume / Lo-Fi intensity sliders).
**In v2.2.0:** the faceplate comes off - double-tap the 90s WJOL plate to
eject it and see the empty mount behind it, tap the mount to put it back.
Commercials now run on a song count instead of odds, static is set in bursts
per five minutes (and you can hear it while you set the level), Lo-Fi can be
set per station, and there's a new bass/treble pair for taming the car's bass.
**In v2.1.3:** Setup screen text pass - labels folded into the controls
themselves, and Faceplate 1/2 swapped (the clean display is now the default
Faceplate 1), plus a fix for clipped artist/song text on the full-display faceplate.
**In v2.1.2:** Setup rebuilt into two columns with collapsible audio sections, and branded menus.
**In v2.1.1:** a second faceplate variant (station and genre only).
**In v2.1.0:** a photo head-unit faceplate that fills the whole screen,
a Setup screen that no longer scrolls, and full-screen (no status bar).
See `HANDOFF.md` for the full change list.

## Build the APK (no Android Studio needed)

Pushing to `main` triggers `.github/workflows/android-build.yml` automatically.

1. Go to the repo's **Actions** tab.
2. Wait for the "Build 90s WJOL APK" run to go green (a few minutes).
3. Open the run → **Artifacts** → download `90sWJOL-v2.6.0`, or grab the APK from the repo's **Releases** page.
4. Unzip it - you'll have `90sWJOL-v2.6.0.apk`.

After that, updates install from inside the app: **SETUP** → **Check for update**.

To trigger a build without pushing: Actions tab → "Build 90s WJOL APK" → **Run workflow**.

### Signing

If the repo has the shared keystore secrets (`KEYSTORE_B64`, `KEYSTORE_PASSWORD`,
`KEY_ALIAS`, `KEY_PASSWORD` - same values as the other apps), every APK is signed
with that key and installs over the previous one. Without them the build still
works, but each APK gets a throwaway key and you must uninstall before updating.

## Songs on the phone

YTGrab's CSV batch output already matches the folder structure - no renaming needed.

```
<your song folder>/
  Commercials/          (optional, flat folder of ads)
  1995/
    Country/
      Shania Twain - Any Man of Mine.mp3
    Pop/
    Alternative Rock/
    Grunge/
    R&B/
    Hip-Hop/
  1996/
    ...
```

In the app: **SETUP** → **Choose Song Folder** → select the folder that contains
the year folders. The app remembers the folder, year, and station.

## Android Auto (new)

The car screen shows Android Auto's own media player (Google doesn't let apps
draw custom screens there), wired up as a radio:

| In the car | What it does |
|---|---|
| **Stations** tab | 6 preset tiles - tap one to tune in |
| **Year** tab | Switch every station to a different year |
| Now playing | Song + artist, station line, faceplate artwork |
| Skip back / skip forward (screen and steering wheel) | Station down / station up |
| Play / pause | PWR on / off |
| Static / Lo-Fi buttons | Turn each effect on or off |
| Voice (if Google recognizes the app) | "Hey Google, play grunge on 90s WJOL" or "play 104.9 from 1994 on 90s WJOL" |

There's no seek bar and no queue - it's the radio. The phone and the car always
show the same station; change it on either one.

Because the APK isn't from the Play Store, Android Auto only lists it after you
turn on **Unknown sources** in Android Auto's developer settings (one-time; see
the setup checklist).

## Power button (changed)

PWR now pauses the player instead of muting it. It sounds the same: the station
keeps "broadcasting" on the real clock while off, and turning it back on lands
at the live position. Pausing from the car, unplugging the phone, or another
app taking the audio all count as turning the radio off.

## Station continuity

Each station tracks its own timeline in the background, even while you're
listening to a different one or the radio is off. Switch Country → Pop → back
to Country and you land further into whatever Country "would have" played in
the meantime. First time you tune a station (or switch years) it's a fresh
random join.

## Stations

| Preset | Dial | Call | Genre |
|---|---|---|---|
| 1 | 89.7 | WFLN | Grunge |
| 2 | 93.3 | WJAM | R&B |
| 3 | 97.9 | WFLO | Hip-Hop |
| 4 | 100.9 | WKIX | Country |
| 5 | 102.7 | WFLY | Pop |
| 6 | 105.5 | WXRX | Alt Rock |

The numbers and call letters are cosmetic - the folder names on disk are
unchanged, so renumbering the dial never touches the song library.

## Seek

A **tap** on an arrow steps one station. **Press, hold for a moment and
release** and the dial scans by itself, with static over the top, and stops on
the next station in that direction. It wraps at both ends of the band (66.6 to
107.9). Press an arrow mid-scan to stop it.

## Faceplates

Three faceplates, selectable in **SETUP** (the car artwork follows the same
theme). Same photo, same controls - they differ only in what the glass shows:

- **Faceplate 1 (default)** - a photo of a car stereo filling the screen, with the real
  controls sitting on the pictured ones. The six pictured preset buttons are the
  six stations, the arrows change station (hold and release to scan), the round button is
  power, and **pressing the volume knob opens Setup**. The glass shows the
  frequency and the station's **call letters**, and the top-right window
  always reads 90s WJOL.
- **Faceplate 2** - the same glass with the genre on the second line instead.
- **Faceplate 3** - the same picture and controls, but the glass shows everything:
  frequency, year, station name and a scrolling artist/song line.

Either one comes off: **double-tap the 90s WJOL plate** to eject the faceplate
and expose the empty mounting cage (which turns the radio off), then **tap the
mount** to slide it back on.

- **Alpine** - freq + station name + scrolling artist/song marquee
- **Kenwood** - frequency number only
- **Panasonic** - freq + station name + live clock
- **Econobox** - bare minimum, plain number, no accent styling

## Commercials

Put a folder named **Commercials** at the top level of your song folder (next to
the year folders). Same naming rules as songs; a plain filename works too.
Controlled in **SETUP**: frequency (0-50% chance after each song), max
consecutive (1-3), and a separate volume.

## Audio effects

Both in **SETUP**, also toggleable from the car:
- **Static Interference** - noise bursts layered on top of the song. Sliders for volume, frequency, and min/max burst duration.
- **Lo-Fi Radio Tone** - bandpass, bit-crush, sample-hold and drive. Intensity slider.

## Landscape and full screen

The phone screen is locked to landscape, and the status and navigation bars are
hidden. Swipe in from an edge to see them briefly.
