"""Builds the faceplate pictures (v2.10.0).

Input : the v2.5/2.6 headunit_on / headunit_off_mount webp files (2172 x 724)
Output: edited classic picture, a baked "powered off" picture with every green
        glow dimmed to one level, and three car-sized variants (taller unit).
Also writes layout.json (control rectangles in each picture's own pixels).
"""
import json, sys, os
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFilter

RES = sys.argv[1]          # .../res/drawable-nodpi
OUT = sys.argv[2]          # output dir for webp + layout.json
SRC_ON = sys.argv[3]       # original on png
SRC_MOUNT = sys.argv[4]    # original mount png
os.makedirs(OUT, exist_ok=True)

on = np.array(Image.open(SRC_ON).convert('RGB')).astype(np.float32)
mount = np.array(Image.open(SRC_MOUNT).convert('RGB')).astype(np.float32)
H0, W0 = on.shape[:2]
ORIG = on.copy()                                      # untouched source

# ---------------------------------------------------------------- left column
# slot interior x 117..216. v2.9: the groove is shortened so it holds only the
# slider; above it the brushed plate continues and the eject key sits on it.
X0, X1 = 117, 216
W = X1 - X0
col = on[:, X0:X1].copy()
newcol = col.copy()
YG, CAP = 252, 18                                     # new groove top, cap height
FX0, FX1 = 112, 226                                   # groove incl. its outer rims + shadow
cap = on[138:138 + CAP, FX0:FX1].copy()               # the slot's rounded top end
gx = np.clip((cap[..., 1] - np.maximum(cap[..., 0], cap[..., 2]) - 8) / 40, 0, 1)
cap[..., 1] = cap[..., 1] * (1 - gx) + np.maximum(cap[..., 0], cap[..., 2]) * gx  # no green spill
band = col[480:493]                                   # plain dark recess
filler = cv2.resize(band, (W, 306 - (YG + CAP)), interpolation=cv2.INTER_LINEAR)
assembly = col[190:478]
assembly_new = cv2.resize(assembly, (W, 178), interpolation=cv2.INTER_AREA)
segD = col[478:505]
newcol[YG + CAP:306] = filler
newcol[300:478] = assembly_new
for i, r in enumerate(range(300, 306)):               # soften the join
    w = (i + 1) / 7
    newcol[r] = filler[r - (YG + CAP)] * (1 - w) + assembly_new[r - 300] * w
newcol[478:505] = segD
on[:, X0:X1] = newcol

# brushed metal where the top of the groove used to be: each row is the plate
# just left and right of the column, mirrored and stretched, cross-faded
FT = 118
FW = FX1 - FX0
t = (np.arange(FW) + 0.5) / FW
wl = (0.5 * (1 + np.cos(np.pi * t)))[:, None]
for r in range(FT, YG + CAP):
    lm = on[r, 92:FX0][::-1][None]
    rm = on[r, FX1 + 1:256][::-1][None]
    fl = cv2.resize(lm, (FW, 1), interpolation=cv2.INTER_LINEAR)[0]
    fr = cv2.resize(rm, (FW, 1), interpolation=cv2.INTER_LINEAR)[0]
    fill = fl * wl + fr * (1 - wl)
    v = min(1.0, (r - FT + 1) / 8)                    # fade in from the original above
    if r < YG:
        on[r, FX0:FX1] = on[r, FX0:FX1] * (1 - v) + fill * v
    else:
        on[r, FX0:FX1] = fill                         # cap corners show plate
# paste the cap (rims included) with its rounded top corners
cm = Image.new('L', (FW, CAP * 2), 0)
ImageDraw.Draw(cm).rounded_rectangle((1, 0, 106, CAP * 2 - 1), radius=11, fill=255)
cm = np.array(cm.filter(ImageFilter.GaussianBlur(0.8))).astype(np.float32)[:CAP, :, None] / 255
on[YG:YG + CAP, FX0:FX1] = on[YG:YG + CAP, FX0:FX1] * (1 - cm) + cap * cm

# ---------------------------------------------------------------- left section (v2.10)
# The knob moves up to the power button's height, the groove gets narrower so
# there is plate between it and the knob, and the eject key sits centred over
# the groove. Everything they leave behind is re-surfaced with brushed plate.
GROOVE = on[250:507, 112:226].copy()                  # 2.9 groove (cap, slider, bottom)

KNOB_C0, KNOB_R = (325.5, 415.0), 113.0               # knob in the source picture
KNOB_C1 = (325.5, 389.0)                              # same height as the power button

