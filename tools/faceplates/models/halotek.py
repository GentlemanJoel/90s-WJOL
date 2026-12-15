"""HALOTEK HX-82 - matte black digital tuner with an amber two-line dot-matrix display."""
import math, sys
import numpy as np
import os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
from fpkit import *

W, H = 2172, 724
EXPORT = dict(thumb_text='93.3', thumb_font='share-tech-mono-400.ttf', tint_index=1, thumb_dy=0.10)
UNIT = (60, 60, 2112, 664)

def build():
    c = Canvas(W, H, ss=2)
    spec = dict(id='halotek', brand='HALOTEK', model='HX-82', blurb='Matte black - amber dot-matrix, key grid',
                W=W, H=H, unit=list(UNIT), controls=[], levers=[], display={}, tint='#FFB000', tint_name='Amber')
    ctl = spec['controls']
    def add(fn, box, shape='rect', led=None, label=''):
        d = dict(fn=fn, rect=[round(v, 1) for v in box], shape=shape)
        if led: d['led'] = [round(v, 1) for v in led]
        if label: d['label'] = label
        ctl.append(d)

    inner = unit_body(c, UNIT, radius=30, face=(0.040, 0.042, 0.047), face_tex='g', face_tex_amt=0.45,
                      trim=(0.16, 0.165, 0.18), trim_w=10, face_grad=(1.16, 0.84))
    tex = c.grain(0.8)
    RUB = (0.072, 0.075, 0.080)
    INK = (0.70, 0.70, 0.68)
    LEG = (1.0, 1.0, 1.0)

    groove(c, 252, 98, 252, 626)
    groove(c, 1518, 98, 1518, 626)

    # ---- left column: REL, PWR, NR, MONO, P.SCAN
    def slit(x, y):
        c.fill(sd_box(x + 24, y - 25, x + 40, y - 21.5, 1), (x + 20, y - 29, x + 44, y - 17), (0.01, 0.01, 0.012))
        return (x + 32, y - 23.3, 6)
    col = [('EJECT', 'eject', None, 148), ('PWR', 'power', None, 236), ('NR', None, 'NR', 324), ('MONO', None, 'MONO', 412), ('PSCAN', None, 'P.SC', 500)]
    for fn, kind, lg, y in col:
        f, b = backlit_cap(c, 156, y, 104, 66, RUB, lg, kind=kind, icon_s=17, ink=INK, lit_color=LEG, size=22, r=9, cap_glow=0.0,
                           ks=0.4, fnt='chakra-petch-700.ttf', bevel=3.4, tex=tex, tex_amt=0.05, tracking=1)
        led = None if fn == 'EJECT' else slit(156, y)
        add(fn, b, led=led, label='REL' if fn == 'EJECT' else '')
    c.text('REL', 156, 188, 'chakra-petch-600.ttf', 15, (0.55, 0.55, 0.54), anchor='cm', tracking=2)

    # ---- display: satin bezel, dark amber filter glass
    bez = (276, 100, 1494, 352)
    c.solid(sd_box(*bez, 16), bez, (0.10, 0.10, 0.11), bevel=6, height=0.9, ks=0.55, shadow=(0, 4, 8, 0.7), metal=0.25,
            tex=c.brush('h'), tex_amt=0.10)
    g = (296, 120, 1474, 332)
    c.solid(sd_box(*g, 10), g, (0.020, 0.012, 0.006), bevel=6, height=-0.5, ks=0.0, kd=0.8, inner_dark=0.5)
    gl = (300, 126, 1470, 326)
    c.fill(sd_box(*gl, 6), gl, (0.045, 0.018, 0.004), alpha=0.92)
    c.add_lit(sd_box(*gl, 6), gl, (1, 1, 1), gain=0.05, halo=0, halo_gain=0)
    c.glare(sd_box(*gl, 6), gl, strength=0.09, angle=-14, width=0.22, offset=0.30)
    c.glare(sd_box(*gl, 6), gl, strength=0.04, angle=-14, width=0.08, offset=0.72)
    spec['display'] = dict(kind='DOT', rect=list(gl))
    acc = sd_box(300, 366, 1470, 369.5, 1.5)
    c.fill(acc, (294, 360, 1476, 376), (0.10, 0.05, 0.01))
    c.add_lit(acc, (294, 360, 1476, 376), (1, 1, 1), gain=0.75, halo=6, halo_gain=0.4)

    # ---- preset keys + function keys
    xs = [435 + 180 * i for i in range(6)]
    for i, x in enumerate(xs):
        f, b = backlit_cap(c, x, 436, 160, 74, RUB, str(i + 1), ink=INK, lit_color=LEG, size=40, r=9, tex=tex, tex_amt=0.05,
                           cap_glow=0.0, fnt='chakra-petch-700.ttf', ks=0.4, bevel=3.6)
        add(f'P{i + 1}', b)
    fk = [('BAND', 'BAND'), ('LOUD', 'LOUD'), ('EQ', 'EQ'), ('DISP', 'DISP'), ('MUTE', 'MUTE'), ('ILLUM', 'ILLUM')]
    for x, (fn, lg) in zip(xs, fk):
        f, b = backlit_cap(c, x, 526, 160, 58, RUB, lg, ink=INK, lit_color=LEG, size=21, r=9, cap_glow=0.0, ks=0.4,
                           fnt='chakra-petch-700.ttf', bevel=3.2, tracking=2, tex=tex, tex_amt=0.05)
        led = slit(x + 30, 526)
        add(fn, b, led=(led[0] + 30 - 30 + 0, led[1], led[2]))

    # ---- brand strip
    ring = lambda X, Y: np.abs(np.hypot(X - 316, Y - 600) - 14) - 3.0
    c.fill(ring, (296, 580, 336, 620), (0.80, 0.09, 0.06))
    c.add_lit(ring, (296, 580, 336, 620), (1, 1, 1), gain=0.35, halo=5, halo_gain=0.25)
    c.fill(sd_circle(316, 600, 5.5), (306, 590, 326, 610), (0.80, 0.09, 0.06))
    c.text('HALOTEK', 346, 600, 'oxanium-700.ttf', 36, (0.86, 0.86, 0.84), anchor='lm', tracking=6)
    c.text('HX-82', 346 + 270, 602, 'rajdhani-600.ttf', 26, (0.52, 0.52, 0.52), anchor='lm', tracking=3)
    c.text('DIGITAL TUNER  /  QUARTZ LOCK', 1494, 602, 'chakra-petch-600.ttf', 17, (0.50, 0.50, 0.50), anchor='rm', tracking=3)

    # ---- right zone: knob with a satin chrome ring, seek keys
    kx, ky, kr = 1790, 248, 124
    knob(c, kx, ky, kr, mark=-62, knurl=84, ring=(0.040, 0.042, 0.046), cap=(0.60, 0.62, 0.66))
    dots = [(kx + math.cos(math.radians(a)) * (kr + 24), ky + math.sin(math.radians(a)) * (kr + 24)) for a in range(-210, 31, 20)]
    for dx_, dy_ in dots:
        f_ = sd_circle(dx_, dy_, 3.0)
        c.fill(f_, (dx_ - 4, dy_ - 4, dx_ + 4, dy_ + 4), (0.22, 0.22, 0.22))
        c.add_lit(f_, (dx_ - 4, dy_ - 4, dx_ + 4, dy_ + 4), (1, 1, 1), gain=0.9, halo=4, halo_gain=0.4)
    wjol_badge(c, 868, 602, 140, 32, body=(0.03, 0.03, 0.035), edge=(0.30, 0.30, 0.32), c1=(1.0, 0.70, 0.10), c2=(0.85, 0.85, 0.84))
    c.text('SETUP', kx, ky + kr + 58, 'chakra-petch-700.ttf', 19, (0.66, 0.66, 0.64), anchor='cm', tracking=3)
    add('SETUP', (kx - 128, ky - 128, kx + 128, ky + 128), shape='circle')
    f, b = backlit_cap(c, 1676, 528, 170, 86, RUB, None, kind='seek_l', icon_s=20, ink=INK, lit_color=LEG, r=11, cap_glow=0, ks=0.4, bevel=3.6)
    add('SEEK_DN', b)
    f, b = backlit_cap(c, 1904, 528, 170, 86, RUB, None, kind='seek_r', icon_s=20, ink=INK, lit_color=LEG, r=11, cap_glow=0, ks=0.4, bevel=3.6)
    add('SEEK_UP', b)
    for sx, sy in ((100, 102), (2072, 102), (100, 622), (2072, 622)):
        screw(c, sx, sy, 7, (0.24, 0.245, 0.25))
    return c, spec

if __name__ == '__main__':
    import time
    t = time.time()
    c, spec = build()
    c.preview('halotek_on.png', lit_gain=1.0, tint=(1.0, 0.69, 0.0))
    c.preview('halotek_off.png', lit_gain=0.0)
    print('built in %.1fs' % (time.time() - t))
