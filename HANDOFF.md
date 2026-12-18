# 90s WJOL - Handoff

## Version
Released: **2.15.0**. On `dev`, not yet released: **2.15.1** (versionCode 25), which ships with the next update. 2.14.0, 2.14.0, 2.13.1, 2.13.0, 2.12.0 and 2.11.0 are released on GitHub. RepoMate bumps the number again on push, so what lands may be one tick higher.

## What changed in this version

### 2.15.1 bug fix (on dev, ships with the next update)
- Model faceplates: the picture layer was clamped to the screen width (the unit-fit scale makes the picture wider than the screen), so the base art was squeezed and shifted left while the live display, LEDs and touch spots were not. The picture box now uses `wrapContentSize(unbounded = true)`.

### Gallery, surrounds, receivers and Setup polish (2.15.0)
- **Gallery**: sections start collapsed, larger fonts, no title. Header = thick drawn caret (`BackCaret` in `SetupTheme.kt`, teal), SELECT, Surround dropdown, and (only when the original unit is active) a **Style** dropdown holding glass 1/2/3, dash and preset-key style (moved out of Setup). Original unit renamed "90s WJOL Original". Thumbnails are 760 px wide (original gets `fpm_original_thumb.webp`) to cut scroll cost on the Traverse screen.
- **Setup**: back arrow is the same drawn caret (pink); Check for update has no icon (all updater labels are text only); the Faceplate button shows only "Faceplate" and an arrow; more space around Song Folder / Year / Faceplate. Collapsed cards are taller; an open card keeps its header pinned under the stripe while its body scrolls (`SubCard` + `LocalPanelTop`).
- **Faceplates**: every plate is now scaled by its UNIT so it nearly touches both screen edges (`FpModel.fit`). DELCOR removed (`tools/faceplates/models/delcor.py` kept; name free to reuse). KORVAN, ZENTRIX, AURALINE: eject key replaced by a **YEAR** key (hides or shows the year on the glass, saved per model as `fpm_noyear_<id>`); ZENTRIX knob, seek keys and label centered in the right zone. KYOTEX is now a full-screen receiver (2172 x 1000, unit = whole picture, no eject, no mount); `headunit_dd_mount.webp` deleted. SONARA keeps eject and has no YEAR key yet.
- **Surrounds**: Dash panel removed (saved "DASH" falls back to glossy). New **Rounded inset** and **Stepped bezel**: the plate shrinks a little (`surroundPad`) and a recessed rounded pocket with a shaded lip is drawn around it. Gray and dark vinyl now cut the hole at the original unit's real rectangle, so the black picture margin no longer shows.

### Setup/gallery/engine pass, session 1 of the faceplate program (2.14.0)
- **Gallery** (`FaceplateGallery.kt`): three collapsible sections: Radio units (original unit), CD changers (SONARA), Home receivers (KORVAN, ZENTRIX, AURALINE, KYOTEX, DELCOR). Subtle 1 dp divider between sections. Teal back button is now a small back arrow. **Surround** is a compact dropdown next to the title. Tap-zone order = flat Radio, CD, Home order.
- **HALOTEK removed** (FpModels regenerated with 6 models, `fpm_halotek_*` drawables deleted; `tools/faceplates/models/halotek.py` kept). A saved "halotek" falls back to the original unit.
- **Setup**: background of dimmed Saved-by-the-Bell shapes (`bellBackdrop` in `SetupTheme.kt`, on the root and on SectionPanels). Header: pink back arrow at far left (replaces CLOSE), logo, then Setup / version / Check for update spread out with thin vertical dividers (`HeaderDivider`).
- **Engine hooks for the art sessions**: `FpStyle.HAZY` (empty set now; hazy ids get a softer, blooming backlight in `ModelFaceplate.kt`); `peeled_sticker()` in `fpkit.py` (crooked paper 90s WJOL sticker with a peeled corner). Any key can be the SETUP key per model spec.
- **Session plan**: S2 Consolidated CAE-200, General Vehicle GVS-410, Allentown AX-7290, Kenvox KX-1430 (Opus 5.5 high); S3 Kenvox KC-986, Sonavox SX-370, Allentown AV-7843, Tensonic JX-1100; S4 flip-down SX-550 (Fable 5.2 or Opus); S5 Kenvox XB-11, Zentrix ZX-8650, tall double-DINs. Names Allentown/Tensonic/Denmark are my reading of Joel's picks; unconfirmed.

### 2.13.1 bug fix
- After switching faceplates, touch boxes kept the old model's key actions (Compose reused the boxes by position, so the key at the same list index fired the old model's function; e.g. EJECT opened Setup). Touch targets and levers in `ModelFaceplate.kt` are now wrapped in `key(model.id)`.

### Setup polish, faceplate gallery, tap zones, surrounds, art pass (2.13.0)

- **Setup header**: logo 24 -> 32 sp; Check for update is smaller (10 sp, 0.5 dp border, no icon); CLOSE is smaller (11 sp) with 7 dp above the stripe. **Year menu** is 84 dp wide with centered years. **Toggles** (`SetupSwitch` in `SetupTheme.kt`) are 38 x 22 dp, dark track, violet border, gray thumb; pink border and thumb when on.
- **Faceplate gallery** (`FaceplateGallery.kt`): Setup > left column > **Faceplate** button opens a screen under the header + stripe. Two-column grid of large pictures with brand and model, ACTIVE tag, pink highlight, **SELECT** (enabled when a different unit is highlighted) and **BACK**. Picking SONARA with no discs assigned closes the gallery and opens the CD Changer card (`CdChangerCard(startOpen = true)`); the SONARA tile says "6 discs empty, tap to set up". The old tile list is gone from Setup. Gallery order = original unit, then `FpModels.all` order.
- **Hidden tap zones** (`FaceplateTapZones`): a row of invisible zones along the bottom of the screen, height = the black strip under the unit (min 34 dp). Zone 1 cycles to the next faceplate; zones 2..N+1 jump to one faceplate each in gallery order. They only call `chooseFaceplate`, which never switches the source to CD; leaving SONARA forces the radio back (`onFaceplateModelChanged`). Not drawn, no sound.
- **Surround picker** (`Surround.kt`, in the gallery): Glossy black (current, draws nothing), Gray vinyl, Dark gray vinyl, Dash panel (small heating/cooling buttons and a vent slot in the band under the unit). Drawn in code over everything outside a rounded hole at the unit, with a tiny repeating grain; no new pictures. Pref `surround`. Applies to every model and to the original unit when its layout is the black one.
- **Art**: KORVAN strip, function and seek keys larger with bright legends; ZENTRIX right-hand keys (168 x 82) and seek keys larger, brighter legends; AURALINE nine keys 172 x 78 with 29 px legends. KYOTEX unchanged except the badge. **90s WJOL badge** (`wjol_badge` in `fpkit.py`) on every model, styled per model; the glass shows "90s WJOL" in the message row whenever it is not in song mode.
- **New 7th faceplate: DELCOR DC-190** (`tools/faceplates/models/delcor.py`): plain 1990 factory radio, gray plastic, small LCD with chunky digits and an uneven amber backlight, cassette slot, stubby keys, paper WJOL sticker. No ILLUM key; default light amber.
- **Original unit**: the dark smear under (and left of) the settings knob is removed from `headunit_k_on/off.webp` (inpaint + brushed-metal patch).
- Gallery state, `chooseFaceplate` (single path for Setup, gallery, tap zones) and the surround overlay live in `MainActivity.kt`.

### CD changer: SONARA CD-6 faceplate (2.12.0)

A sixth model, **SONARA CD-6** (black stack unit, multicolor VFD, `VFD` glass kind). Select it in Setup > Faceplate model. It is the only faceplate with the changer; picking any other model puts the unit back on the radio.