# 1) clean plate over the whole left section
E = Image.new('L', (W0, H0), 0)
de = ImageDraw.Draw(E)
de.rectangle((104, 134, 234, 514), fill=255)          # old groove, key and rims
de.ellipse((KNOB_C0[0] - 152, KNOB_C0[1] - 152, KNOB_C0[0] + 152, KNOB_C0[1] + 152), fill=255)
E = np.array(E).astype(np.float32) / 255
PLATE = np.zeros((H0, W0), np.float32)
PLATE[118:537, 93:439] = 1
PLATE[:238, 257:] = 0                                 # CD slot and its bevel
PLATE[249:, 437:] = 0                                 # LCD frame
E = E * PLATE
LUM = ORIG.mean(2)
CLEAN = ((LUM > 46) & (LUM < 150)).astype(np.float32)
V = PLATE * (1 - E) * cv2.erode(CLEAN, np.ones((3, 3), np.uint8))   # plate we can trust (no shadows, specks)
num = cv2.GaussianBlur(on * V[..., None], (0, 0), 24)
den = cv2.GaussianBlur(V, (0, 0), 24)[..., None]
field = num / np.maximum(den, 1e-3)                   # smooth brightness of the plate
bandA = on[121:136, 262:1262]                         # two clean bands of real plate
bandB = on[237:255, 262:1262]
T = np.concatenate([bandA, bandA[::-1], bandB, bandB[::-1]], 0)
D = T - cv2.GaussianBlur(T, (0, 0), 5)                # just the brushing and the specks
fill = field.copy()
rng = np.random.default_rng(7)
offs = {}
for r in range(110, 545):
    cyc = r // T.shape[0]
    if cyc not in offs:
        offs[cyc] = int(rng.integers(0, 1000 - 362))
    fill[r, 90:452] += D[r % T.shape[0], offs[cyc]:offs[cyc] + 362]
E_soft = cv2.GaussianBlur(E, (0, 0), 2.0)[..., None] * PLATE[..., None]
on = on * (1 - E_soft) + fill * E_soft

# 2) the groove, narrower (114 -> 70 px incl. rims), centred between rim and knob
GW, GX0 = 70, 118
g = cv2.resize(GROOVE, (GW, GROOVE.shape[0]), interpolation=cv2.INTER_AREA)
gm = Image.new('L', (114, GROOVE.shape[0]), 0)
ImageDraw.Draw(gm).rounded_rectangle((1, 2, 106, GROOVE.shape[0] - 2), radius=11, fill=255)
gm = cv2.resize(np.array(gm).astype(np.float32) / 255, (GW, GROOVE.shape[0]), interpolation=cv2.INTER_AREA)
gm = cv2.GaussianBlur(gm, (0, 0), 0.6)[..., None]
on[250:507, GX0:GX0 + GW] = on[250:507, GX0:GX0 + GW] * (1 - gm) + g * gm

# 3) eject key, centred over the groove, with a shadow on the plate
KEY = (112, 148, 194, 225)
kw, kh = KEY[2] - KEY[0], KEY[3] - KEY[1]
src_key = ORIG[256:384, 1181:1318]
key = cv2.resize(src_key, (kw, kh), interpolation=cv2.INTER_AREA)
sh = Image.new('L', (W0, H0), 0)
ImageDraw.Draw(sh).rounded_rectangle((KEY[0] - 1, KEY[1] + 3, KEY[2] + 1, KEY[3] + 5), radius=12, fill=255)
sh = np.array(sh.filter(ImageFilter.GaussianBlur(4))).astype(np.float32)[..., None] / 255
on = on * (1 - 0.65 * sh)
mask = Image.new('L', (kw, kh), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, kw - 1, kh - 1), radius=10, fill=255)
mask = np.array(mask.filter(ImageFilter.GaussianBlur(0.9))).astype(np.float32)[..., None] / 255
region = on[KEY[1]:KEY[3], KEY[0]:KEY[2]]
on[KEY[1]:KEY[3], KEY[0]:KEY[2]] = region * (1 - mask) + key * mask

