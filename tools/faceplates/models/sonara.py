"""SONARA CD-6 - black "stack" head unit with a multicolor VFD and a 6-disc CD changer (keys 1-6 are the discs)."""
import math, sys
import numpy as np
import os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
from fpkit import *

W, H = 2172, 724
EXPORT = dict(thumb_text='CD 6', thumb_font='orbitron-700.ttf', tint_index=3)
UNIT = (60, 60, 2112, 664)

def build():
    c = Canvas(W, H, ss=2)
    spec = dict(id='sonara', brand='SONARA', model='CD-6', blurb='6-disc CD changer - multicolor VFD, preset keys are discs',
                W=W, H=H, unit=list(UNIT), controls=[], levers=[], display={}, tint='#2FD9E8', tint_name='Cyan')
    ctl = spec['controls']
    def add(fn, box, shape='rect', led=None, label=''):
        d = dict(fn=fn, rect=[round(v, 1) for v in box], shape=shape)
        if led: d['led'] = [round(v, 1) for v in led]
        if label: d['label'] = label
        ctl.append(d)

    unit_body(c, UNIT, radius=34, face=(0.050, 0.052, 0.062), face_tex='h', face_tex_amt=0.10,
              trim=(0.40, 0.42, 0.47), trim_w=9, face_grad=(1.20, 0.82))
    tex = c.grain(0.8)
    KEY = (0.090, 0.093, 0.110)
    INK = (0.66, 0.68, 0.74)
    LEG = (1.0, 1.0, 1.0)

    groove(c, 236, 96, 236, 632)
    groove(c, 1612, 96, 1612, 632)

    # ---- brand strip
    c.text('SONARA', 270, 88, 'audiowide-400.ttf', 44, (0.84, 0.86, 0.92), anchor='lm', tracking=6, skew=0.10)
    c.text('SONARA', 270, 88, 'audiowide-400.ttf', 44, (1, 1, 1), anchor='lm', tracking=6, skew=0.10, layer='lit', gain=0.20, halo=6)
    c.text('CD CHANGER CONTROL  /  6 DISC', 1560, 90, 'chakra-petch-600.ttf', 20, (0.54, 0.56, 0.64), anchor='rm', tracking=4)
    # rainbow-ish lamp bar after the name
    for i, col in enumerate([(0.05, 0.12, 0.13), (0.10, 0.11, 0.04), (0.13, 0.05, 0.10)]):
        bx = 560 + i * 44
        bar = sd_box(bx, 84, bx + 36, 91, 3)
        c.fill(bar, (bx - 6, 78, bx + 42, 98), col)
        c.add_lit(bar, (bx - 6, 78, bx + 42, 98), (1, 1, 1), gain=0.9, halo=7, halo_gain=0.45)

    def slit(x, y, dx=26):
        c.fill(sd_box(x + dx - 8, y - 29, x + dx + 8, y - 25.5, 1), (x + dx - 12, y - 33, x + dx + 12, y - 21), (0.01, 0.01, 0.012))
        return (x + dx, y - 27.3, 6)

    # ---- left column: release, power, source
    f, b = backlit_cap(c, 150, 190, 108, 84, KEY, None, kind='eject', icon_s=19, ink=INK, lit_color=LEG, r=12, cap_glow=0.0, ks=0.45, bevel=3.8)
    c.text('REL', 150, 246, 'chakra-petch-600.ttf', 16, (0.52, 0.54, 0.62), anchor='cm', tracking=2)
    add('EJECT', b, label='REL')
    f, b = backlit_cap(c, 150, 330, 108, 84, KEY, None, kind='power', icon_s=19, ink=INK, lit_color=LEG, r=12, cap_glow=0.0, ks=0.45, bevel=3.8)
    add('PWR', b, led=(150 + 34, 330 - 36, 6))
    c.fill(sd_box(150 + 26, 330 - 40, 150 + 42, 330 - 36.5, 1), (150 + 22, 330 - 44, 150 + 46, 330 - 32), (0.01, 0.01, 0.012))
    f, b = backlit_cap(c, 150, 470, 108, 84, KEY, 'SRC', ink=INK, lit_color=LEG, size=26, r=12, cap_glow=0.0, ks=0.45,
                       fnt='chakra-petch-700.ttf', bevel=3.8, tracking=2, tex=tex, tex_amt=0.04)
    c.text('TUNER / CD', 150, 526, 'chakra-petch-600.ttf', 15, (0.52, 0.54, 0.62), anchor='cm', tracking=2)
    add('SRC', b)

    # ---- display
    disp = (270, 130, 1560, 460)
    bez = (disp[0] - 18, disp[1] - 16, disp[2] + 18, disp[3] + 16)
    c.solid(sd_box(*bez, 18), bez, (0.12, 0.125, 0.145), bevel=6, height=0.9, ks=0.55, shadow=(0, 4, 8, 0.7), metal=0.45,
            tex=c.brush('h'), tex_amt=0.12)
    g = (disp[0] - 8, disp[1] - 8, disp[2] + 8, disp[3] + 8)
    c.solid(sd_box(*g, 12), g, (0.010, 0.014, 0.016), bevel=7, height=-0.6, ks=0.0, kd=0.8, inner_dark=0.6)
    c.fill(sd_box(*disp, 8), disp, (0.003, 0.008, 0.010), alpha=0.94)
    c.add_lit(sd_box(*disp, 8), disp, (1, 1, 1), gain=0.03, halo=0, halo_gain=0)
    c.glare(sd_box(*disp, 8), disp, strength=0.10, angle=-16, width=0.22, offset=0.30)
    c.glare(sd_box(*disp, 8), disp, strength=0.05, angle=-16, width=0.08, offset=0.72)
    spec['display'] = dict(kind='VFD', rect=list(disp))

    # ---- disc keys (= presets 1-6)
    pitch = 205
    xs = [915 + (i - 2.5) * pitch for i in range(6)]
    for i, x in enumerate(xs):
        f, b = backlit_cap(c, x, 535, 186, 82, KEY, str(i + 1), ink=INK, lit_color=LEG, size=42, r=13, tex=tex, tex_amt=0.04,
                           cap_glow=0.0, fnt='chakra-petch-700.ttf', ks=0.45, bevel=4.0)
        ring = lambda X, Y, x=x: np.abs(np.hypot(X - (x - 62), Y - 535) - 11) - 1.6
        rb = (x - 78, 520, x - 46, 550)
        c.fill(ring, rb, (0.04, 0.04, 0.05))
        c.add_lit(ring, rb, (1, 1, 1), gain=0.8, halo=4, halo_gain=0.35)
        add('P%d' % (i + 1), b)

    # ---- function row
    fk = ['RPT', 'RDM', 'BAND', 'LOUD', 'EQ', 'DISP', 'MUTE']
    for i, fn in enumerate(fk):
        x = 915 + (i - 3) * 178
        f, b = backlit_cap(c, x, 616, 160, 48, KEY, fn, ink=INK, lit_color=LEG, size=22, r=11, cap_glow=0.0, ks=0.45,
                           fnt='chakra-petch-700.ttf', bevel=3.4, tracking=2, tex=tex, tex_amt=0.04)
        c.fill(sd_box(x + 54, 598, x + 70, 601.5, 1), (x + 50, 594, x + 74, 606), (0.01, 0.01, 0.012))
        add(fn, b, led=(x + 62, 599.7, 6))

    # ---- right zone: knob, seek keys, ILLUM
    kx, ky, kr = 1862, 244, 112
    ring = lambda X, Y: np.abs(np.hypot(X - kx, Y - ky) - (kr + 18)) - 3.0
    rb = (kx - kr - 30, ky - kr - 30, kx + kr + 30, ky + kr + 30)
    c.fill(ring, rb, (0.04, 0.05, 0.07))
    c.add_lit(ring, rb, (1, 1, 1), gain=0.95, halo=9, halo_gain=0.5)
    knob(c, kx, ky, kr, mark=-62, knurl=84, ring=(0.05, 0.05, 0.06), cap=(0.58, 0.60, 0.66))
    wjol_badge(c, 790, 88, 150, 34, body=(0.04, 0.04, 0.06), edge=(0.40, 0.42, 0.52), c1=(1.0, 0.85, 0.20))
    c.text('SETUP', kx, ky + kr + 46, 'chakra-petch-700.ttf', 20, (0.62, 0.64, 0.72), anchor='cm', tracking=3)
    add('SETUP', (kx - 120, ky - 120, kx + 120, ky + 120), shape='circle')
    f, b = backlit_cap(c, 1758, 482, 150, 82, KEY, None, kind='seek_l', icon_s=21, ink=INK, lit_color=LEG, r=12, cap_glow=0, ks=0.45, bevel=3.8)
    add('SEEK_DN', b)
    f, b = backlit_cap(c, 1966, 482, 150, 82, KEY, None, kind='seek_r', icon_s=21, ink=INK, lit_color=LEG, r=12, cap_glow=0, ks=0.45, bevel=3.8)
    add('SEEK_UP', b)
    c.text('TRACK  (HOLD = SEARCH)', 1862, 540, 'chakra-petch-600.ttf', 14, (0.50, 0.52, 0.60), anchor='cm', tracking=3)
    f, b = backlit_cap(c, 1862, 610, 150, 46, KEY, 'ILLUM', ink=INK, lit_color=LEG, size=21, r=11, cap_glow=0.0, ks=0.45,
                       fnt='chakra-petch-700.ttf', bevel=3.4, tracking=2, tex=tex, tex_amt=0.04)
    c.fill(sd_box(1862 + 54, 598 - 18, 1862 + 70, 601.5 - 18, 1), (1862 + 50, 576, 1862 + 74, 588), (0.01, 0.01, 0.012))
    add('ILLUM', b, led=(1862 + 62, 581.7, 6))

    for sx, sy in ((100, 102), (2072, 102), (100, 622), (2072, 622)):
        screw(c, sx, sy, 7, (0.36, 0.37, 0.40))
    return c, spec

if __name__ == '__main__':
    import time
    t = time.time()
    c, spec = build()
    c.preview('sonara_on.png', lit_gain=1.0, tint=(0.18, 0.85, 0.91))
    c.preview('sonara_off.png', lit_gain=0.0)
    print('built in %.1fs' % (time.time() - t))