**Using it**
- **SRC** key switches TUNER / CD. In CD the preset keys **1-6 are the six discs**; in TUNER they are the stations as before. The radio stays one key away, and its stations keep their own timelines while a disc plays.
- **Seek keys** = track down / up (tap; down within the first 3 s of a track goes to the previous one, later it restarts the track). **Hold** = fast search (short audible snippets every 140 ms, forward or back); release to resume. At the end of a track it rolls into the next.
- **RPT** cycles off / repeat disc / repeat track. **RDM** = random track within the disc. At the end of a disc the changer moves on to the next loaded disc (wraps), unless RPT is on.
- Each disc remembers its track and position (also across restarts). Power off keeps them.
- DISP mode 4 shows the clock. The row at the bottom scrolls `artist - title`.
- Android Auto: a third tab **CD Changer** (only while SONARA is selected) lists Disc 1-6; skip next/previous = track up/down while on CD. Picking a station or year in the car goes back to radio.

**Albums**: `<song folder>/CDs/<album>/*.mp3`, one subfolder per album, played in natural file-name order. Names like `01 - Title.mp3`, `01. Title.mp3` or `Artist - Title.mp3` are parsed (leading track number removed; an album folder named `Artist - Album` supplies the artist). Setup > **CD Changer** card (only while SONARA is selected) assigns an album to each disc with a dropdown, plus **Rescan CDs folder**.

**Sound**: in CD mode Static and Lo-Fi are bypassed completely (`RadioEffects.cdMode`); no commercials. Tone, EQ, LOUD, MONO still apply.

**Scratched disc** (Setup > CD Changer > Scratched disc, off by default): `CdDamageProcessor`, first in the chain. Works like the static sliders: **Damaged time** (share of every 5 minutes, 0-30%), **Glitch length** (0.05-5 s), **Harshness**. Events: ticks (clicks), gating (chopped sound), skip (the last 30-180 ms repeats), crunch (digital hash). Higher harshness shifts the mix toward skip and crunch.

**Code**: `RadioEngine` has `source`, `cdSlot`, `cdAlbums`, `cdTrack`, `cdTrackCount`, `cdRepeat`, `cdRandom`, `cdSearchDir`, `cdUnit`; `setSource`, `selectDisc`, `setCdAlbum`, `cdStepTrack`, `cdAutoNext`, `startCdSearch`. `selectStation` and `stepStation` are source-aware, so Android Auto and the steering wheel work with no changes. New `CdCache` in `Library.kt`, `CdSetup.kt` (Setup card), `VFD` glass in `FpDisplays.kt`, `tools/faceplates/models/sonara.py`. New prefs: `source`, `cd_slot`, `cd_album_<n>`, `cd_trk_<n>`, `cd_pos_<n>`, `cd_repeat`, `cd_random`, `fx_cd_dmg*`. Audio chain is now CdDamage -> Static -> Lo-Fi -> Tone -> FaceEq -> CommercialGain -> SpectrumTap.

### Model faceplates: five new head units (2.11.0)

Setup > **Faceplate model** now lists the original unit ("90s WJOL") plus five new ones. Each is a different fake brand with its own look, display, accent color and extra keys. All sit on the same black surround. The Faceplate 1/2/3, size and preset chips only show for the original unit.

| Model | Style | Glass | Default light | Specials |
|---|---|---|---|---|
| **KORVAN KX-7190** | Black + chrome, Alpine-style cassette deck | `SEG7` red/orange LED digits + dot line | Ember | Animated cassette reels, TREB/BASS levers (drag, tap to jump, double-tap to center), REV key |
| **ZENTRIX ZX-6000** | Brushed silver, Pioneer-style | `GFX` low-res pixel graphic: big dot digits, retro sunset scene, 12-band spectrum | Blue | Spectrum bars with falling peaks, pixel grid overlay |
| **AURALINE AL-390** | Translucent smoked-blue, Kenwood-style | `LCD7` positive LCD: dark ink on a backlight that follows ILLUM, ghost segments, mini analyzer | Cyan | Backlight color changes with ILLUM (cyan, amber, green...) |
| **HALOTEK HX-82** | Matte black, Blaupunkt-style | `DOT` two lines of 5x7 dot matrix, big frequency + call letters, status tag block | Amber | Dial-scale dots around the knob |
| **KYOTEX KD-770** | Graphite **double-DIN** (tall), Kenwood-MD-style | `SPEC` big 12-band, 16-segment analyzer with peak hold | Violet | Decorative MiniDisc slot, new tall mount picture, picture fits by height |

**Keys on the models** (`ModelFaceplate.act()`): P1-P6 select station (work even when off); PWR; EJECT (same slide/fade as the original, empty mount shown underneath); SETUP (the knob); ILLUM cycles 8 lamp colors (works when off; saved per model); with the radio on: **BAND** next year, **LOUD** (+4 dB at 80 Hz, +3 dB at 10 kHz), **EQ** FLAT/ROCK/POPS/JAZZ/NEWS/CLASSIC, **DISP** four glass modes (call letters / genre / full with scrolling artist - song / clock), **MUTE** (silences without pausing; lets go on power off), **P.SCAN** (next preset every 5 s until another key), **NR** (static bursts come through at 35%), **MONO** (folds L+R), **REV** (KORVAN, reels only), SEEK keys (tap = step, hold = scan, unchanged). LEDs show PWR, P.SCAN, NR, MONO, REV, LOUD, EQ and MUTE state; BAND/DISP/ILLUM light while pressed. Every key press flashes a message on the glass for 1.8 s. The playing preset gets a tinted overlay.

**How it is built**
- Per model four pictures: `fpm_<id>_base.webp` (powered-off chassis), `_lit.webp` (grayscale additive layer, drawn with `BlendMode.Plus` and tinted by ILLUM), `_glass.webp` (RGBA glare), `_thumb.webp` (Setup tile). Everything that moves or changes is drawn live on top: display, cassette reels, LEDs, lever caps, pressed state.
- Specs are generated into `FpModels.kt` (do not hand-edit) from `tools/faceplates` (see its README). Positions are picture pixels; the composable scales the picture to fit the screen.
- New files: `FpTypes.kt` (data classes, `FpTints`), `FpModels.kt` + `DotFont.kt` (generated), `FpDisplay.kt` (7-seg, dot-matrix, cassette, LED, lever primitives), `FpDisplays.kt` (one function per glass kind, `DispCtx`, `drawDisplay` picks by `FpDisp.kind`), `ModelFaceplate.kt` (the screen), `AudioExtras.kt` (`FaceFx`, `FaceEqProcessor`, `SpectrumTapProcessor`).
- A ~30 fps tick (`LaunchedEffect`) runs only while the unit is on, mounted, Setup closed and something animates (reels, spectrum, scrolling text).
- **Audio chain is now Static -> Lo-Fi -> Tone -> FaceEq -> CommercialGain -> SpectrumTap.** The spectrum tap (Goertzel, 12 bands, 2048-sample blocks) only does its sums while a display that shows it is on screen (`FaceFx.spectrumWanted`).
- RadioEngine gained `muted`, `setMute()`, `toggleMute()`. (The function is `setMute`, not `setMuted`: the latter clashes with the property setter on the JVM and failed the first CI run.)
- Preference keys: `faceplate_model` (empty = original unit), `fpm_tint_<id>`, `fpm_disp_<id>`, `fxf_mono`, `fxf_loud`, `fxf_nr`, `fxf_eq`.
- Double-DIN: picture 2172 x 1158 (`headunit_dd_mount.webp` is its mount, built by `tools/faceplates/build_dd_mount.py`). On a wide screen it is height-limited, so the sides stay black.
- Added `tools/faceplates` (the picture and spec generator). Fonts are not committed; `fonts/fetch_fonts.py` downloads them.

### Knob and slider realigned, one dash choice, smaller plate text, 90s Setup (2.10.0)