# 4) the knob, moved up 26 px, with a soft shadow under it
cx0, cy0 = KNOB_C0
dyk = int(round(KNOB_C1[1] - cy0))
pr = int(KNOB_R + 6)
px0, py0 = int(cx0) - pr, int(cy0) - pr
patch = ORIG[py0:py0 + 2 * pr, px0:px0 + 2 * pr]
km = Image.new('L', (2 * pr, 2 * pr), 0)
ImageDraw.Draw(km).ellipse((cx0 - px0 - KNOB_R - 1.5, cy0 - py0 - KNOB_R - 1.5,
                            cx0 - px0 + KNOB_R + 1.5, cy0 - py0 + KNOB_R + 1.5), fill=255)
km = np.array(km.filter(ImageFilter.GaussianBlur(1.2))).astype(np.float32)[..., None] / 255
ks = Image.new('L', (W0, H0), 0)
ImageDraw.Draw(ks).ellipse((cx0 - KNOB_R + 4, cy0 + dyk - KNOB_R + 10,
                            cx0 + KNOB_R - 4, cy0 + dyk + KNOB_R + 8), fill=255)
ks = np.array(ks.filter(ImageFilter.GaussianBlur(9))).astype(np.float32)[..., None] / 255
on = on * (1 - 0.38 * ks)
ty0 = py0 + dyk
on[ty0:ty0 + 2 * pr, px0:px0 + 2 * pr] = on[ty0:ty0 + 2 * pr, px0:px0 + 2 * pr] * (1 - km) + patch * km

# eject glyph, drawn in the same green as the seek arrows
def draw_eject(img, cx, cy):
    layer = Image.new('L', (W0, H0), 0)
    d = ImageDraw.Draw(layer)
    d.polygon([(cx, cy - 22), (cx + 20, cy + 2), (cx - 20, cy + 2)], fill=255)
    d.rectangle((cx - 20, cy + 9, cx + 20, cy + 20), fill=255)
    sharp = np.array(layer).astype(np.float32) / 255
    glow = np.array(layer.filter(ImageFilter.GaussianBlur(6))).astype(np.float32) / 255
    green = np.array([70, 255, 105], np.float32)
    a = np.clip(sharp + glow * 0.55, 0, 1)[..., None]
    return img * (1 - a) + green * a
on = draw_eject(on, (KEY[0] + KEY[2]) // 2, (KEY[1] + KEY[3]) // 2 + 1)

# ---------------------------------------------------------------- off picture
REGIONS = {
    'slider': (108, 140, 198, 507),
    'knob':   (205, 266, 445, 512),
    'prev':   (1647, 270, 1880, 382),
    'next':   (1647, 402, 1880, 514),
    'power':  (1884, 258, 2122, 522),
}
GENERAL = 0.62       # the metal, as before
TARGET = 64.0        # peak green every glowing part is brought to

def make_off(img):
    r, g, b = img[..., 0], img[..., 1], img[..., 2]
    gr = g - np.maximum(r, b)
    out = img * GENERAL
    report = {}
    for name, (x0, y0, x1, y1) in REGIONS.items():
        sub = img[y0:y1, x0:x1]
        m = np.clip((gr[y0:y1, x0:x1] - 12) / 50, 0, 1)
        if (m > 0.5).sum() < 20:
            continue
        peak = np.percentile(sub[..., 1][m > 0.5], 98)
        k = min(TARGET / peak, GENERAL)
        report[name] = round(float(peak), 1)
        m3 = m[..., None]
        out[y0:y1, x0:x1] = sub * GENERAL * (1 - m3) + sub * k * m3
    return out, report

# The unit's outline (outer edge of its chrome frame). Outside it is dash.
UNIT_BOX, UNIT_R = (57, 89, 2117, 585), 22
def unit_mask(feather):
    m = Image.new('L', (W0, H0), 0)
    ImageDraw.Draw(m).rounded_rectangle(UNIT_BOX, radius=UNIT_R, fill=255)
    if feather:
        m = m.filter(ImageFilter.GaussianBlur(feather))
    return np.array(m).astype(np.float32)[..., None] / 255
UM_SOFT = unit_mask(2.0)

off, rep = make_off(on)
off = on * (1 - UM_SOFT) + off * UM_SOFT              # dash unchanged when off
print('green peaks before dimming', rep)

def save_webp(arr, name, q=84):
    Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8)).save(
        os.path.join(OUT, name), 'WEBP', quality=q, method=6)

save_webp(on, 'headunit_on.webp', 86)
save_webp(off, 'headunit_off.webp', 82)


# ---------------------------------------------------------------- black surround, flipped
def blackify(arr, box, radius=36, feather=10):
    m = Image.new('L', (arr.shape[1], arr.shape[0]), 0)
    ImageDraw.Draw(m).rounded_rectangle(box, radius=radius, fill=255)
    m = np.array(m.filter(ImageFilter.GaussianBlur(feather))).astype(np.float32)[..., None] / 255
    return arr * m

