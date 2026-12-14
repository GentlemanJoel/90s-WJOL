"""Builds the v2.7.0 faceplate pictures.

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

# ---------------------------------------------------------------- left column
# slot interior x 117..216. Rebuild: top bevel | dark filler | squashed slider | bottom bevel
X0, X1 = 117, 216
col = on[:, X0:X1].copy()
newcol = col.copy()
segA = col[140:156]
band = col[480:493]                                   # plain dark recess
filler = cv2.resize(band, (X1 - X0, 144), interpolation=cv2.INTER_LINEAR)
assembly = col[190:478]
assembly_new = cv2.resize(assembly, (X1 - X0, 178), interpolation=cv2.INTER_AREA)
segD = col[478:505]
newcol[140:156] = segA
newcol[156:300] = filler
newcol[300:478] = assembly_new
newcol[478:505] = segD
on[:, X0:X1] = newcol

# eject key: a copy of a preset key, rounded, in the freed space
KEY = (125, 152, 207, 234)
src_key = on[258:388, 1185:1315]
kw, kh = KEY[2] - KEY[0], KEY[3] - KEY[1]
key = cv2.resize(src_key, (kw, kh), interpolation=cv2.INTER_AREA)
mask = Image.new('L', (kw, kh), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, kw - 1, kh - 1), radius=11, fill=255)
mask = np.array(mask.filter(ImageFilter.GaussianBlur(1.2))).astype(np.float32)[..., None] / 255
region = on[KEY[1]:KEY[3], KEY[0]:KEY[2]]
on[KEY[1]:KEY[3], KEY[0]:KEY[2]] = region * (1 - mask) + key * mask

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
    'slider': (117, 140, 216, 505),
    'knob':   (210, 295, 445, 535),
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

off, rep = make_off(on)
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

k_on = blackify(on, (34, 58, 2138, 668))
k_off = blackify(off, (34, 58, 2138, 668))
k_mount = blackify(mount, (30, 56, 2142, 660))
save_webp(k_on, 'headunit_k_on.webp', 86)
save_webp(k_off, 'headunit_k_off.webp', 82)
save_webp(k_mount, 'headunit_k_mount.webp', 82)
save_webp(flip_keep_arrows(k_on), 'headunit_kf_on.webp', 86)
save_webp(flip_keep_arrows(k_off), 'headunit_kf_off.webp', 82)
save_webp(k_mount[:, ::-1], 'headunit_kf_mount.webp', 82)
Image.fromarray(np.clip(flip_keep_arrows(k_on), 0, 255).astype(np.uint8)).save('/tmp/claude-0/work/preview_kf_on.png')

# ---------------------------------------------------------------- car variants
def U(y, s):
    return 60 + s * (y - 60)

# protected zones: x range, protected source rows, anchor rows where it rejoins the uniform stretch
ZONES = {
    'key':   dict(x=(117, 216),  p=(152, 234), ya=140, yb=505, tile=False),
    'knob':  dict(x=(216, 440),  p=(302, 524), ya=240, yb=544, tile=True, mt=14, mb=4),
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
    'knob':   (222, 302, 448, 528),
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
