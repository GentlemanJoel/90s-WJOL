"""KYOTEX KD-770 - double-DIN graphite receiver with a purple spectrum analyzer and a (decorative) MiniDisc slot."""
import math, sys
import numpy as np
import os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
from fpkit import *

W, H = 2172, 1158
EXPORT = dict(thumb_text='93.3', thumb_font='orbitron-700.ttf', tint_index=5, thumb_dy=0.22)
UNIT = (60, 60, 2112, 1098)

def build():
    c = Canvas(W, H, ss=2)
    spec = dict(id='kyotex', brand='KYOTEX', model='KD-770', blurb='Double-DIN - purple spectrum analyzer, MD slot',
                W=W, H=H, unit=list(UNIT), controls=[], levers=[], display={}, tint='#B45CFF', tint_name='Violet',
                mount='headunit_dd_mount')
    ctl = spec['controls']
    def add(fn, box, shape='rect', led=None, label=''):
        d = dict(fn=fn, rect=[round(v, 1) for v in box], shape=shape)
        if led: d['led'] = [round(v, 1) for v in led]
        if label: d['label'] = label
        ctl.append(d)

    inner = unit_body(c, UNIT, radius=38, face=(0.058, 0.060, 0.074), face_tex='h', face_tex_amt=0.10,
                      trim=(0.34, 0.36, 0.41), trim_w=10, face_grad=(1.22, 0.82))
    tex = c.grain(0.8)
    KEY = (0.095, 0.098, 0.118)
    INK = (0.68, 0.69, 0.76)
    LEG = (1.0, 1.0, 1.0)

    groove(c, 300, 98, 300, 1060)
    groove(c, 1690, 98, 1690, 1060)

    # ---- brand strip
    c.text('KYOTEX', 340, 120, 'audiowide-400.ttf', 52, (0.86, 0.87, 0.93), anchor='lm', tracking=6, skew=0.12)
    c.text('KYOTEX', 340, 120, 'audiowide-400.ttf', 52, (1, 1, 1), anchor='lm', tracking=6, skew=0.12, layer='lit', gain=0.20, halo=6)
    c.text('KD-770  /  MD  CD  TUNER', 1630, 124, 'chakra-petch-600.ttf', 22, (0.56, 0.58, 0.66), anchor='rm', tracking=4)

    def slit(x, y, dx=26):
        c.fill(sd_box(x + dx - 8, y - 29, x + dx + 8, y - 25.5, 1), (x + dx - 12, y - 33, x + dx + 12, y - 21), (0.01, 0.01, 0.012))
        return (x + dx, y - 27.3, 6)

    # ---- left column
    col = [('EJECT', 'eject', None, 232), ('PWR', 'power', None, 332), ('PSCAN', None, 'P.SCAN', 432), ('NR', None, 'NR', 532), ('MONO', None, 'MONO', 632)]
    for fn, kind, lg, y in col:
        f, b = backlit_cap(c, 195, y, 150, 76, KEY, lg, kind=kind, icon_s=19, ink=INK, lit_color=LEG, size=22, r=12, cap_glow=0.0,
                           ks=0.45, fnt='chakra-petch-700.ttf', bevel=3.8, tex=tex, tex_amt=0.04, tracking=1)
        led = None if fn == 'EJECT' else slit(195, y, 50)
        add(fn, b, led=led, label='REL' if fn == 'EJECT' else '')
    c.text('REL', 195, 284, 'chakra-petch-600.ttf', 15, (0.52, 0.54, 0.62), anchor='cm', tracking=2)

    # ---- display
    bez = (306, 166, 1664, 616)
    c.solid(sd_box(*bez, 20), bez, (0.12, 0.125, 0.145), bevel=7, height=0.9, ks=0.55, shadow=(0, 5, 10, 0.7), metal=0.40,
            tex=c.brush('h'), tex_amt=0.12)
    g = (330, 188, 1640, 594)
    c.solid(sd_box(*g, 12), g, (0.016, 0.010, 0.026), bevel=6, height=-0.5, ks=0.0, kd=0.8, inner_dark=0.5)
    gl = (340, 196, 1630, 586)
    c.fill(sd_box(*gl, 8), gl, (0.020, 0.010, 0.040), alpha=0.94)
    c.add_lit(sd_box(*gl, 8), gl, (1, 1, 1), gain=0.045, halo=0, halo_gain=0)
    c.glare(sd_box(*gl, 8), gl, strength=0.09, angle=-14, width=0.22, offset=0.30)
    c.glare(sd_box(*gl, 8), gl, strength=0.04, angle=-14, width=0.08, offset=0.72)
    spec['display'] = dict(kind='SPEC', rect=list(gl))
    acc = sd_box(340, 628, 1630, 631.5, 1.5)
    c.fill(acc, (334, 622, 1636, 638), (0.08, 0.04, 0.14))
    c.add_lit(acc, (334, 622, 1636, 638), (1, 1, 1), gain=0.80, halo=7, halo_gain=0.45)

    # ---- presets + function keys
    xs = [435 + 220 * i for i in range(6)]
    for i, x in enumerate(xs):
        f, b = backlit_cap(c, x, 700, 190, 84, KEY, str(i + 1), ink=INK, lit_color=LEG, size=44, r=14, tex=tex, tex_amt=0.04,
                           cap_glow=0.0, fnt='chakra-petch-700.ttf', ks=0.45, bevel=4.0)
        pip = sd_circle(x - 74, 672, 4.5)
        c.fill(pip, (x - 80, 666, x - 68, 678), (0.04, 0.03, 0.07))
        c.add_lit(pip, (x - 80, 666, x - 68, 678), (1, 1, 1), gain=0.9, halo=5, halo_gain=0.4)
        add(f'P{i + 1}', b)
    fk = [('BAND', 'BAND'), ('LOUD', 'LOUD'), ('EQ', 'EQ'), ('DISP', 'DISP'), ('MUTE', 'MUTE'), ('ILLUM', 'ILLUM')]
    for x, (fn, lg) in zip(xs, fk):
        f, b = backlit_cap(c, x, 806, 190, 66, KEY, lg, ink=INK, lit_color=LEG, size=22, r=12, cap_glow=0.0, ks=0.45,
                           fnt='chakra-petch-700.ttf', bevel=3.6, tracking=2, tex=tex, tex_amt=0.04)
        led = slit(x, 806, 66)
        add(fn, b, led=led)

    # ---- MiniDisc slot (decorative)
    md = (340, 894, 1630, 1004)
    c.solid(sd_box(*md, 18), md, (0.17, 0.175, 0.20), bevel=6, height=0.9, ks=0.55, shadow=(0, 4, 9, 0.7), metal=0.7,
            tex=c.brush('h'), tex_amt=0.14)
    slot = (372, 930, 1598, 968)
    c.solid(sd_box(*slot, 8), slot, (0.008, 0.008, 0.012), bevel=5, height=-0.6, ks=0.0, kd=0.9, inner_dark=0.6)
    lip = sd_box(384, 960, 1586, 963.5, 1.5)
    c.fill(lip, (378, 954, 1592, 970), (0.08, 0.04, 0.14))
    c.add_lit(lip, (378, 954, 1592, 970), (1, 1, 1), gain=0.70, halo=6, halo_gain=0.4)
    c.text('MINIDISC', 372, 912, 'chakra-petch-700.ttf', 20, (0.22, 0.23, 0.27), anchor='lm', tracking=4)
    c.text('DIGITAL AUDIO', 1598, 912, 'chakra-petch-600.ttf', 17, (0.28, 0.29, 0.33), anchor='rm', tracking=4)
    c.text('KYOTEX  AUTO-LOAD', 372, 988, 'rajdhani-600.ttf', 20, (0.30, 0.31, 0.36), anchor='lm', tracking=3)
    c.text('MD', 1598, 988, 'audiowide-400.ttf', 22, (0.30, 0.31, 0.36), anchor='rm', tracking=2)
    c.glare(sd_box(*md, 18), md, strength=0.08, angle=-8, width=0.30, offset=0.30)

    # ---- right zone: knob, seek keys, vents
    kx, ky, kr = 1895, 394, 150
    ring = lambda X, Y: np.abs(np.hypot(X - kx, Y - ky) - (kr + 20)) - 3.2
    rb = (kx - kr - 40, ky - kr - 40, kx + kr + 40, ky + kr + 40)
    c.fill(ring, rb, (0.05, 0.03, 0.09))
    c.add_lit(ring, rb, (1, 1, 1), gain=0.95, halo=10, halo_gain=0.5)
    knob(c, kx, ky, kr, mark=-62, knurl=90, ring=(0.05, 0.05, 0.06), cap=(0.58, 0.60, 0.66))
    wjol_badge(c, 880, 120, 150, 34, body=(0.05, 0.05, 0.08), edge=(0.40, 0.42, 0.55), c1=(0.60, 0.80, 1.0))
    c.text('SETUP', kx, ky + kr + 58, 'chakra-petch-700.ttf', 22, (0.62, 0.64, 0.72), anchor='cm', tracking=3)
    add('SETUP', (kx - 156, ky - 156, kx + 156, ky + 156), shape='circle')
    f, b = backlit_cap(c, 1802, 770, 160, 104, KEY, None, kind='seek_l', icon_s=22, ink=INK, lit_color=LEG, r=14, cap_glow=0, ks=0.45, bevel=4.0)
    add('SEEK_DN', b)
    f, b = backlit_cap(c, 1988, 770, 160, 104, KEY, None, kind='seek_r', icon_s=22, ink=INK, lit_color=LEG, r=14, cap_glow=0, ks=0.45, bevel=4.0)
    add('SEEK_UP', b)
    c.text('HOLD TO SCAN', 1895, 846, 'chakra-petch-600.ttf', 16, (0.52, 0.54, 0.62), anchor='cm', tracking=3)
    vent_slots(c, 1740, 920, 2050, 990, 5, color=(0.01, 0.01, 0.015), w=6)
    for sx, sy in ((100, 102), (2072, 102), (100, 1056), (2072, 1056)):
        screw(c, sx, sy, 7, (0.36, 0.37, 0.40))
    return c, spec

if __name__ == '__main__':
    import time
    t = time.time()
    c, spec = build()
    c.preview('kyotex_on.png', lit_gain=1.0, tint=(0.71, 0.36, 1.0))
    c.preview('kyotex_off.png', lit_gain=0.0)
    print('built in %.1fs' % (time.time() - t))