- **Settings knob** moved up 26 px so its center lines up with the glass and the power button (same size as the power button). The brushed plate underneath was rebuilt where the knob used to sit. Hotspot: `knob = (212.5, 276, 438.5, 502)` px.
- **Volume slider** groove is thinner (114 -> 70 px) and centered under the eject key, which leaves clear space between it and the knob.
- **Plate text** "90s WJOL" is 0.66 of the plate height (was 0.80), so it sits in the window with room around it.
- **Faceplate sizes dropped:** the car sizes (2-4) and the flipped layout (6) are gone. Two dash choices remain: **Size 1 - Vinyl dash** (index 0) and **Size 2 - Black surround** (index 1, the new default). A size saved by an older version is clamped, so anyone who was on size 5 or 6 lands on the black surround with the original layout. Deleted pictures: `headunit_c1..c3_*.webp`, `headunit_kf_*.webp`.
- **Setup restyled in a 90s palette** taken from the icon: near-black violet ground, banner-purple cards, yellow primary buttons, pink selection borders and switch tracks, teal for the update button and the Faceplate ID, italic "90s WJOL" header with drop shadows, a yellow-pink-teal stripe under the header, faint Memphis confetti in the lower right of each panel. All of it lives in the new `SetupTheme.kt` (`Pal90s`); Setup is wrapped in its own `MaterialTheme(Pal90s.scheme)`, so the faceplates and the drawn themes are untouched.
- **CI safety branch:** the workflow now also builds pushes to a `dev` branch, but only `main` publishes a Release (`if: github.ref == 'refs/heads/main'` on the publish step). Work in progress can be compile-checked without reaching the in-app updater.

### Off-state fix, eject key on the plate, solid black, one-piece eject, icon (2.9.0)

- **Off state:** the baked off pictures now dim only the unit (inside its chrome outline, `UNIT_BOX` in `build_faceplates.py`). Before, the whole picture was dimmed to 62%, so the dash around the unit showed as a dark rectangle against the vinyl strips when the radio was off.
- **Groove holds only the slider.** The groove now starts at row 252 (was 140); above it the brushed plate is rebuilt from the metal either side of the column, and the **eject key sits on the plate** with a drop shadow (`KEY = (125,148,207,225)`). The eject touch spot moved with it (`HuLayouts.kt` regenerated).
- **Sizes 5 and 6 are solid black** right up to the unit's chrome edge (no vinyl pocket or texture). Ejected, black right up to the mounting opening.
- **Preset legends:** lit (Alpine, unselected) numbers are a soft green `#8FD3A1` (were near-white); classic unlit `#8E9996`; radio off `#6F7A77`, a printed-legend gray (was `#C3CCCC`). Selected key unchanged.
- **Eject / insert move as one piece:** the picture, glass text, key legends and plate are drawn in one `graphicsLayer` that slides and fades together. Touch targets sit outside that layer and only exist while the face is seated.
- **App icon, second pass:** the 2.8.0 crop cut into the "9"; now the full uncropped art at 256/432 with rounded corners on a near-black background (`#040406`), so the whole badge sits inside One UI's squircle.

### Black surround, flip, preset colors, hold-to-scan, icon fit (2.8.0)

- **Size 5 - Black surround** (size 1 geometry on glossy black, no vinyl strips) and **Size 6 - Black, controls left** (mirrored; seek arrows and eject glyph re-flipped so they read correctly; all text is drawn by the app so nothing is backwards; presets still read 1-2-3 / 4-5-6 left to right). `LAYOUT.black = true` makes the root background pure black.
- **Presets:** selected = solid bright green (power-icon green) with dark digits; unselected = dim green backing with light high-contrast digits. **Alpine is now the default** (a saved choice is kept).
- **Slider** under the eject key is smaller with a clear gap (baked into all pictures).
- **Seek/scan:** the scan starts as soon as the hold passes 350 ms, finger still down. Quick tap still steps one station.
- **App icon:** adaptive-icon foreground resized so the whole badge sits inside Android's safe zone (was cropped).
- `tools/gen_layouts.py` regenerates `HuLayouts.kt` from `layout.json`; `tools/build_faceplates.py` builds the pictures.
- NOT compile-checked locally (no Android SDK); verified by the GitHub build.
- S22 is offline: updates arrive by Quick Share (Everyone mode) or adb. Screen2Auto touch needs Alternative touch profile 3 (Honor/Asus).

### Car-sized faceplates, dim off-state, eject key, new sounds (2.7.0)

**Faceplate ID.** Setup now names the combination: `F2-S3-PA` = glass 2
(Faceplate 1/2/3 as before), **size 3**, **Alpine** presets (`PC` = classic).
Size and preset style are two new rows under the faceplate list; both are
remembered (`faceplate_size`, `faceplate_alpine`).

| Size | Picture | Notes |
|---|---|---|
| 1 Phone fit | 2172x724 (original) | unchanged proportions |
| 2 Car S | 2172x875 | unit 1.25x taller |
| 3 Car M | 2172x996 | unit 1.45x taller |
| 4 Car L | 2172x1086 | 1.60x; a little taller than the Traverse area, so it crops vinyl margin only |

