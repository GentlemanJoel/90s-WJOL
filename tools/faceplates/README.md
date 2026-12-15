# Faceplate tools

Everything that draws the v2.11.0+ model faceplates. The app only ships the pictures and the generated Kotlin;
this folder is how they are made. Nothing here runs on the phone or in CI.

| File | What it does |
|---|---|
| `fpkit.py` | Procedural renderer (signed-distance shapes, bevel lighting, three output layers: chassis, additive lit layer, glass glare) |
| `models/*.py` | One file per faceplate: art + control positions + display rectangle. `build()` returns the canvas and a spec dict |
| `export.py` | Writes `fpm_<id>_base/lit/glass/thumb.webp` and `<id>.json` |
| `build_models.py OUTDIR ids...` | Runs the above for the named models |
| `gen_models.py SPEC_DIR OUT_DIR ids...` | Turns the spec JSON into `FpModels.kt` (and the 5x7 font into `DotFont.kt`) |
| `dotfont.py` | The 65-glyph 5x7 dot-matrix font |
| `sim_display.py` | Python port of the runtime display drawing, to eyeball layouts without a phone |
| `build_dd_mount.py` | Stretches the single-DIN mount picture into the double-DIN one |
| `fonts/fetch_fonts.py` | Downloads the typefaces (they are not committed) |

## Regenerate a model

```
pip install numpy opencv-python pillow fonttools
python3 fonts/fetch_fonts.py                   # once
python3 build_models.py out korvan zentrix auraline halotek kyotex sonara
python3 gen_models.py out out korvan zentrix auraline halotek kyotex sonara
cp out/fpm_*.webp ../../app/src/main/res/drawable-nodpi/
cp out/FpModels.kt out/DotFont.kt ../../app/src/main/java/com/joel/wjol/
```

Order of the ids in `gen_models.py` is the order of the tiles in Setup.

## Adding a model

1. Copy the closest file in `models/`, change `id`, art, control rectangles and `spec['display']` (kind + rect).
2. Pick a display kind: `SEG7`, `GFX`, `LCD7`, `DOT`, `SPEC`, `VFD` (see `FpDisplays.kt`). A new kind is a new function there plus one line in `drawDisplay`.
3. Control `fn` names the app understands: `P1`-`P6`, `PWR`, `EJECT`, `SETUP`, `ILLUM`, `BAND`, `LOUD`, `EQ`, `DISP`, `MUTE`,
   `PSCAN`, `NR`, `MONO`, `REV`, `SRC`, `RPT`, `RDM`, `SEEK_DN`, `SEEK_UP` (`ModelFaceplate.act()`).
4. All coordinates are picture pixels; the app scales the picture to fit the screen, so a taller picture simply fits by height.
