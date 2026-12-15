"""ZENTRIX ZX-6000 - silver "super tuner" receiver with a big pixel-graphic display and blue lighting."""
import math, sys
import numpy as np
import os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
from fpkit import *

W, H = 2172, 724
EXPORT = dict(thumb_text='100.9', thumb_font='orbitron-700.ttf', tint_index=4)
UNIT = (60, 60, 2112, 664)

def build():
    c = Canvas(W, H, ss=2)
    spec = dict(id='zentrix', brand='ZENTRIX', model='ZX-6000', blurb='Silver tuner - pixel graphic display, spectrum',
                W=W, H=H, unit=list(UNIT), controls=[], levers=[], display={}, tint='#3C8CFF', tint_name='Blue')
    ctl = spec['controls']
    def add(fn, box, shape='rect', led=None, label=''):
        d = dict(fn=fn, rect=[round(v, 1) for v in box], shape=shape)
        if led: d['led'] = [round(v, 1) for v in led]
        if label: d['label'] = label
        ctl.append(d)

    # silver face, chrome trim
    unit_body(c, UNIT, radius=34, face=(0.50, 0.52, 0.56), face_tex='h', face_tex_amt=0.13,
              trim=(0.76, 0.78, 0.82), trim_w=10, face_grad=(1.14, 0.84))
    tex = c.grain(0.8)
    RUBBER = (0.085, 0.09, 0.10)
    INK = (0.84, 0.87, 0.92)

    # ---- panel seams
    groove(c, 1432, 96, 1432, 632)
    groove(c, 236, 96, 236, 632)

    # ---- brand strip
    c.text('ZENTRIX', 270, 100, 'saira-condensed-800.ttf', 50, (0.07, 0.08, 0.10), anchor='lm', tracking=5, skew=0.10)
    c.text('ULTRA TUNER III', 1370, 100, 'chakra-petch-600.ttf', 20, (0.10, 0.11, 0.13), anchor='rm', tracking=3)
    # little blue lamp-bar after the name (lit)
    bar = sd_box(520, 96, 640, 104, 4)
    c.fill(bar, (510, 90, 650, 110), (0.06, 0.08, 0.14))
    c.add_lit(bar, (510, 90, 650, 110), (1, 1, 1), gain=0.9, halo=7, halo_gain=0.5)

    # ---- release key (left)
    f, b = backlit_cap(c, 150, 262, 100, 84, RUBBER, None, kind='eject', icon_s=18, ink=INK, lit_color=(1, 1, 1),
                       r=10, cap_glow=0.0, ks=0.4)
    c.text('REL', 150, 322, 'chakra-petch-600.ttf', 19, (0.12, 0.13, 0.15), anchor='cm', tracking=2)
    add('EJECT', (100, 220, 200, 304), label='REL')

    # ---- display (big black glass in a chrome bezel)
    disp = (270, 150, 1370, 458)
    bez = (disp[0] - 18, disp[1] - 16, disp[2] + 18, disp[3] + 16)
    c.solid(sd_box(*bez, 18), bez, (0.60, 0.62, 0.66), bevel=6, height=1.0, ks=0.55, shadow=(0, 4, 8, 0.7), metal=0.9,
            tex=c.brush('h'), tex_amt=0.12)
    g = (disp[0] - 8, disp[1] - 8, disp[2] + 8, disp[3] + 8)
    c.solid(sd_box(*g, 12), g, (0.012, 0.014, 0.020), bevel=7, height=-0.6, ks=0.0, kd=0.8, inner_dark=0.6)
    c.fill(sd_box(*disp, 8), disp, (0.004, 0.006, 0.014), alpha=0.92)
    c.glare(sd_box(*disp, 8), disp, strength=0.10, angle=-18, width=0.22, offset=0.30)
    c.glare(sd_box(*disp, 8), disp, strength=0.05, angle=-18, width=0.08, offset=0.70)
    c.add_lit(sd_box(*disp, 8), disp, (1, 1, 1), gain=0.035, halo=0, halo_gain=0)
    spec['display'] = dict(kind='GFX', rect=list(disp))

    # ---- preset keys (big flat rubber keys with a lit underline)
    cx0, pitch = 361.5, 183.0
    for i in range(6):
        x = cx0 + i * pitch
        f, b = backlit_cap(c, x, 534, 165, 64, RUBBER, str(i + 1), ink=INK, size=40, r=10, tex=tex, tex_amt=0.04,
                           cap_glow=0.0, fnt='chakra-petch-700.ttf', ks=0.40, bevel=3.5)
        ul = sd_box(x - 52, 556, x + 52, 559.5, 1.5)
        c.fill(ul, (x - 56, 552, x + 56, 563), (0.05, 0.07, 0.11))
        c.add_lit(ul, (x - 56, 552, x + 56, 563), (1, 1, 1), gain=0.85, halo=6, halo_gain=0.45)
        add('P%d' % (i + 1), b)

    # ---- function keys (second row)
    fk = [('BAND', 'BAND'), ('LOUD', 'LOUD'), ('EQ', 'EQ'), ('DISP', 'DISP'), ('MUTE', 'MUTE'), ('ILLUM', 'ILLUM')]
    for i, (fn, lg) in enumerate(fk):
        x = cx0 + i * pitch
        f, b = backlit_cap(c, x, 612, 165, 46, RUBBER, lg, ink=INK, size=21, r=9, cap_glow=0.0, ks=0.4,
                           fnt='chakra-petch-700.ttf', bevel=3.2, tracking=2, tex=tex, tex_amt=0.04)
        c.fill(sd_box(x + 56, 596, x + 72, 599.5, 1), (x + 52, 592, x + 76, 604), (0.02, 0.02, 0.03))
        add(fn, b, led=(x + 64, 597.7, 6) if fn in ('LOUD', 'EQ', 'MUTE', 'BAND', 'DISP', 'ILLUM') else None)

    # ---- right strip: PWR / P.SCAN / NR / MONO
    rk = [('PWR', 'power', None), ('PSCAN', None, 'P.SCAN'), ('NR', None, 'NR'), ('MONO', None, 'MONO')]
    for i, (fn, kind, lg) in enumerate(rk):
        y = 184 + i * 98
        f, b = backlit_cap(c, 1540, y, 168, 82, RUBBER, lg, kind=kind, icon_s=22, ink=INK, size=28 if lg else 26,
                           r=10, cap_glow=0.0, ks=0.4, fnt='chakra-petch-700.ttf', bevel=3.4, tex=tex, tex_amt=0.04, tracking=1)
        c.fill(sd_box(1540 + 56, y - 32, 1540 + 72, y - 28.5, 1), (1540 + 52, y - 36, 1540 + 76, y - 24), (0.02, 0.02, 0.03))
        add(fn, b, led=(1540 + 64, y - 30.3, 6.5))

    # ---- knob with a lit ring
    kx, ky, kr = 1800, 296, 120
    ring = lambda X, Y: np.abs(np.hypot(X - kx, Y - ky) - (kr + 18)) - 3.0
    rb = (kx - kr - 30, ky - kr - 30, kx + kr + 30, ky + kr + 30)
    c.fill(ring, rb, (0.04, 0.05, 0.08))
    c.add_lit(ring, rb, (1, 1, 1), gain=0.95, halo=9, halo_gain=0.5)
    knob(c, kx, ky, kr, mark=-62, knurl=84, ring=(0.04, 0.045, 0.05), cap=(0.66, 0.68, 0.72))
    c.text('SETUP', kx, ky + kr + 46, 'chakra-petch-700.ttf', 20, (0.10, 0.11, 0.13), anchor='cm', tracking=3)
    add('SETUP', (kx - 125, ky - 125, kx + 125, ky + 125), shape='circle')

    # ---- seek keys
    f, b = backlit_cap(c, 1712, 560, 150, 84, RUBBER, None, kind='seek_l', icon_s=24, ink=INK, r=10, cap_glow=0, ks=0.4, bevel=3.4)
    add('SEEK_DN', b)
    f, b = backlit_cap(c, 1888, 560, 150, 84, RUBBER, None, kind='seek_r', icon_s=24, ink=INK, r=10, cap_glow=0, ks=0.4, bevel=3.4)
    add('SEEK_UP', b)
    c.text('MODEL ZX-6000', 1800, 632, 'chakra-petch-600.ttf', 17, (0.14, 0.15, 0.17), anchor='cm', tracking=3)

    wjol_badge(c, 930, 100, 150, 34, body=(0.05, 0.06, 0.09), edge=(0.30, 0.34, 0.42), c1=(0.35, 0.60, 1.0))

    for sx, sy in ((100, 102), (2072, 102), (100, 622), (2072, 622)):
        screw(c, sx, sy, 7)
    return c, spec

if __name__ == '__main__':
    import time
    t = time.time()
    c, spec = build()
    c.preview('zentrix_on.png', lit_gain=1.0, tint=(0.24, 0.55, 1.0))
    c.preview('zentrix_off.png', lit_gain=0.0)
    print('built in %.1fs' % (time.time() - t))