- Car sizes are built by `build_faceplates.py` (in the repo root of this
  zip's source): the unit body is stretched vertically, but the **volume knob,
  power ring and eject key keep their round/square shape** - plain metal around
  them is tiled rather than stretched. Every control position is regenerated
  into `HuLayouts.kt` (fractions of each picture). Do not hand-edit that file.
- Each size has three pictures: `headunit_cN_on`, `_off`, `_mount`.
- **Alpine presets:** with the radio on, all six numbers glow dim green on a
  faint green backing; the selected one is bright. Classic is unchanged.
- **Dim green when off:** a baked `headunit_off.webp` (and per size) replaces
  the old black overlays. Slider, seek arrows, knob ring, power icon and the
  eject glyph are all brought to the same dim green; it cross-fades in 180 ms.
- **Eject key** (top left): the slider was shortened and a key with a green
  eject symbol added above it. It ejects the faceplate. The **90s WJOL plate
  no longer ejects** and its text is larger and brighter.
- **Sounds** (synthesized, `synth_sfx.py`): `sfx_latch.wav` plastic double
  click when the face seats; `sfx_eject.wav` metal release, spring and slide;
  `sfx_station_blip.wav` replaced by a soft vinyl-style crackle (about 1/5 of
  the old level). Free-audio sites were not reachable from the build sandbox,
  so these are generated, not recorded.
- Scan/preset/power behavior is untouched.

### In-app updater (2.6.0)

The Setup button no longer opens GitHub. It now walks through the update itself:
**Check for update** -> (**Update to vX.Y.Z**) -> **Downloading N%** -> Android's
install prompt. States: up to date, no connection, no release published,
"Allow installs, then tap again" (first time only - Android sends you to its
"Install unknown apps" page for 90s WJOL).

- `Updater.kt` (new) reads `releases/latest` from the GitHub API anonymously,
  compares the tag with the installed `versionName` (numeric, dotted), downloads
  the `.apk` asset to `cache/updates/` and fires an ACTION_VIEW install intent
  through a `FileProvider`. Runs only when tapped - no background checks.
- **The repo must be public.** A private repo returns 404 to the anonymous
  call and the button shows "No release published yet". Joel chose to make it
  public (option A) rather than carry a token in the app.
- `android-build.yml` now has `permissions: contents: write` and a final
  **Publish release** step: tag `v<versionName>`, APK attached, existing
  release for the same version gets its APK replaced. The artifact upload is
  kept as before.
- Manifest: `INTERNET`, `REQUEST_INSTALL_PACKAGES`, a `FileProvider`
  (`res/xml/update_paths.xml`).
- Android always asks you to confirm an install; that cannot be skipped.
- The first release only appears after the 2.6.0 build runs, so the button
  says "Up to date" on 2.6.0 until a newer version is pushed.

### Dial order, scan-to-station, darker vinyl, icon rebuild (2.5.0)

**Presets are in dial order now**, and three stations moved:

| Preset | Dial | Call | Genre |
|---|---|---|---|
| 1 | 89.7 | WFLN | Grunge |
| 2 | **93.3** (was 95.7) | WJAM | R&B |
| 3 | 97.9 | WFLO | Hip-Hop |
| 4 | **100.9** (was 98.5) | WKIX | Country |
| 5 | 102.7 | WFLY | Pop |
| 6 | **105.5** (was 99.1) | WXRX | Alt Rock |

- Because station slots changed, a one-time migration (`migrateStationOrder`,
  flag `station_order_v25`) moves the saved last station and the per-station
  Lo-Fi settings to each station's new slot. Nothing is lost.
- **Android Auto tiles were stale** - they still showed the pre-2.4.0 numbers
  and a different genre order. All six `station_tile_N.png` were redrawn to
  match the dial.

**Seek is now scan-to-station.** Tap = one step, as before. Press, hold for
~1/3 s and release: the dial rolls by itself (static over the top) and stops
on the next station in that direction. It wraps at both ends of the band.
66.6 WHEL counts as a station, so a scan lands on it going down from Grunge
or going up from Alt Rock. Pressing either arrow mid-scan stops it on the
nearest station. The old hold-to-roll behavior is gone.
Simulated stop times: neighbours 0.4-0.9 s; Grunge down to WHEL 4.6 s.

**Faceplate vinyl is near-black** (leather x0.30, grain kept) in `headunit_on`,
`headunit_edge_top/bottom` and `headunit_off_mount`. The unit itself is
untouched; the edges are feathered.

**App icon rebuilt.** The 2.3.0 icon used an XML bitmap wrapper plus an empty
vector, and did not load on Joel's launcher (stock robot showed). It is now
plain PNG layers: `mipmap-nodpi/ic_launcher_foreground.png` (432 px) over a
solid `#1A1D20` background, plus legacy `ic_launcher.png` and
`ic_launcher_round.png` in every density, and `android:roundIcon`.
**Delete** `res/drawable/ic_launcher_background.xml`,
`res/drawable/ic_launcher_foreground.xml` and
`res/drawable-nodpi/ic_launcher_logo.webp`.
Launchers cache icons - if the old one lingers after install, uninstall and
reinstall or restart the launcher.

### Seek, the hidden station, and a renumbered dial (2.4.0, session B)

**The dial has been renumbered and every station has call letters.**

| Genre | Was | Now |
|---|---|---|
| Country | 92.3 | **98.5 WKIX** |
| Pop | 94.7 | **102.7 WFLY** |
| Alt Rock | 98.1 | **99.1 WXRX** |
| Grunge | 101.5 | **89.7 WFLN** |
| R&B | 104.9 | **95.7 WJAM** |
| Hip-Hop | 107.3 | **97.9 WFLO** |

Only `freq` and the new `call` field changed - `folder` is untouched, so the
song library stays exactly where it is. Android Auto's station list and the
now-playing line both carry the call letters now, and a spoken request can use
them ("play WJAM").

**A third faceplate, and the numbering moved up one.**
- **Faceplate 1 (the new default)** - frequency and **call letters**.
- **Faceplate 2** - frequency and genre. This is what used to be Faceplate 1.
- **Faceplate 3** - the full glass. This is what used to be Faceplate 2.
- Because the saved preference is an enum, an existing install would have kept
  the old faceplate and never seen the new default. A one-time migration flag
  (`faceplate_call_migrated`) moves it across once, and leaves it alone after
  that - so picking Faceplate 2 or 3 sticks.

**Hold an arrow to seek.** A tap still steps one station. Holding for a third
of a second starts the dial rolling instead: the glass shows the frequency
climbing or falling in 0.2 steps every 40ms, whatever is playing ducks ~22 dB
under a wash of static, and letting go drops onto whichever station is nearest
to where the dial stopped. The band runs 66.6 to 107.9 and does not wrap, so
riding it to either end parks there.
- Written as a raw pointer loop rather than `detectTapGestures`, which releases
  its press scope the moment the long-press timer fires and would have ended
  the scan while the finger was still down.
- A cancelled gesture (rather than a release) counts as neither a tap nor a
  seek, and the scan is stopped if the screen goes away mid-hold.
- Seeking while the radio is off does nothing, same as the real thing.

**66.6 WHEL - "All Michael All The Time".** A seventh station that is not in
the preset grid, not in Setup, not in Android Auto's list, and that the arrow
buttons step straight past (they wrap over the visible six). The only way to
it is to hold the seek button down and ride the dial below about 78.1, where
it becomes the nearest thing on the band. Tapping either arrow leaves it.
- It carries no songs and no commercials. The player loops a 5 KB silent file
  and the static processor fills it at full tilt (-9 dBFS RMS, louder than a
  typical song), whether or not Static Interference is switched on in Setup.
- It works with no song folder selected at all.
- Song continuity, duration caching and the commercial counter all skip it, so
  visiting it does not disturb the six real stations' timelines.

**Commercials are properly louder now.** The old gap was about 1.7 dB, which
was not noticeable in a moving car. It is now about **6 dB**, made in two
places: songs sit at 0.72 instead of 0.82 (2.9 dB down), and an ad gets a
further 3.5 dB inside the audio chain from a new `CommercialGainProcessor`,
with a soft knee above 0.70 so the extra level rounds off instead of clipping
square. Measured across quiet, typical and brickwalled material the gap comes
out at 6.4 / 6.3 / 4.1 dB - the knee eats into it on already-loud ads, which
is the right way round. Peak output never exceeds 0.997 of full scale. The
stage sits last in the chain, so its knee also catches anything the bass shelf
pushes over.

**Static is set as a share of airtime.** "How often (1-3 per 5 min)" is gone;
the slider now reads **"Static time - 4-10% of the time"**. Each five-minute
window draws a percentage inside that range, turns it into a sample budget,
and chops the budget into bursts whose lengths come from the Burst Length
slider - so the two together decide "a few long hits" or "a lot of short
ones" without either having to say so. Gaps are randomised.
- Verified over 2,100 simulated windows: the share delivered matches the share
  asked for **exactly** (0.000% error), with no overlapping bursts and nothing
  running past the end of a window.
- There is a cap of 48 bursts per window. Past it the bursts get longer rather
  than being dropped, so the percentage still holds - asking for 20% in 0.1s
  bursts gives 48 bursts of ~1.25s instead of 400 tiny ones.

**Static volume is a range.** Each burst now draws its own loudness between
the two handles (default 20%-45%) instead of all arriving at one level.
Dragging previews at the **loud** end, which is the one worth judging.

Note: the static settings are stored under new keys, so Static Volume and
Static Time come back at their defaults after this update. Everything else
(year, folder, Lo-Fi, Bass/Treble, commercials) is untouched.

### Setup polish + sound effects + app icon (2.3.0, session A)

All of it shipped in 2.4.0 above.

**Sound effects, layered on top of the audio rather than interrupting it.**
- A crackle/pop plays when PWR turns on or off (`Sfx.crackle`).
- A brief burst of static plays when the station actually changes - tapping the
  already-tuned station or station Setup is open for doesn't trigger it.
- A subtle click plays on the physical controls: PWR, prev/next, the six
  presets, the volume knob (opens Setup), re-mounting an ejected faceplate -
  and in Setup: Close, Choose/Change Song Folder, the new update button, each
  faceplate row, the commercial preview button, and Max in a row.
- Deliberately **not** wired to sliders, switches, or the year menu inside
  Setup - that would turn adjusting a setting into a noise generator.
- All three are synthesized noise bursts (`res/raw/sfx_*.wav`, 1.5-22 KB each)
  played through one shared `SoundPool` (`Sfx.kt`).

**Check for update, right in Setup.** A small button next to the version
number opens the repo's GitHub Actions page in the browser - no more typing
the URL on the phone.

**App icon**, built from the "90s WJOL" badge art. The badge's own outer
pink-and-black frame was cropped off first - keeping it would have doubled up
with Android's own adaptive-icon mask (its own rounding on top of a painted
rounded-square border). What's left is full-bleed on the adaptive icon's
background layer; the foreground layer is intentionally empty. Checked under
both a circular and a squircle mask - the squircle (what most launchers
actually use) keeps the whole badge readable; a true circle clips a little off
the very corners (bolt tips, the pink swoosh) but "90s WJOL" stays whole
either way.