SEEK_BTNS = [(1647, 270, 1880, 382), (1647, 402, 1880, 514)]
def flip_keep_arrows(arr):
    f = arr[:, ::-1].copy()
    for (x0, y0, x1, y1) in SEEK_BTNS:
        a, b = W0 - x1, W0 - x0
        f[y0:y1, a:b] = f[y0:y1, a:b][:, ::-1]      # arrows must still point the right way
    return f

UM_HARD = unit_mask(0.7)
MM = Image.new('L', (W0, H0), 0)
ImageDraw.Draw(MM).rounded_rectangle((45, 70, 2129, 646), radius=10, fill=255)
MM = np.array(MM.filter(ImageFilter.GaussianBlur(0.7))).astype(np.float32)[..., None] / 255
k_on = on * UM_HARD                                   # pure black outside the unit
k_off = off * UM_HARD
k_mount = mount * MM                                  # pure black outside the opening
save_webp(k_on, 'headunit_k_on.webp', 86)
save_webp(k_off, 'headunit_k_off.webp', 82)
save_webp(k_mount, 'headunit_k_mount.webp', 82)
save_webp(flip_keep_arrows(k_on), 'headunit_kf_on.webp', 86)
save_webp(flip_keep_arrows(k_off), 'headunit_kf_off.webp', 82)
save_webp(k_mount[:, ::-1], 'headunit_kf_mount.webp', 82)
Image.fromarray(np.clip(flip_keep_arrows(k_on), 0, 255).astype(np.uint8)).save('/tmp/claude-0/work/preview_kf_on.png')
Image.fromarray(np.clip(k_off, 0, 255).astype(np.uint8)).save('/tmp/claude-0/work/preview_k_off.png')
Image.fromarray(np.clip(k_mount, 0, 255).astype(np.uint8)).save('/tmp/claude-0/work/preview_k_mount.png')

# ---------------------------------------------------------------- car variants
def U(y, s):
    return 60 + s * (y - 60)

# protected zones: x range, protected source rows, anchor rows where it rejoins the uniform stretch
ZONES = {
    'key':   dict(x=(106, 200),  p=(148, 225), ya=140, yb=505, tile=False),
    'knob':  dict(x=(204, 442),  p=(276, 502), ya=240, yb=544, tile=True, mt=14, mb=4),
    'power': dict(x=(1883, 2125), p=(258, 522), ya=212, yb=545, tile=True, mt=10, mb=4),
}

def tri(t, a, b):
    # mirror-tile: plain plate repeated at its natural scale instead of stretched
    L = float(b - a)
    per = 2 * L
    m = np.mod(t, per)
    return a + np.where(m <= L, m, per - m)

def column_map(z, s, ys):
    xp, fp = breakpoints(s, z)
    lin = np.interp(ys, xp, fp).astype(np.float32)
    if not z['tile']:
        return lin
    p0, p1 = z['p']
    c = (p0 + p1) / 2
    cp = U(c, s)
    mt, mb = z['mt'], z['mb']
    top_out = cp - (c - p0)
    bot_out = cp + (p1 - c)
    out = lin.copy()
    ya_o, yb_o = U(z['ya'], s), U(z['yb'], s)
    T0, T1 = top_out - mt, bot_out + mb
    # gap above: tile source rows [ya+1, p0-mt]
    m1 = (ys >= ya_o) & (ys < T0)
    out[m1] = tri(ys[m1] - ya_o, z['ya'] + 1, p0 - mt)
    # protected block with its margins, 1:1
    m2 = (ys >= T0) & (ys < T1)
    out[m2] = (p0 - mt) + (ys[m2] - T0)
    # gap below: tile source rows [p1+mb, yb]
    m3 = (ys >= T1) & (ys < yb_o)
    out[m3] = tri(ys[m3] - T1, p1 + mb, z['yb'])
    return out

def breakpoints(s, zone=None):
    if zone is None:
        fp = [0, 60, 664, 724]
        xp = [0, 60, 60 + 604 * s, 120 + 604 * s]
    else:
        p0, p1 = zone['p']
        c = (p0 + p1) / 2
        cp = U(c, s)
        fp = [0, 60, zone['ya'], p0, p1, zone['yb'], 664, 724]
        xp = [0, 60, U(zone['ya'], s), cp - (c - p0), cp + (p1 - c),
              U(zone['yb'], s), 60 + 604 * s, 120 + 604 * s]
    return xp, fp

