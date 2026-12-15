"""DELCOR DC-190 - a plain 1990 factory radio: gray plastic, small amber LCD with chunky digits,
stubby buttons, a cassette slot, and a single, slightly uneven amber backlight."""
import math, sys
import numpy as np
import os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
from fpkit import *

W, H = 2172, 724
EXPORT = dict(thumb_text='93.3', thumb_font='orbitron-700.ttf', tint_index=1, thumb_ink=(0.10, 0.06, 0.02), thumb_dy=0.02)
UNIT = (60, 60, 2112, 664)

def build():
    c = Canvas(W, H, ss=2)
    spec = dict(id='delcor', brand='DELCOR', model='DC-190', blurb='Plain 1990 factory radio - cassette slot, amber LCD',
                W=W, H=H, unit=list(UNIT), controls=[], levers=[], display={}, tint='#FFB000', tint_name='Amber')
    ctl = spec['controls']
    def add(fn, box, shape='rect', led=None, label=''):
        d = dict(fn=fn, rect=[round(v, 1) for v in box], shape=shape)
        if led: d['led'] = [round(v, 1) for v in led]
        if label: d['label'] = label
        ctl.append(d)

    inner = unit_body(c, UNIT, radius=22, face=(0.235, 0.238, 0.232), face_tex='g', face_tex_amt=0.30,
                      trim=(0.045, 0.045, 0.05), trim_w=10, face_grad=(1.10, 0.90))
    tex = c.grain(0.8)
    BTN = (0.36, 0.36, 0.34)
    INK = (0.86, 0.85, 0.80)
    KN = (0.075, 0.075, 0.08)

    # ---- printed brand line (no lights, like cheap plastic)
    c.text('DELCOR', 500, 100, 'rajdhani-700.ttf', 40, (0.74, 0.74, 0.70), anchor='lm', tracking=4)
    c.text('DC-190', 700, 102, 'rajdhani-600.ttf', 28, (0.55, 0.55, 0.52), anchor='lm', tracking=3)
    c.text('AM / FM  STEREO  CASSETTE', 1540, 102, 'chakra-petch-600.ttf', 18, (0.52, 0.52, 0.49), anchor='rm', tracking=3)

    # ---- small LCD in a cheap black bezel
    bez = (656, 128, 1364, 318)
    c.solid(sd_box(*bez, 8), bez, (0.03, 0.03, 0.032), bevel=5, height=0.7, ks=0.25, shadow=(0, 3, 5, 0.6))
    lcd = (684, 150, 1336, 296)
    lf = sd_box(*lcd, 5)
    c.gradient_fill(lf, lcd, (0.43, 0.40, 0.25), (0.58, 0.54, 0.34), angle=90.0)
    sl, X, Y = c.roi(*lcd)
    m = c.aa(lf(X, Y))
    lip = np.exp(-np.clip(Y - lcd[1], 0, None) / 8.0) * 0.22
    c.rgb[sl] *= (1 - lip * m)[..., None]
    # uneven aging backlight: brighter near the left, dim corner at the right, a soft hot patch
    c.add_lit(lf, lcd, (1, 1, 1), gain=0.80, halo=0, halo_gain=0)
    sl, X, Y = c.roi(*lcd)
    u = (X / c.ss - lcd[0]) / (lcd[2] - lcd[0]); v = (Y / c.ss - lcd[1]) / (lcd[3] - lcd[1])
    patch = 0.62 + 0.38 * np.exp(-((u - 0.28) ** 2 / 0.10 + (v - 0.45) ** 2 / 0.45)) - 0.20 * np.clip(u - 0.62, 0, None) * 2.4
    c.lit[sl] *= np.clip(patch, 0.30, 1.0)[..., None]
    c.glare(lf, lcd, strength=0.06, angle=-12, width=0.2, offset=0.35)
    spec['display'] = dict(kind='LCD7', rect=list(lcd))

    # ---- WJOL sticker (cream paper, a little crooked is not possible here, so slightly off center)
    wjol_badge(c, 1520, 224, 176, 56, body=(0.80, 0.74, 0.50), edge=(0.55, 0.14, 0.10), c1=(0.62, 0.08, 0.06),
               c2=(0.10, 0.10, 0.10), size=26, lit_gain=0.0, r=6)
    c.text('93.3  FM', 1520, 262, 'chakra-petch-600.ttf', 13, (0.35, 0.30, 0.20), anchor='cm', tracking=3)

    # ---- cassette slot
    slot = (470, 364, 1580, 436)
    c.solid(sd_box(*slot, 6), slot, (0.04, 0.04, 0.045), bevel=6, height=-0.5, ks=0.1, kd=0.8, inner_dark=0.6)
    inner_slot = (490, 386, 1560, 414)
    c.fill(sd_box(*inner_slot, 3), inner_slot, (0.006, 0.006, 0.008))
    c.text('CASSETTE', 1560, 452, 'chakra-petch-600.ttf', 14, (0.50, 0.50, 0.47), anchor='rm', tracking=3)

    # ---- left: knob and four stubby keys
    kx, ky, kr = 250, 230, 100
    knob(c, kx, ky, kr, mark=-62, knurl=40, ring=KN, cap=(0.20, 0.20, 0.21))
    c.text('SETUP', kx, ky + kr + 34, 'chakra-petch-700.ttf', 17, (0.70, 0.70, 0.66), anchor='cm', tracking=3)
    add('SETUP', (kx - 108, ky - 108, kx + 108, ky + 108), shape='circle')
    for (fn, lg, x, y) in (('PWR', 'PWR', 182, 500), ('BAND', 'BAND', 318, 500), ('LOUD', 'LOUD', 182, 590), ('DISP', 'DISP', 318, 590)):
        f, b = backlit_cap(c, x, y, 118, 62, BTN, lg, ink=(0.10, 0.10, 0.10), lit_color=(1, 1, 1), size=22, r=7, tex=tex,
                           tex_amt=0.05, cap_glow=0.0, ks=0.25, bevel=3.2, fnt='chakra-petch-700.ttf', tracking=1)
        add(fn, b)

    # ---- preset row
    for i in range(6):
        x = 560 + i * 158
        f, b = backlit_cap(c, x, 548, 136, 66, BTN, str(i + 1), ink=(0.10, 0.10, 0.10), size=34, r=7, tex=tex, tex_amt=0.05,
                           cap_glow=0.0, ks=0.25, bevel=3.2, fnt='chakra-petch-700.ttf')
        add(f'P{i + 1}', b)
    c.text('PRESET', 560 + 2.5 * 158, 602, 'chakra-petch-600.ttf', 14, (0.50, 0.50, 0.47), anchor='cm', tracking=4)

    # ---- right: eject and seek
    f, b = backlit_cap(c, 1730, 400, 140, 70, BTN, None, kind='eject', icon_s=20, ink=(0.10, 0.10, 0.10), r=7, tex=tex, tex_amt=0.05,
                       cap_glow=0.0, ks=0.25, bevel=3.2)
    add('EJECT', b, label='EJ')
    f, b = backlit_cap(c, 1810, 548, 150, 74, BTN, None, kind='seek_l', icon_s=22, ink=(0.10, 0.10, 0.10), r=7, tex=tex, tex_amt=0.05,
                       cap_glow=0.0, ks=0.25, bevel=3.2)
    add('SEEK_DN', b)
    f, b = backlit_cap(c, 1990, 548, 150, 74, BTN, None, kind='seek_r', icon_s=22, ink=(0.10, 0.10, 0.10), r=7, tex=tex, tex_amt=0.05,
                       cap_glow=0.0, ks=0.25, bevel=3.2)
    add('SEEK_UP', b)
    c.text('HOLD TO SCAN', 1900, 612, 'chakra-petch-600.ttf', 14, (0.50, 0.50, 0.47), anchor='cm', tracking=3)

    for sx, sy in ((100, 102), (2072, 102), (100, 622), (2072, 622)):
        screw(c, sx, sy, 6, (0.20, 0.20, 0.21))
    return c, spec

if __name__ == '__main__':
    import time
    t = time.time()
    c, spec = build()
    c.preview('delcor_on.png', lit_gain=1.0, tint=(1.0, 0.69, 0.0))
    c.preview('delcor_off.png', lit_gain=0.0)
    print('built in %.1fs' % (time.time() - t))
