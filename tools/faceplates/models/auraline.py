"""AURALINE AL-390 - translucent blue receiver with a backlit positive LCD (dark digits + analyzer)."""
import math, sys
import numpy as np
import os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
from fpkit import *

W, H = 2172, 724
EXPORT = dict(thumb_text='93.3', thumb_font='orbitron-700.ttf', tint_index=3, thumb_ink=(0.04, 0.09, 0.13), thumb_dy=0.02)
UNIT = (60, 60, 2112, 664)

def build():
    c = Canvas(W, H, ss=2)
    spec = dict(id='auraline', brand='AURALINE', model='AL-390', blurb='Translucent blue - positive LCD, analyzer',
                W=W, H=H, unit=list(UNIT), controls=[], levers=[], display={}, tint='#2FD9E8', tint_name='Cyan')
    ctl = spec['controls']
    def add(fn, box, shape='rect', led=None, label=''):
        d = dict(fn=fn, rect=[round(v, 1) for v in box], shape=shape)
        if led: d['led'] = [round(v, 1) for v in led]
        if label: d['label'] = label
        ctl.append(d)

    # smoked-blue plastic face in a dark gunmetal trim
    inner = unit_body(c, UNIT, radius=36, face=(0.016, 0.080, 0.34), face_tex='g', face_tex_amt=0.035,
                      trim=(0.20, 0.22, 0.26), trim_w=10, face_grad=(1.55, 0.60))
    face_f = sd_box(*inner, 28)
    # light bleeding through the plastic (tinted by ILLUM at run time)
    c.add_lit(face_f, inner, (1, 1, 1), gain=0.060, halo=0, halo_gain=0)
    tex = c.grain(0.8)
    KEY = (0.012, 0.046, 0.20)
    KEYP = (0.018, 0.062, 0.26)
    INK = (0.84, 0.90, 1.0)
    LEG = (1.0, 1.0, 1.0)

    # panel seams
    groove(c, 372, 98, 372, 626)
    groove(c, 1410, 98, 1410, 626)

    # ---- left zone: PWR, REL, knob
    f, b = backlit_cap(c, 160, 150, 104, 66, KEY, None, kind='power', icon_s=17, ink=INK, lit_color=LEG, r=13, cap_glow=0.10,
                       ks=0.5, bevel=4.0)
    c.fill(sd_box(160 + 30, 150 - 24, 160 + 46, 150 - 20.5, 1), (160 + 26, 150 - 28, 160 + 50, 150 - 16), (0.01, 0.01, 0.02))
    add('PWR', b, led=(160 + 38, 150 - 22.3, 6))
    f, b = backlit_cap(c, 282, 150, 104, 66, KEY, None, kind='eject', icon_s=17, ink=INK, lit_color=LEG, r=13, cap_glow=0.10,
                       ks=0.5, bevel=4.0)
    add('EJECT', b, label='REL')
    c.text('REL', 282, 204, 'chakra-petch-600.ttf', 17, (0.72, 0.80, 0.96), anchor='cm', tracking=2)
    kx, ky, kr = 222, 392, 112
    ring = lambda X, Y: np.abs(np.hypot(X - kx, Y - ky) - (kr + 16)) - 2.6
    rb = (kx - kr - 30, ky - kr - 30, kx + kr + 30, ky + kr + 30)
    c.fill(ring, rb, (0.01, 0.04, 0.16))
    c.add_lit(ring, rb, (1, 1, 1), gain=0.95, halo=9, halo_gain=0.5)
    knob(c, kx, ky, kr, mark=-62, knurl=72, ring=(0.016, 0.05, 0.17), cap=(0.70, 0.73, 0.79))
    c.text('SETUP', kx, ky + kr + 52, 'chakra-petch-700.ttf', 19, (0.80, 0.88, 1.0), anchor='cm', tracking=3)
    add('SETUP', (kx - 120, ky - 120, kx + 120, ky + 120), shape='circle')

    # ---- display: smoked bezel, light-pipe frame, positive LCD
    bez = (392, 96, 1378, 410)
    c.solid(sd_box(*bez, 22), bez, (0.014, 0.020, 0.040), bevel=7, height=0.9, ks=0.55, shadow=(0, 4, 8, 0.7), kd=0.7)
    fr_f = lambda X, Y: np.abs(sd_box(*bez, 22)(X, Y) + 6.0) - 1.6
    c.fill(fr_f, bez, (0.02, 0.06, 0.20))
    c.add_lit(fr_f, bez, (1, 1, 1), gain=0.90, halo=8, halo_gain=0.45)
    lcd = (430, 126, 1340, 386)
    lf = sd_box(*lcd, 10)
    c.gradient_fill(lf, lcd, (0.36, 0.43, 0.47), (0.58, 0.66, 0.68), angle=90.0)
    # shadow of the bezel lip along the top and left edge of the glass
    sl, X, Y = c.roi(*lcd)
    m = c.aa(lf(X, Y))
    lip = np.exp(-np.clip(Y - lcd[1], 0, None) / 9.0) * 0.20 + np.exp(-np.clip(X - lcd[0], 0, None) / 7.0) * 0.10
    c.rgb[sl] *= (1 - lip * m)[..., None]
    # the backlight: bright when on, tinted by ILLUM
    c.add_lit(lf, lcd, (1, 1, 1), gain=0.80, halo=0, halo_gain=0)
    c.glare(lf, lcd, strength=0.11, angle=-16, width=0.20, offset=0.32)
    c.glare(lf, lcd, strength=0.05, angle=-16, width=0.07, offset=0.74)
    spec['display'] = dict(kind='LCD7', rect=list(lcd))

    # ---- preset keys
    for i in range(6):
        x = 480 + i * 162
        f, b = backlit_cap(c, x, 482, 142, 66, KEYP, str(i + 1), ink=INK, lit_color=LEG, size=36, r=14, tex=tex, tex_amt=0.03,
                           cap_glow=0.10, fnt='chakra-petch-700.ttf', ks=0.5, bevel=4.0)
        add(f'P{i + 1}', b)

    # ---- brand strip under the presets
    c.text('AURALINE', 409, 574, 'michroma-400.ttf', 34, (0.90, 0.95, 1.0), anchor='lm', tracking=5)
    c.text('AL-390', 409 + 330, 576, 'rajdhani-600.ttf', 26, (0.62, 0.74, 0.96), anchor='lm', tracking=3)
    c.text('DIGITAL STEREO RECEIVER', 1361, 576, 'chakra-petch-600.ttf', 18, (0.62, 0.74, 0.96), anchor='rm', tracking=3)
    c.text('AURALINE', 409, 574, 'michroma-400.ttf', 34, (1, 1, 1), anchor='lm', tracking=5, layer='lit', gain=0.25, halo=5)

    # ---- right zone: 3 x 3 function keys
    grid = [['BAND', 'DISP', 'LOUD'], ['EQ', 'MUTE', 'ILLUM'], ['PSCAN', 'NR', 'MONO']]
    legend = dict(BAND='BAND', DISP='DISP', LOUD='LOUD', EQ='EQ', MUTE='MUTE', ILLUM='ILLUM', PSCAN='P.SCAN', NR='NR', MONO='MONO')
    cols = [1562, 1752, 1942]
    for r_i, row in enumerate(grid):
        y = 154 + r_i * 96
        for c_i, fn in enumerate(row):
            x = cols[c_i]
            f, b = backlit_cap(c, x, y, 172, 78, KEY, legend[fn], ink=INK, lit_color=LEG, size=29, r=13, cap_glow=0.08, ks=0.5,
                               fnt='chakra-petch-700.ttf', bevel=3.8, tracking=2, tex=tex, tex_amt=0.03)
            c.fill(sd_box(x + 56, y - 31, x + 72, y - 27.5, 1), (x + 52, y - 35, x + 76, y - 23), (0.01, 0.01, 0.02))
            add(fn, b, led=(x + 64, y - 29.3, 6.5))

    # ---- seek pair
    f, b = backlit_cap(c, 1636, 486, 190, 96, KEYP, None, kind='seek_l', icon_s=22, ink=INK, lit_color=LEG, r=16, cap_glow=0.10, ks=0.5, bevel=4.2)
    add('SEEK_DN', b)
    f, b = backlit_cap(c, 1860, 486, 190, 96, KEYP, None, kind='seek_r', icon_s=22, ink=INK, lit_color=LEG, r=16, cap_glow=0.10, ks=0.5, bevel=4.2)
    add('SEEK_UP', b)
    c.text('HOLD TO SCAN', 1748, 562, 'chakra-petch-600.ttf', 16, (0.62, 0.74, 0.96), anchor='cm', tracking=3)

    wjol_badge(c, 952, 576, 138, 32, body=(0.01, 0.03, 0.12), edge=(0.30, 0.50, 0.95), c1=(0.40, 0.90, 1.0), c2=(0.9, 0.95, 1.0))

    # ---- plastic sheen over the whole face (glossy, translucent)
    c.glare(face_f, inner, strength=0.17, angle=-14, width=0.34, offset=0.30)
    c.glare(face_f, inner, strength=0.07, angle=-14, width=0.10, offset=0.78)
    return c, spec

if __name__ == '__main__':
    import time
    t = time.time()
    c, spec = build()
    c.preview('auraline_on.png', lit_gain=1.0, tint=(0.18, 0.85, 0.91))
    c.preview('auraline_off.png', lit_gain=0.0)
    print('built in %.1fs' % (time.time() - t))