def warp(img, s, use_zones=True):
    out_h = int(round(120 + 604 * s))
    ys = np.arange(out_h, dtype=np.float32)
    mapy = np.zeros((out_h, W0), np.float32)
    xp, fp = breakpoints(s)
    base = np.interp(ys, xp, fp).astype(np.float32)
    mapy[:] = base[:, None]
    if use_zones:
        for z in ZONES.values():
            col = column_map(z, s, ys)
            mapy[:, z['x'][0]:z['x'][1]] = col[:, None]
    mapx = np.tile(np.arange(W0, dtype=np.float32)[None, :], (out_h, 1))
    return cv2.remap(img, mapx, mapy, cv2.INTER_LANCZOS4, borderMode=cv2.BORDER_REPLICATE), out_h

# control rectangles in the ORIGINAL picture (l, t, r, b), same as HeadUnit.kt
SPOTS = {
    'lcd':    (452, 262, 1140, 512),
    'preset0': (1185, 262, 1305, 385), 'preset1': (1337, 262, 1457, 385), 'preset2': (1490, 262, 1610, 385),
    'preset3': (1185, 408, 1305, 530), 'preset4': (1337, 408, 1457, 530), 'preset5': (1490, 408, 1610, 530),
    'prev':   (1655, 262, 1890, 385),
    'next':   (1655, 408, 1890, 530),
    'power':  (1880, 272, 2095, 490),
    'knob':   (212.5, 276, 438.5, 502),
    'plate':  (1723, 134, 2035, 203),
    'unit':   (60, 60, 2112, 664),
    'eject':  KEY,
}
ZONE_OF = {'power': 'power', 'knob': 'knob', 'eject': 'key'}

def map_spot(name, s):
    l, t, r, b = SPOTS[name]
    if name in ZONE_OF:
        z = ZONES[ZONE_OF[name]]
        p0, p1 = z['p']
        c = (p0 + p1) / 2
        cp = U(c, s)
        # these controls keep their source height, centred on the stretched centre
        sc = (t + b) / 2
        off_c = cp + (sc - c)
        return (l, off_c - (b - t) / 2, r, off_c + (b - t) / 2)
    return (l, U(t, s), r, U(b, s))

layouts = {}
def spots_for(s, h):
    d = {'w': W0, 'h': h}
    for name in SPOTS:
        l, t, r, b = map_spot(name, s)
        d[name] = [round(l, 1), round(t, 1), round(r, 1), round(b, 1)]
    return d

layouts['classic'] = spots_for(1.0, H0)
layouts['k'] = spots_for(1.0, H0)
def mirrored(d):
    m = {'w': d['w'], 'h': d['h']}
    for name, v in d.items():
        if name in ('w', 'h'):
            continue
        l, t, r, b = v
        m[name] = [round(d['w'] - r, 1), t, round(d['w'] - l, 1), b]
    # keep the numbering 1-2-3 / 4-5-6 reading left to right after the flip
    top = [m['preset2'], m['preset1'], m['preset0']]
    bot = [m['preset5'], m['preset4'], m['preset3']]
    for i, v in enumerate(top + bot):
        m[f'preset{i}'] = v
    return m
layouts['kf'] = mirrored(layouts['k'])
for tag, s in (('c1', 1.25), ('c2', 1.45), ('c3', 1.60)):
    on_w, h = warp(on, s)
    off_w, _ = warp(off, s)
    mount_w, _ = warp(mount, s, use_zones=False)
    save_webp(on_w, f'headunit_{tag}_on.webp', 84)
    save_webp(off_w, f'headunit_{tag}_off.webp', 80)
    save_webp(mount_w, f'headunit_{tag}_mount.webp', 80)
    layouts[tag] = spots_for(s, h)
    if tag == 'c2':
        Image.fromarray(np.clip(on_w, 0, 255).astype(np.uint8)).save('/tmp/claude-0/work/preview_c2.png')
    print(tag, 's=', s, 'size', W0, h)

Image.fromarray(np.clip(on, 0, 255).astype(np.uint8)).save('/tmp/claude-0/work/preview_classic_on.png')
Image.fromarray(np.clip(off, 0, 255).astype(np.uint8)).save('/tmp/claude-0/work/preview_classic_off.png')
json.dump(layouts, open(os.path.join(OUT, 'layout.json'), 'w'), indent=1)
print('done')
