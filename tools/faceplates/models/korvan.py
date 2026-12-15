"""KORVAN KX-7190 - black cassette receiver with an orange-red display, translucent keys,
TREB/BASS levers and a see-through cassette door (the reels animate in the app)."""
import math, sys
import numpy as np
import os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
from fpkit import *

W, H = 2172, 724
EXPORT = dict(thumb_text='93.3', thumb_font='orbitron-700.ttf', tint_index=0)
UNIT = (60, 60, 2112, 664)

def build():
    c = Canvas(W, H, ss=2)
    spec = dict(id='korvan', brand='KORVAN', model='KX-7190', blurb='Cassette receiver - red LED, TREB/BASS levers',
                W=W, H=H, unit=list(UNIT), controls=[], levers=[], display={}, tint='#FF5A1F', tint_name='Ember')
    ctl = spec['controls']
    def add(fn, box, shape='rect', led=None, label=''):
        d = dict(fn=fn, rect=[round(v, 1) for v in box], shape=shape)
        if led: d['led'] = [round(v, 1) for v in led]
        if label: d['label'] = label
        ctl.append(d)

    inner = unit_body(c, UNIT, radius=34, face=(0.050, 0.053, 0.060), face_tex='g', face_tex_amt=0.5,
                      trim=(0.58, 0.60, 0.64), trim_w=10, face_grad=(1.25, 0.80))

    PLASTIC = (0.80, 0.82, 0.80)      # translucent white caps
    INK = (0.14, 0.12, 0.11)
    LEG = (1.0, 1.0, 1.0)             # lit legends (tinted by ILLUM at run time)
    tex = c.grain(0.8)

    # ---- brand (right column, above the knob)
    c.text('KORVAN', 1924, 106, 'audiowide-400.ttf', 40, (0.84, 0.86, 0.90), anchor='cm', tracking=4, skew=0.12)
    c.text('KX-7190', 1924, 150, 'rajdhani-600.ttf', 26, (0.58, 0.60, 0.64), anchor='cm', tracking=3)
    acc = sd_box(1840, 178, 2008, 184, 3)
    c.fill(acc, (1830, 172, 2018, 190), (0.80, 0.18, 0.08))
    c.add_lit(acc, (1830, 172, 2018, 190), (1, 1, 1), gain=0.30, halo=6, halo_gain=0.2)

    for gx in (924, 1578, 1792):
        groove(c, gx, 96, gx, 632)

    # ---- release key (left)
    f, b = backlit_cap(c, 150, 262, 100, 84, (0.16, 0.16, 0.18), None, kind='eject', icon_s=18, ink=(0.34, 0.35, 0.37), lit_color=(1, 1, 1),
                       r=10, cap_glow=0.0, ks=0.5)
    c.text('REL', 150, 322, 'chakra-petch-600.ttf', 19, (0.62, 0.64, 0.68), anchor='cm', tracking=2)
    add('EJECT', (100, 220, 200, 304), label='REL')

    # ---- cassette door
    door = (232, 108, 906, 600)
    df = sd_box(*door, 20)
    c.solid(df, door, (0.10, 0.105, 0.115), bevel=7, height=1.0, ks=0.45, shadow=(0, 4, 8, 0.7), tex=c.brush('h'), tex_amt=0.15, metal=0.35)
    # silver strip along the bottom of the door
    strip = (244, 452, 894, 590)
    sf = sd_box(*strip, 12)
    c.solid(sf, strip, (0.60, 0.62, 0.66), bevel=4, height=0.9, metal=0.9, ks=0.6, tex=c.brush('h'), tex_amt=0.2)
    # window frame + smoked glass
    win = (252, 128, 886, 440)
    wf = sd_box(*win, 14)
    c.solid(wf, win, (0.035, 0.036, 0.04), bevel=8, height=-0.4, ks=0.0, kd=0.9, inner_dark=0.5)
    # cassette inside the window
    cass = (302, 150, 836, 430)
    cf = sd_box(*cass, 14)
    c.solid(cf, cass, (0.17, 0.17, 0.175), bevel=5, height=0.5, ks=0.25, kd=0.5, tex=tex, tex_amt=0.2)
    # label sticker
    lab = (326, 164, 812, 262)
    lf = sd_box(*lab, 5)
    c.solid(lf, lab, (0.86, 0.83, 0.74), bevel=2, height=0.3, ks=0.05, kd=0.3)
    c.fill(sd_box(326, 164, 812, 186, 4), (320, 160, 820, 190), (0.78, 0.16, 0.08))
    c.fill(sd_box(326, 186, 812, 194, 0), (320, 180, 820, 200), (0.95, 0.62, 0.12))
    c.text('KORVAN  CHROME-90', 344, 224, 'rajdhani-700.ttf', 27, (0.18, 0.14, 0.12), anchor='lm', tracking=2)
    c.text('SIDE A', 790, 224, 'rajdhani-700.ttf', 24, (0.55, 0.12, 0.08), anchor='rm', tracking=2)
    for yy in (240, 252):
        c.fill(sd_box(344, yy, 790, yy + 1.4, 0), (330, yy - 3, 800, yy + 4), (0.55, 0.50, 0.44), alpha=0.55)
    # tape window
    tw = (396, 282, 742, 396)
    tf = sd_box(*tw, 30)
    c.solid(tf, tw, (0.02, 0.02, 0.022), bevel=6, height=-0.5, ks=0.0, kd=0.8, inner_dark=0.6)
    reel_y = 339
    reels = [(484, reel_y, 44), (654, reel_y, 44)]
    for rx, ry, rr in reels:
        rf = sd_circle(rx, ry, rr)
        c.solid(rf, (rx - rr, ry - rr, rx + rr, ry + rr), (0.045, 0.045, 0.05), bevel=5, height=-0.4, ks=0.0, kd=0.8)
        # static hub (the app draws the spinning one over it)
        hub = sd_circle(rx, ry, 24)
        c.solid(hub, (rx - 24, ry - 24, rx + 24, ry + 24), (0.88, 0.88, 0.86), bevel=3, height=0.8, ks=0.4)
        hole = sd_circle(rx, ry, 12)
        c.fill(hole, (rx - 12, ry - 12, rx + 12, ry + 12), (0.03, 0.03, 0.035))
        for k in range(6):
            a = math.radians(60 * k + 30)
            tooth = sd_box(rx + math.cos(a) * 11 - 3.2, ry + math.sin(a) * 11 - 3.2, rx + math.cos(a) * 11 + 3.2, ry + math.sin(a) * 11 + 3.2, 1)
            c.fill(tooth, (rx - 20, ry - 20, rx + 20, ry + 20), (0.88, 0.88, 0.86))
    # head slot + trapezoid at the bottom of the cassette
    trap = [(430, 430), (710, 430), (690, 400), (450, 400)]
    c.fill(sd_poly(trap), (420, 395, 720, 435), (0.07, 0.07, 0.08))
    for hx in (470, 570, 670):
        c.fill(sd_circle(hx, 417, 7), (hx - 8, 409, hx + 8, 425), (0.02, 0.02, 0.025))
    for sx, sy in ((322, 184), (816, 184), (322, 410), (816, 410)):
        screw(c, sx, sy, 6, (0.30, 0.31, 0.33))
    spec['cassette'] = dict(window=list(win), reels=[list(r) for r in reels], tape=list(tw), hub=24, pack_min=26, pack_max=56)
    # smoked glass over the window (RGBA glare + tint)
    c.glass[:] = c.glass
    gl = sd_box(*win, 14)
    sl, X, Y = c.roi(*win)
    m = c.aa(gl(X, Y))
    c.glass[sl][..., :3] = 0.0
    c.glass[sl][..., 3] = np.maximum(c.glass[sl][..., 3], 0.20 * m)
    c.glare(gl, win, strength=0.20, angle=-22, width=0.22, offset=0.28)
    c.glare(gl, win, strength=0.08, angle=-22, width=0.10, offset=0.62)

    # ---- strip keys (under the window)
    kx = [310, 424, 538, 652, 766]
    c.text('', 0, 0, 'rajdhani-600.ttf', 10, (0, 0, 0))
    strip_keys = [('PWR', 'power', None), ('PSCAN', None, 'P.SC'), ('NR', None, 'NR'), ('MONO', None, 'MONO'), ('REV', 'arrows_lr', None)]
    for x, (fn, kind, lg) in zip(kx, strip_keys):
        f, b = backlit_cap(c, x, 524, 106, 76, (0.17, 0.175, 0.19), lg, kind=kind, icon_s=22, ink=(0.80, 0.82, 0.86),
                           lit_color=(1, 1, 1), size=27 if lg else 26, r=9, cap_glow=0.0, ks=0.5, fnt='chakra-petch-700.ttf', bevel=3.5)
        c.fill(sd_box(x + 24, 489, x + 42, 493, 1), (x + 20, 486, x + 46, 496), (0.02, 0.02, 0.02))
        add(fn, b, led=(x + 33, 491, 6.5))

    # ---- display bezel
    disp = (952, 118, 1536, 352)
    bez = (disp[0] - 14, disp[1] - 14, disp[2] + 14, disp[3] + 14)
    c.solid(sd_box(*bez, 16), bez, (0.11, 0.115, 0.125), bevel=5, height=0.9, ks=0.5, shadow=(0, 3, 6, 0.7), metal=0.35,
            tex=c.brush('h'), tex_amt=0.12)
    g = (disp[0] - 3, disp[1] - 3, disp[2] + 3, disp[3] + 3)
    c.solid(sd_box(*g, 10), g, (0.030, 0.012, 0.012), bevel=6, height=-0.5, ks=0.0, kd=0.8, inner_dark=0.5)
    # red filter glass
    c.fill(sd_box(*disp, 8), disp, (0.10, 0.012, 0.010), alpha=0.55)
    c.glare(sd_box(*disp, 8), disp, strength=0.10, angle=-20, width=0.25, offset=0.4)
    # faint backlight haze when on (tinted at run time)
    c.add_lit(sd_box(*disp, 8), disp, (1, 1, 1), gain=0.06, halo=0, halo_gain=0)
    spec['display'] = dict(kind='SEG7', rect=list(disp))

    # ---- preset keys
    for i in range(6):
        x = 1002 + i * 100
        f, b = backlit_cap(c, x, 478, 90, 88, PLASTIC, str(i + 1), ink=INK, size=44, r=11, tex=tex, tex_amt=0.03,
                           cap_glow=0.28, fnt='chakra-petch-700.ttf', ks=0.45)
        add(f'P{i + 1}', b)
    # ---- function keys
    fkeys = [('BAND', 'BAND'), ('LOUD', 'LOUD'), ('EQ', 'EQ'), ('DISP', 'DISP'), ('MUTE', 'MUTE'), ('ILLUM', 'ILL')]
    for i, (fn, lg) in enumerate(fkeys):
        x = 1002 + i * 100
        f, b = backlit_cap(c, x, 604, 94, 64, (0.17, 0.175, 0.19), lg, ink=(0.80, 0.82, 0.86), size=26, r=9, cap_glow=0.0,
                           ks=0.5, fnt='chakra-petch-700.ttf', bevel=3.5, tracking=1)
        c.fill(sd_box(x + 24, 566, x + 40, 570, 1), (x + 20, 562, x + 44, 574), (0.02, 0.02, 0.02))
        add(fn, b, led=(x + 32, 568, 6))

    # ---- TREB / BASS levers
    c.text('TREB', 1652, 120, 'chakra-petch-600.ttf', 19, (0.68, 0.70, 0.74), anchor='cm', tracking=2)
    c.text('BASS', 1742, 120, 'chakra-petch-600.ttf', 19, (0.68, 0.70, 0.74), anchor='cm', tracking=2)
    for name, x in (('TREBLE', 1652), ('BASS', 1742)):
        slot = (x - 9, 148, x + 9, 352)
        c.solid(sd_box(*slot, 9), slot, (0.015, 0.015, 0.018), bevel=5, height=-0.4, ks=0.0, kd=0.9, inner_dark=0.4)
        for k in range(9):
            yy = 148 + 12 + k * 22.5
            c.fill(sd_box(x - 28, yy - 1, x - 16, yy + 1, 0.5), (x - 30, yy - 3, x - 14, yy + 3), (0.55, 0.57, 0.6) if k != 4 else (0.9, 0.9, 0.92))
            c.fill(sd_box(x + 16, yy - 1, x + 28, yy + 1, 0.5), (x + 14, yy - 3, x + 30, yy + 3), (0.55, 0.57, 0.6) if k != 4 else (0.9, 0.9, 0.92))
        # lever cap (drawn at the neutral position; the app draws a moving one)
        spec['levers'].append(dict(name=name, rect=[x - 32, 140, x + 32, 360], slot=list(slot), cap=[48, 30]))
    c.text('TREB', 1652, 120, 'chakra-petch-600.ttf', 19, (1, 1, 1), anchor='cm', tracking=2, layer='lit', gain=0.5, halo=4)
    c.text('BASS', 1742, 120, 'chakra-petch-600.ttf', 19, (1, 1, 1), anchor='cm', tracking=2, layer='lit', gain=0.5, halo=4)

    # ---- seek keys + knob
    f, b = backlit_cap(c, 1868, 596, 116, 76, (0.17, 0.175, 0.19), None, kind='seek_l', icon_s=22, ink=(0.80, 0.82, 0.86), r=10, cap_glow=0, ks=0.5, bevel=3.5)
    add('SEEK_DN', b)
    f, b = backlit_cap(c, 1996, 596, 116, 76, (0.17, 0.175, 0.19), None, kind='seek_r', icon_s=22, ink=(0.80, 0.82, 0.86), r=10, cap_glow=0, ks=0.5, bevel=3.5)
    add('SEEK_UP', b)
    kb = knob(c, 1934, 362, 136, mark=-62, knurl=72)
    c.text('SETUP', 1934, 520, 'chakra-petch-600.ttf', 18, (0.62, 0.64, 0.68), anchor='cm', tracking=2)
    add('SETUP', (1934 - 130, 362 - 130, 1934 + 130, 362 + 130), shape='circle')

    wjol_badge(c, 1244, 400, 156, 36, body=(0.10, 0.045, 0.03), edge=(0.80, 0.30, 0.12), c1=(1.0, 0.62, 0.15))

    # eyelet screws on the face
    for sx, sy in ((100, 102), (2072, 102), (100, 622), (2072, 622)):
        screw(c, sx, sy, 7)
    return c, spec

if __name__ == '__main__':
    import time, json
    t = time.time()
    c, spec = build()
    c.preview('korvan_on.png', lit_gain=1.0, tint=(1.0, 0.36, 0.12))
    c.preview('korvan_off.png', lit_gain=0.0)
    print('built in %.1fs' % (time.time() - t))