**Setup screen, second polish pass.**
- Each audio card is now two-toned: the header strip stays the app's deep
  navy, the dropped-down body is a shade lighter, for a little contrast
  between the label and its controls.
- The left column is narrower (210dp -> 190dp) - sized to fit "Change Song
  Folder" with some slack for font-metric differences across devices
  (ellipsis is the fallback if a device ever renders it wider).
- The active faceplate now shows a **green border** instead of a solid green
  fill, more margin between the folder button / year / faceplate list, and
  between each faceplate row.
- Commercials: the Max in a row 1/2/3 buttons sit right next to their label
  instead of pushed to the far edge; more vertical room around the preview
  button, the songs-between-breaks slider, and Max in a row.
- Static Volume and both Lo-Fi intensity sliders (general and per-station) now
  snap in 5% steps, matching the stepped feel of the range sliders. Bass,
  Treble, and the Burst Length range stay continuous - fine dB and
  fractional-second control matter more there than a round number.

### Audio engine rework (2.2.0, session 2)

**Commercials now run on a song count, not a dice roll.**
- "Songs between breaks" is a range: a break lands after a run of songs somewhere inside it, then the count restarts. Simulated over 200 songs, gaps stay strictly inside the range and average the midpoint.
- Each break plays one to "Max in a row" spots back to back, instead of re-rolling the odds after every single one.
- **The volume slider is gone.** Ads sit at full scale and songs sit at 0.82, so ads are about 1.7 dB louder, the way they always were on real radio. The player cannot go above 1.0, so this is the only way to make that gap - overall output drops slightly, and the car's volume knob makes it up.
- The section has its own on/off switch in the header now, matching Static and Lo-Fi.

**Static is scheduled by count instead of a percentage.**
- "How often" is a range of bursts **per five minutes** - "1-3 per 5 min" reads as what it does, where "30%" never did. Set both handles to 0 for never.
- Under the hood each five-minute window draws its own burst count and scatters them at random points inside it, so the number on screen is the number you get.
- Dragging the **Volume** slider now plays hiss continuously over whatever is on, so the level can be set by ear. It stops on release, and is force-cleared if Setup is closed mid-drag.
- Fixed along the way: burst lengths and intervals were counted in samples, not frames, so on stereo everything ran at **half** the stated time. A "2.5 second" burst was 1.25 seconds. Now correct.

**Lo-Fi can be set per station.**
- A nested **Choose by station** panel inside the Lo-Fi card lists all six stations, each with a Custom/General toggle and its own intensity slider.
- Stations left on General follow the main slider. Switch all six to Custom and the main slider greys out, since nothing would be following it.
- The DSP reads the playing station's effective intensity once per buffer; `RadioEngine` keeps `RadioEffects.currentStation` current.

**New Bass & Treble card.**
- Two shelving filters (low shelf at 130 Hz, high shelf at 3 kHz), applied **last** in the chain so they shape the hiss and the lo-fi crush too, not just the song underneath.
- Bass -12..+6 dB, treble -6..+12 dB, off by default so nothing changes until it's switched on. The card suggests bass -6 / treble +3 as a starting point for the Traverse's low end.
- Standard RBJ biquads; the response was checked numerically before shipping - full gain in the shelf band, half gain at the corner, unity outside it, poles stable at every setting on the sliders.
- This shapes what **leaves the phone**. Nothing on the phone can reach the vehicle's own equalizer over Android Auto - see `ANDROID-AUTO-SCREEN-OPTIONS.md` in the project.

### Detachable faceplate (2.2.0, session 3)
- **Double-tap the 90s WJOL plate** and the faceplate slides out of the dash, leaving the empty mounting cage behind it. **Tap the cage** and it slides back in, unpowered, the way a real detachable face works.
- Ejecting **turns the radio off** - there is nothing left to control it with. Putting the face back does not turn it on; press PWR for that.
- The state is remembered, so a unit left ejected is still ejected next time the app opens. One exception: if the car turns the radio on while the face is off, it goes back on by itself, because a playing radio with no faceplate is a state no real unit can be in.
- **New picture:** `headunit_off_mount.webp`, built on the same 2172x724 canvas from the same photo, so the vinyl dashboard around the opening does not move by a single pixel when the face comes off. Inside the opening is a shaded recess with sleeve rails, an ISO connector, an antenna socket, chassis bolts and a dim green standby LED.
- **Both faceplates now read 90s WJOL on the plate.** Faceplate 2 used to put the station name there; the eject gesture needs the same target on both, so the station name moved out of that window.

### Setup screen, text pass (2.1.3)
Session 1 of the Setup rework.

- **Header** reads "90s WJOL  |  Setup", the app name full-size, "Setup" smaller and muted, same row as the version number and Close button.
- **Every Column 1 label removed** - "Song Folder", "Year" and "Faceplate" are gone. Each control now says what it is on its own:
  - Song Folder's button reads **"Choose Song Folder"** / **"Change Song Folder"** depending on whether one's set, left-aligned, full width - the separate "Folder set"/"No folder set" line is gone (the faceplate's own glass already says `NO FOLDER - PRESS THE KNOB FOR SETUP` when none is picked).
  - The year control now reads **"Songs from `1995`"**, muted label + the year itself in bold accent green, sized to its content instead of stretching the column.
  - The faceplate list is **Faceplate 1 / Faceplate 2** instead of bare "Version 1"/"Version 2".
- **Faceplate 1 and 2 swapped identities.** What was "Version 2" (clean glass - station and genre only) is now **Faceplate 1, the default**. What was "Version 1" (full glass - frequency, year, station, scrolling artist/song) is now **Faceplate 2**. Nothing about either display changed except which number it carries and which one loads first.
- **Fixed: the full-glass faceplate (now Faceplate 2) was clipping the artist/song line** at the bottom of the window. The three text rows (frequency/year, station name, scrolling track line) were sized to slightly more room than the glass actually has. Trimmed the vertical padding and all three font sizes a notch - same measured-budget approach as the earlier Setup-screen scroll fix - so the bottom line now has clear room.

All of it shipped in 2.2.0 above.

## What changed in the previous version (2.1.2)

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
| `AudioEffects.kt` | Static, Lo-Fi, Bass/Treble and commercial-boost DSP + every effect setting. |
| `Updater.kt` | In-app update check, download and install (GitHub Releases). |
| `Sfx.kt` | One-shot SoundPool wrapper - click, crackle, station blip, latch, eject. |
| `HuLayouts.kt` | **New (2.7.0), generated.** Dash choices (vinyl / black): pictures plus control positions. |
| `CdSetup.kt` | **New (2.12.0).** Setup card: album per disc, scratched-disc sliders. |
| `FaceplateGallery.kt` | **New (2.13.0).** Gallery screen, `FpGallery` order, hidden tap zones. |
| `Surround.kt` | **New (2.13.0).** Four surrounds, drawn in code; `SurroundState`. |
| `ModelFaceplate.kt`, `FpDisplays.kt`, `FpDisplay.kt`, `FpTypes.kt` | **New (2.11.0).** Model faceplate screen, per-kind glass drawing, drawing primitives, data classes. |
| `FpModels.kt`, `DotFont.kt` | **New (2.11.0), generated** by `tools/faceplates/gen_models.py`. |
| `AudioExtras.kt` | **New (2.11.0).** MONO / LOUD / EQ processor, spectrum tap, `FaceFx` settings. |
| `res/drawable-nodpi/fpm_*`, `headunit_dd_mount.webp` | **New (2.11.0).** Four pictures per model, plus the double-DIN mount. |
| `tools/faceplates/` | **New (2.11.0).** Picture + spec generator, display simulator, font fetcher. |
| `SetupTheme.kt` | **New (2.10.0).** Setup's 90s palette (`Pal90s`), header logo, stripe, chips, slider/switch colors, confetti. |
| `res/drawable-nodpi/headunit_off.webp`, `headunit_k_*.webp` | Baked powered-off picture; black-surround on/off/mount pictures. (The car-size `c1..c3` and flipped `kf` pictures were deleted in 2.10.0.) |
| `res/raw/sfx_latch.wav`, `sfx_eject.wav` | **New (2.7.0).** Synthesized. |
| `tools/build_faceplates.py`, `tools/synth_sfx.py` | **New (2.7.0).** Regenerate the pictures/layout and the sounds. |
| `res/raw/silence_loop.ogg` | **New.** 10s of silence (5 KB) the hidden station loops under its static. |
| `res/drawable-nodpi/headunit_on.webp` | The faceplate picture (312 KB). |
| `res/drawable-nodpi/headunit_edge_*.webp` | Vinyl slices that fill above and below. |
| `res/drawable-nodpi/headunit_off_mount.webp` | The empty mounting cage, shown when the faceplate is ejected. |
| `res/mipmap-nodpi/ic_launcher_foreground.png` | **Changed (2.5.0).** App icon art, cropped from the "90s WJOL" badge. |
| `res/mipmap-*/ic_launcher*.png`, `res/mipmap-anydpi-v26/ic_launcher*.xml`, `res/values/ic_launcher_background.xml` | **New (2.5.0).** PNG icon layers, legacy and round icons, background color. |
| `res/drawable-nodpi/station_tile_*.png` | Android Auto preset tiles - redrawn in 2.5.0 to match the dial. |
| `res/raw/sfx_click.wav`, `sfx_crackle.wav`, `sfx_station_blip.wav` | **New.** Synthesized SFX, 1.5-22 KB each. |

## Swapping in a new faceplate picture
**Superseded in 2.7.0:** positions now live in the generated `HuLayouts.kt`; regenerate with `tools/build_faceplates.py` (it needs the original 2172x724 on/mount pictures as PNG). The steps below describe the old single-picture setup.

1. Generate it (ComfyUI / Krea 2), keeping the unit in roughly the same place in frame.
2. Save as WebP quality ~90 to `res/drawable-nodpi/headunit_on.webp`, plus the top and bottom 40-pixel slices as `headunit_edge_top.webp` and `headunit_edge_bottom.webp`.
3. Update `IMG_W` / `IMG_H` and the measured rectangles in `HeadUnitArt` (`HeadUnit.kt`) to the new picture's pixel coordinates - they are written in source pixels and converted to fractions in one place.
4. If the new picture has an unlit variant, the off state can use it instead of the current dimming overlay; that's a small addition to `HeadUnitFaceplate`.

Keeping the PNG as-is would have cost 2.8 MB; WebP quality 90 is 374 KB for the same picture.

## Open backlog
0. ~~In-app updater~~ - done in 2.6.0 (needs a public repo).
0b. ~~Car-mode faceplate~~ - sizes 2-4 judged too chunky; 2.8.0 added a black surround and a flipped layout. In 2.10.0 Joel chose the black surround with the original (unflipped) layout; the other sizes were removed.
0e. ~~New 90s faceplates~~ - done in 2.11.0 (KORVAN, ZENTRIX, AURALINE, HALOTEK, KYOTEX). A sixth, the CD changer, is 2.12.0 below; a seventh (DELCOR DC-190, plain 1990 radio) and a gallery, tap zones and surrounds are 2.13.0. Ideas not done: more brands, a real tape-motion sound for REV, a second page of EQ presets, per-model default station tint chosen in Setup.
0f. ~~6-disc CD changer~~ - done in 2.12.0 (SONARA). Ideas not done: intro scan, disc names on the glass, a CD spin sound / changer whirr, album art on Android Auto, a per-disc "damaged" toggle.
0g. **Faceplates should read as in-car 90s head units, not home receivers** (Joel + wife, Dec 15). Keep KORVAN. ZENTRIX, AURALINE, HALOTEK, KYOTEX, SONARA and DELCOR read as home digital receivers. Next step: look at reference photos of early-to-late 90s Sony, Alpine, Kenwood and Blaupunkt faceplates with Joel, then decide which designs to redo.
0h. **Setup layout pass (next update).** (a) Move **Surround** up a row, next to the Faceplate button, as a compact dropdown (it is a row of four chips in the gallery now) to give the faceplate pictures more room. (b) Gallery shows all radio units in one row, ending with DELCOR. (c) Under them a second horizontal separator, more subtle than the gradient stripe at the top, then a small heading **CD changers** listing SONARA (only SONARA for now). Impact: None.
0i. **Setup background + header pass (next update, with 0h).** (a) Fill the Setup background with many Saved-by-the-Bell-style 90s shapes (triangles, squiggles, lightning bolts, circles, confetti), dimmed so they stay behind the controls; today's confetti only shows twice in the lower right of each panel. Draw it once in a single static Canvas layer (impact Low; no animation). (b) Header: spread Setup, version and Check for update further apart with a thin vertical separator between each, like the one between the app name and "Setup". (c) CLOSE becomes a pink left-pointing back arrow. Decision: put it at the far left of the header, then the 90s WJOL logo, since back arrows live on the left; Joel left that call to us.
0j. **Faceplate gallery grouping (next update, with 0h/0i).** The teal BACK button becomes a small teal back arrow. The gallery uses three collapsible sections: **Radio units** (the original 90s WJOL unit now; new in-car 90s designs go here), **CD changers** (SONARA), **Home receivers** (KORVAN, ZENTRIX, AURALINE, HALOTEK, KYOTEX, DELCOR; kept because Joel likes the designs). Section order: Radio units, CD changers, Home receivers.
0k. **New in-car faceplates (design phase).** First mockup: Alpine-style cassette unit, invented brand ALTIVO AX-7290 (`tools/faceplates/mockups/mock_alpine.py`, not wired into the app): big knob lower left with an eject key above it, green display top center, cassette slot below, light-gray seek keys above six light-gray presets on the right. Joel likes: traditional cassette head, light six-preset row on the right with scan/seek above it, knob and eject on the left. Next: Joel picks further references (Kenwood, Sony, Blaupunkt), then we build them as real models. Existing invented company names can be reused.
0l. **Kenwood-style references Joel likes (design phase).** (1) The "1430" unit: simple multi-color face, white digits in the main display, teal/light-blue accent upper right, some brown trim, presets 1-6 along the bottom. (2) The "98.6" cassette unit: amber/brown tones, three knobs on the left with an aged yellow-to-amber gradient (not solid, slightly worn), a couple of softly lit buttons on the right. Rule for the earlier cassette-era designs: aged, imperfect knob colors. **Not every faceplate needs the push-knob for Setup**: each model's SETUP key can be any button (a small labeled key, or a long-press on a key); `SETUP` is already just a control name in the spec, so no engine change is needed. Joel wants a bullet summary of each new faceplate's name, buttons and what they do before building.
0m. **Sony-style reference Joel loves (design phase).** Two-tone black and silver, elongated oval-ish shape with silver side pieces, chunky larger buttons, cassette at the top, no fixed display color. Every new faceplate should have a color-change control (ILLUM-style key or knob; can be named anything, e.g. COLOR or DIM). Color quality by era: later-90s units get crisp, high-quality colors; early/Kenwood-cassette-era units get a hazy, soft gradient glow (blurred, uneven, aged) instead of crisp solid color. Implementation idea: a per-model `glow` style (`crisp` / `hazy`) that changes the lit-layer blur and unevenness.
0n. **Sony XR-M550-style flip-down unit (design phase, Medium impact).** Reference: silver Sony Xplod XR-M550 (Joel's photo). Face sits as a normal rectangle; a release key makes it slide down and tilt out at an angle, revealing the cassette door and a blue eject key behind it. Look: silver with strong contour and reflections, light-blue LCD (disc / track / time style readout), large round dial-style pads on each side with directional labels (left: volume/source pad, right: disc/seek pad), small row of six wide presets along the bottom edge, OFF and MODE keys. Needs a second picture (tilted/open state) and a short slide-and-tilt animation; touch targets only work while it is closed, like the existing eject. Use an invented brand, not Sony or Xplod wording.
0o. **New in-car faceplate program (agreed with Joel, Dec 15).** Names (invented): Consolidated (CAE-200), General Vehicle (GVS-410), Allentown, Kenvox, Tensonic, Denmark (Joel's picks replace Alpion/Jensonics/Sonasonic; mapping confirmed in chat), plus existing Zentrix. Remove either HALOTEK or KYOTEX (names too alike): default HALOTEK goes unless Joel says otherwise. Home receivers section keeps KORVAN, ZENTRIX, AURALINE, KYOTEX, DELCOR, SONARA stays under CD changers. Rules: units appear small on screen, so fewer, larger, readable buttons; each unit shows 90s WJOL organically; the two generic early-90s units carry a decent-sized, crooked, slightly peeled 90s WJOL sticker; old cassette units need no eject where it is not logical; every unit has a color-change control (any name); later-90s units crisp color, early/Kenwood-era hazy aged glow; Setup key can be any button; complex displays (Pioneer-style double-DIN) are drawn simplified. Planned lineup, tall units last: CAE-200, GVS-410, Allentown AX-7290 (cassette, green display), Kenvox KX-1430, Kenvox KC-986 (amber cassette, aged knobs), Sonavox-slot SX-370 (black/silver oval cassette), SX-550 flip-down (slide-and-tilt animation), Allentown AV-7843 (CD, amber), Tensonic JX-1100 (CD/cassette, green glowing dial), Kenvox XB-11 (spectrum display), Zentrix ZX-8650, tall: Zentrix ZX-D99, VX-999 style (Denmark). Sessions: S1 Setup/gallery/engine pass (Sonnet 5.5); S2 art batch A; S3 art batch B; S4 flip-down unit; S5 tall units. Art sessions use Opus 5.5 at high effort.
0c. ~~Launcher icon crops the logo~~ - 2.8.0 was still cut off (its crop clipped the "9"); redone in 2.9.0 with the full art. Joel to confirm.
0d. S22 mirroring notes: Screen2Auto/AA Mirror were reinstalled with KingInstaller + Shizuku and now work; touch needs Screen2Auto > Other settings > Alternative touch profile 3 (Honor/Asus). Share "Entire screen", not a single app.
1. Confirm Android Auto in the Traverse (the build is green and installs; in-car behavior still unconfirmed).
2. ~~"Check for update" button in Setup~~ - done in 2.3.0.
3. Confirm YTGrab v2.2 downloads correctly; full 10-year batch.
4. Re-encode the song library to 128 kbps (`Compress-Audio.ps1` delivered). Joel has run this.
5. Remaining theme polish.
6. Future: 6-disc CD changer mode; more faceplate photos. (The off-state picture is done - it became the ejected mount.)
1b. ~~Confirm Android Auto in the Traverse~~ - confirmed working (Joel, Dec 6).
3b. ~~YTGrab 10-year batch~~ - confirmed downloaded (Joel, Dec 6).
7. ~~Hold-to-seek, dual-range static volume, static coverage model, hidden
   station~~ - all done in 2.4.0.
8. **Wordmark logo.** The square "90s WJOL" badge mark could become a
   horizontal wordmark for the Setup header, but not by editing pixels - the
   text, tower and swoosh are fused into one square composition, so it needs
   real regeneration in the same style through Joel's own ComfyUI/Krea
   pipeline. He said he will make it himself later.

## Known bugs / untested
- 2.15.0 untested on a phone: sticky card headers (position tracking on scroll), the new surrounds' look and padding, the unit-fit scale on each plate, KYOTEX full screen, Style dropdown, YEAR key on all four receivers.
- 2.14.0 untested on a phone: new Setup header spacing, bellBackdrop legibility, collapsible gallery, HALOTEK fallback.
- 2.13.0: CI compile only, **nothing seen on a phone**. Risks: the tap-zone strip height on each faceplate and on the original unit (may overlap the lowest keys on some screens; the minimum is 34 dp), the surround overlay's rounded hole against each picture (a 1-2 px seam is possible), the Dash panel buttons' spacing on narrow bands, the knob-shadow repair on the original unit (clone patch, check the brushed grain), the DELCOR uneven glow, and the "90s WJOL" row text on SEG7 and LCD7 glass (they may not show a message row at all).
- 2.12.0: CI compile only, **nothing heard or seen on a phone**. Risks: the CD changer end to end (SAF album listing, track order, resume), the scratched-disc sound (event loudness, skip loop length), search snippets (140 ms ticks may feel choppy), the VFD layout (checked by eye only, not simulated), Android Auto CD tab, source switch while a station is loading. The SONARA key `SRC` only works while the unit is on. A disc with no album shows NO DISC.
- 2.11.0: compile-checked by GitHub Actions only. **Nothing has been seen or heard on a phone.** Layouts were checked with a Python port of the display code (`tools/faceplates/sim_display.py`), not the real renderer. Riskiest bits: touch boxes lining up with the pictured keys on each model (and on the double-DIN, which is centered and height-limited), the spectrum scaling (floor -72 dB, 52 dB range, +3 dB/octave tilt are guesses), reel speed, the LOUD/EQ presets by ear, and Setup's tile list (six tiles, thumbnails are `FillWidth`, so the tall KYOTEX tile is taller). Display text that is longer than its slot shrinks (call letters, genre); the hidden station's long name falls back to its call letters.
- 2.10.0: the new knob/slider pictures and the 90s Setup were checked as images and by a syntax-only parse; the compile is the GitHub Actions run. Nothing has been seen on a phone. Setup's added stripe replaces 3 dp of header spacing (total header height unchanged) - check the four collapsed cards still fit on the S22 without scrolling.
- 2.9.0: pictures checked as images only; the one-layer eject animation and the new key positions have not been seen on a phone. Car sizes 2-4 show a faint column seam in the metal beside the eject key (the column is warped separately).
- 2.7.0 is NOT compiled - the build sandbox has no Android SDK, so unlike earlier versions this was only read through, not type-checked. Expect to look at the first GitHub Actions run. Riskiest bits: `HeadUnit.kt` (oversized picture via `wrapContentSize(unbounded = true)`) and the generated `HuLayouts.kt`.
- The three new sounds have not been heard on a phone speaker.
- The car-size pictures show faint seams in the metal beside the knob and power button (tiled plate). Cosmetic.
- 2.6.0 is compile-checked only. The updater has never talked to GitHub: the first real test is pushing 2.6.0 (creates the release), then pushing anything newer and tapping the button. The release step in the workflow is also untested - if the build goes red on **Publish release**, check that Settings -> Actions -> Workflow permissions allows writes.
- The repo being public exposes the source, art and this HANDOFF (including the keystore *path and alias*, not the key or passwords, which live in GitHub secrets).
- 2.5.0 is compile-checked only. The scan logic was simulated (all 14 station/direction pairs stop correctly, wrap included) but not run on a phone. The new seek gesture is a simpler loop than 2.4.0's: it measures press length on release.
- The icon fix is a best-fit guess: 2.3.0's icon failed to load for an unknown reason on Joel's launcher. If the stock robot still shows after a clean install, the next step is checking `adb logcat` for resource errors.
- 2.4.0 has not been through a GitHub Actions build or run on a device.
  Everything in it is compile-checked against the real Android 34 APIs and the
  new maths is verified numerically, but **none of it has been heard**.
- The **seek gesture is the riskiest thing in this build.** Compose's pointer
  handling cannot be exercised offline, so the press/hold/release loop has
  only been reasoned through and type-checked. If a tap ever steps *and*
  seeks, or a hold does nothing, that loop in `HeadUnit.kt` is where to look.
- The hidden station depends on `android.resource://` URIs resolving through
  media3's `DefaultDataSource` and on `REPEAT_MODE_ONE` looping the silent
  file without ever firing `STATE_ENDED`. Both are standard behaviour, neither
  is proven here. If WHEL is silent, that chain is the thing to check.
- The seek band runs 66.6 to 107.9 and wraps. WHEL is one scan from Grunge (down) or Alt Rock (up), so it is easy to find; if that feels too easy, make the scan skip it some of the time.
- Static's settings moved to new preference keys, so Static Volume and Static
  Time reset to defaults on this update.
- 2.3.0 has not been through a GitHub Actions build or run on a device yet -
  the SFX wiring, icon, and layout changes are compile-checked only.
- The three SFX clips are synthesized noise, not real recordings - they're a
  reasonable approximation but haven't been heard on an actual phone speaker
  or through the car's Bluetooth.
- The app icon was checked under simulated circular and squircle masks in a
  script, not on an actual home screen/launcher.
- 2.2.0 has not been through a GitHub Actions build yet. It was compile-checked offline against the Android 34 APIs - this time with the **real** `AudioEffects.kt`, `RadioEngine.kt`, `HeadUnit.kt`, `Artwork.kt` and `MainActivity.kt` all compiled together, so the new DSP and engine logic are genuinely type-checked rather than stubbed past.
- The shelf filters and both schedulers were verified numerically (frequency response, pole stability, burst counts per window, gaps between commercial breaks) but **not heard**. Nothing beats listening to them in the car.
- The static **preview** only makes a sound while the radio is actually playing - it mixes hiss into the live stream rather than running its own player. With the radio off, dragging the volume slider does nothing audible.
- Setup's wide column was measured in a browser mock at 891x360dp: four collapsed cards fit with a little room. Opening several at once scrolls, which is what the chevrons are for.
- Song volume dropping to 0.82 to make room for louder ads means everything is slightly quieter than 2.1.3 at the same car volume.
- Switching which faceplate is the default (now Faceplate 1 = the old clean "Version 2") means anyone who had picked a faceplate by name before this update is now looking at the other one's content under the same saved choice - the saved preference is an enum value, not the label, so this is a one-time surprise on upgrade, not a bug that recurs.
- The Setup screen was measured in a browser mock at 891x360dp: both columns fit with room to spare when the sections are collapsed. Opening all three audio sections at once will scroll, which is what collapsing is for.
- The Head Unit hotspots were measured against this exact picture; a different picture needs the numbers re-measured.
- Android Auto itself not yet confirmed tested in the Traverse.
- If Static/Lo-Fi is toggled from the car while the phone's Setup screen is open, the phone's switch won't update until Setup is reopened.
- Voice requests depend on Google recognizing the app name for a sideloaded app.

## Key decisions and naming rules
- App name **90s WJOL**, package `com.joel.wjol`. Landscape-only phone UI, full screen.
- Song folder layout: `<root>/<Year>/<Genre>/Artist - Song.mp3`; commercials in `<root>/Commercials/`.
- Preset order is dial order (low to high). Adding a station means inserting it at its sorted slot, and the saved per-slot settings then need a migration like `migrateStationOrder`.
- Genre folders: Country, Pop, Alternative Rock, Grunge, R&B, Hip-Hop.
- No song skip anywhere - only station presets and station up/down. Exception (2.12.0): on the CD changer track up/down, search, RPT and RDM exist, because a disc is not a broadcast.
- Model faceplates carry invented brands only (KORVAN, ZENTRIX, AURALINE, KYOTEX, SONARA; HALOTEK and DELCOR retired). No real manufacturer names, logos or wordmarks on any picture. Reference photos Joel supplied were used for style only.
- A model faceplate is one `FpModel` row in the generated `FpModels.kt`; the order of ids passed to `gen_models.py` is the order of Setup's tiles. Glass kinds are `SEG7`, `GFX`, `LCD7`, `DOT`, `SPEC`, `VFD`. The gallery and the hidden tap zones follow the same order (`FpGallery.entries`). Any change of faceplate goes through `chooseFaceplate` and never switches the source to CD.
- Android Auto shows Google's media player; a custom car screen would need the map-surface workaround (Route C) and is not planned. The app's only picture on the car screen is the square now-playing art.
- Faceplate pictures carry no real manufacturer name, logo or wordmark.
- Photo themes share one picture and differ only in what the glass shows (`GlassStyle` in `HeadUnit.kt`). Adding a third variant is a line in that function plus an enum entry. The plate reads 90s WJOL; eject is the key at the top left (2.7.0).
- Effect order in the audio chain is Static -> Lo-Fi -> Tone. Tone last, so the bass trim shapes the hiss and the crush too.
- Ads are made louder in two places: songs held below full scale, plus a
  soft-knee boost stage on the ad itself. Neither alone could make a 6 dB gap
  without either clipping or costing too much overall level.
- The hidden station is a normal entry in `STATIONS` at index `HIDDEN_STATION`;
  everything that *lists* stations iterates `VISIBLE_STATIONS` (6) instead, and
  station stepping wraps over that count. Adding a visible station means
  bumping `VISIBLE_STATIONS` and inserting before the hidden one.
- Dial numbers and call letters are cosmetic. `folder` is the only field that
  touches disk, so the dial can be renumbered freely.
- The Android Auto tiles are static PNGs. Any change to a station's number or genre means redrawing `station_tile_N.png`.
- Updates ship as GitHub Releases (`v<versionName>`) so the app can find them; the repo is public on purpose. Only pushes to `main` publish; push work in progress to `dev` to compile-check it.
- Setup has its own palette (`Pal90s` in `SetupTheme.kt`) and Material theme; it is a deliberate 90s look, separate from the Sagan Slate rule that applies to the PC apps.
- Media IDs: `root`, `stations`, `years`, `station:<0-5>[@year]`, `year:<1990-1999>`, `setup`.
- Debug build (`assembleDebug`) signed with the shared keystore via secrets `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Keystore lives at `C:\Users\Joel\.androidkeys\shared-release.jks`, alias `shared`.
- Sideloaded, so Android Auto needs **Developer settings → Unknown sources** on the phone.
- Toolchain pinned: Gradle 8.9, AGP 8.5.2, Kotlin 1.9.24, compileSdk 34, Media3 1.4.1.
- Always extract update zips with PowerShell `Expand-Archive -Force` (Explorer silently skips overwrites).
- SFX scope is deliberate: transport controls and Setup's primary action
  buttons get a click; sliders, switches, and the year menu don't, so tuning a
  setting doesn't turn into a noise generator.
- The app icon is the full-bleed badge as the adaptive foreground (PNG) over a
  solid `#1A1D20` background, plus legacy and round PNGs. 2.3.0's XML-bitmap
  wrapper approach did not load on Joel's launcher, so keep icons as plain PNGs.
