"""Python port of FpDisplay.kt / drawSeg7Display, to eyeball the runtime layout before it ships."""
import json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import dotfont

SEG = [0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F]
OUT = os.environ.get('FP_OUT', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'out'))
COLS = dotfont.columns()
def cols_of(text):
    out = []
    for ch in text.upper():
        out += COLS.get(ch, COLS['?']) + [0]
    return out

def seg_poly(i, x0, y0, w, h, t, lean):
    ht = t / 2; e = t * 0.14
    if i in (0, 3, 6):
        yc = {0: ht, 6: h / 2, 3: h - ht}[i]
        xa = ht + e; xb = w - ht - e
        p = [(xa, yc), (xa + ht, yc - ht), (xb - ht, yc - ht), (xb, yc), (xb - ht, yc + ht), (xa + ht, yc + ht)]
    else:
        xc = w - ht if i in (1, 2) else ht
        upper = i in (1, 5)
        ya = ht + e if upper else h / 2 + e
        yb = h / 2 - e if upper else h - ht - e
        p = [(xc, ya), (xc + ht, ya + ht), (xc + ht, yb - ht), (xc, yb), (xc - ht, yb - ht), (xc - ht, ya + ht)]
    return [(x0 + px + lean * (h - py), y0 + py) for px, py in p]

class D:
    def __init__(self, img, S=2):
        self.S = S
        self.im = img.resize((img.width * S, img.height * S), Image.LANCZOS).convert('RGBA')
        self.layer = Image.new('RGBA', self.im.size, (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.layer)
    def poly(self, pts, col, a=1.0):
        self.d.polygon([(x * self.S, y * self.S) for x, y in pts], fill=col + (int(255 * a),))
    def circle(self, cx, cy, r, col, a=1.0):
        S = self.S
        self.d.ellipse([(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S], fill=col + (int(255 * a),))
    def rrect(self, x0, y0, x1, y1, rad, col, a=1.0):
        S = self.S
        self.d.rounded_rectangle([x0 * S, y0 * S, x1 * S, y1 * S], radius=rad * S, fill=col + (int(255 * a),))
    def rect(self, x0, y0, x1, y1, col, a=1.0):
        S = self.S
        self.d.rectangle([x0 * S, y0 * S, x1 * S, y1 * S], fill=col + (int(255 * a),))
    def line(self, x0, y0, x1, y1, col, a=1.0, w=1.0):
        S = self.S
        self.d.line([x0 * S, y0 * S, x1 * S, y1 * S], fill=col + (int(255 * a),), width=max(1, int(round(w * S))))
    def finish(self):
        out = Image.alpha_composite(self.im, self.layer).convert('RGB')
        return out.resize((self.im.width // self.S, self.im.height // self.S), Image.LANCZOS)

def seg_digit(D_, x, y, w, h, t, lean, mask, on, off, halo=True):
    for i in range(7):
        lit = (mask >> i) & 1
        if not lit and off is None: continue
        pts = seg_poly(i, x, y, w, h, t, lean)
        if lit:
            if halo:
                D_.poly(pts, on, 0.0)
            D_.poly(pts, on, 1.0)
        else:
            D_.poly(pts, off[0], off[1])

def mask_for(ch):
    if ch.isdigit(): return SEG[int(ch)]
    if ch == '-': return 0x40
    return 0

def seg_text(D_, text, cells, x, y, w, h, t, gap, lean, on, off):
    masks = []; dps = []
    for ch in text:
        if ch == '.':
            if dps: dps[-1] = True
        else:
            masks.append(mask_for(ch)); dps.append(False)
    start = cells - len(masks)
    for c in range(cells):
        idx = c - start
        m = masks[idx] if 0 <= idx < len(masks) else 0
        dp = idx >= 0 and idx < len(dps) and dps[idx]
        cx = x + c * (w + gap)
        seg_digit(D_, cx, y, w, h, t, lean, m, on, off)
        dpx = cx + w + gap * 0.45 + lean * t * 0.3; dpy = y + h - t * 0.5
        if dp: D_.circle(dpx, dpy, t * 0.55, on)
        elif off: D_.circle(dpx, dpy, t * 0.55, off[0], off[1])

def dot_row(D_, cols, first, vis, wrap, x, y, pitch, on, ghost, flat=False):
    for c in range(vis):
        idx = first + c
        if not cols: v = 0
        elif wrap: v = cols[idx % len(cols)]
        else: v = cols[idx] if 0 <= idx < len(cols) else 0
        px = x + c * pitch + pitch / 2
        for r in range(7):
            py = y + r * pitch + pitch / 2
            if (v >> r) & 1:
                if flat:
                    D_.rect(px - pitch * 0.42, py - pitch * 0.42, px + pitch * 0.42, py + pitch * 0.42, on[0], on[1])
                else:
                    D_.circle(px, py, pitch * 0.5 * 1.35, on[0], 0.22 * on[1])
                    D_.circle(px, py, pitch * 0.40, on[0], on[1])
            elif ghost:
                if flat:
                    D_.rect(px - pitch * 0.42, py - pitch * 0.42, px + pitch * 0.42, py + pitch * 0.42, ghost[0], ghost[1])
                else:
                    D_.circle(px, py, pitch * 0.40, ghost[0], ghost[1])

def dot_label(D_, text, x, y, pitch, col, a=1.0):
    c = cols_of(text)
    dot_row(D_, c, 0, len(c), False, x, y, pitch, (col, a), None)

def display(D_, rect, tint, freq, call, genre, year, mode, clock, row_text, marquee, mono, loud, nr, eq):
    l, t_, r_, b_ = rect
    dh = b_ - t_; dw = r_ - l
    pad = dh * 0.075
    ghost = (tint, 0.07); dim = tint
    tagp = dh * 0.0150; tagy = t_ + dh * 0.070
    tx = l + pad
    tags = [('FM', True), ('MONO' if mono else 'ST', True), ('LOUD', loud), ('NR', nr), ('EQ', eq != 0)]
    for label, lit in tags:
        dot_label(D_, label, tx, tagy, tagp, tint, 1.0 if lit else 0.14)
        tx += (len(label) * 6 + 3) * tagp
    yw = len(year) * 6 * tagp
    dot_label(D_, year, r_ - pad - yw, tagy, tagp, tint, 0.75)
    ch = dh * 0.43; cw = ch * 0.52; th = ch * 0.125; gap = th * 1.45; lean = 0.14
    dx = l + pad + dh * 0.02; dy = t_ + dh * 0.215
    if mode == 3:
        seg_text(D_, clock.replace(':', ''), 4, dx, dy, cw, ch, th, gap, lean, tint, ghost)
        for f in (0.30, 0.70):
            cxx = dx + 2 * (cw + gap) - gap * 0.5 + lean * ch * (1 - f); D_.circle(cxx, dy + ch * f, th * 0.55, tint)
    else:
        seg_text(D_, freq, 4, dx, dy, cw, ch, th, gap, lean, tint, ghost)
        dot_label(D_, 'MHZ', dx + 4 * (cw + gap) + gap * 0.2, dy + ch - 7 * tagp, tagp, tint, 0.75)
    side = 'TIME' if mode == 3 else (genre if mode == 1 else call)
    sx0 = l + dw * 0.695; sw = r_ - pad - sx0
    sc_ = cols_of(side)
    sp = min(dh * 0.027, sw / (max(len(side), 1) * 6))
    sy = dy + (ch - 7 * sp) / 2
    sxx = r_ - pad - len(sc_) * sp + sp
    dot_row(D_, sc_, 0, len(sc_), False, sxx, sy, sp, (tint, 1.0), ghost)
    rp = dh * 0.028; ry = t_ + dh * 0.725; rx = l + pad
    vis = int((dw - 2 * pad) / rp)
    cc = cols_of(row_text or '')
    if len(cc) <= vis:
        dot_row(D_, cc, 0, vis, False, rx, ry, rp, (tint, 1.0), ghost)
    else:
        tape = cc + [0] * 12
        dot_row(D_, tape, int(marquee) % len(tape), vis, True, rx, ry, rp, (tint, 1.0), ghost)


def big_columns(text):
    out = []
    for ch in text.upper():
        g = COLS.get(ch, COLS['?'])
        if ch in '.:':
            out += [g[1], g[2], 0]
        else:
            out += list(g) + [0]
    return out

def gfx_display(D_, rect, tint, freq, call, genre, year, mode, clock, row_text, marquee, mono, loud, nr, eq, bars, peaks):
    l, t_, r_, b_ = rect
    u = (r_ - l) / 1100.0
    X = lambda v: l + v * u
    Y = lambda v: t_ + v * u
    ghost = (tint, 0.06)
    tagp = 6.0
    tx = 20.0
    for label, lit in [('FM1', True), ('MONO' if mono else 'ST', True), ('LOUD', loud), ('NR', nr), ('EQ', eq != 0)]:
        c = cols_of(label)
        dot_row(D_, c, 0, len(c), False, X(tx), Y(14), tagp * u, (tint, 1.0 if lit else 0.14), None)
        tx += (len(label) * 6 + 3) * tagp
    yc = cols_of(year); yw = len(year) * 6 * tagp
    dot_row(D_, yc, 0, len(yc), False, X(785 - yw), Y(14), tagp * u, (tint, 0.75), None)
    big = big_columns(clock if mode == 3 else freq)
    bigp = 19.5
    bigx = 20 + max(27 - len(big), 0) * bigp
    dot_row(D_, big, 0, len(big), False, X(bigx), Y(76), bigp * u, (tint, 1.0), None)
    if mode != 3:
        c = cols_of('MHZ'); dot_row(D_, c, 0, len(c), False, X(24 + 27 * bigp), Y(76 + 7 * bigp - 35), 5 * u, (tint, 0.75), None)
    side = 'TIME' if mode == 3 else ((genre if len(genre) <= 10 else call) if mode == 1 else call)
    sc_ = cols_of(side)
    sp = min(7.5, 175.0 / (max(len(side), 1) * 6))
    sy_ = 76 + (7 * bigp - 7 * sp) / 2 - 14
    dot_row(D_, sc_, 0, len(sc_), False, X(785 - len(sc_) * sp + sp), Y(sy_), sp * u, (tint, 1.0), ghost)
    cc = cols_of(row_text or ''); vis = 90
    if len(cc) <= vis:
        dot_row(D_, cc, 0, vis, False, X(20), Y(236), 8 * u, (tint, 1.0), ghost)
    else:
        tape = cc + [0] * 12
        dot_row(D_, tape, int(marquee) % len(tape), vis, True, X(20), Y(236), 8 * u, (tint, 1.0), ghost)
    gfx_scene(D_, X, Y, u, 800, 12, 280, 284, tint, bars, peaks)

def gfx_scene(D_, X, Y, u, x, y, w, h, tint, bars, peaks):
    horizon = y + h * 0.56
    bandh = (horizon - y) / 4
    for i, a in enumerate([0.07, 0.13, 0.21, 0.30]):
        D_.rect(X(x), Y(y + i * bandh), X(x + w), Y(y + (i + 1) * bandh + 0.5), tint, a)
    sunr = h * 0.21; sunx = x + w * 0.70; suny = horizon - sunr * 0.95
    strips = 14; dd = 2 * sunr / strips
    for k in range(strips):
        top = suny - sunr + k * dd
        cut = 0 if k < 6 else dd * (k - 5) / 9
        bottom = top + dd - cut
        if bottom <= top or top >= horizon: continue
        mid = (top + bottom) / 2 - suny
        half = math.sqrt(max(sunr * sunr - mid * mid, 0))
        if half > 0:
            D_.rect(X(sunx - half), Y(top), X(sunx + half), Y(min(bottom, horizon)), tint, 0.70)
    pts = [(x, horizon), (x, horizon - h * .12), (x + w * .14, horizon - h * .21), (x + w * .26, horizon - h * .10),
           (x + w * .40, horizon - h * .27), (x + w * .52, horizon - h * .12), (x + w * .70, horizon - h * .07),
           (x + w * .86, horizon - h * .19), (x + w, horizon - h * .11), (x + w, horizon)]
    D_.poly([(X(a), Y(b)) for a, b in pts], (2, 4, 10), 1.0)
    D_.poly([(X(a), Y(b)) for a, b in pts], tint, 0.10)
    D_.rect(X(x), Y(horizon), X(x + w), Y(y + h), (2, 4, 10), 1.0)
    gy = horizon + 7; step = 5
    while gy < y + h:
        D_.line(X(x), Y(gy), X(x + w), Y(gy), tint, 0.22, 1.2 * u)
        gy += step; step *= 1.35
    for k in range(-6, 7):
        D_.line(X(x + w / 2 + k * 14), Y(horizon), X(x + w / 2 + k * 62), Y(y + h), tint, 0.22, 1.2 * u)
    barw = 18; gapx = (w - 12 * barw) / 11; segh = 8; seggap = 3.5; maxseg = 13
    for i in range(12):
        bx = x + i * (barw + gapx)
        lit = int(max(0, min(maxseg, bars[i] * maxseg)))
        for sg in range(lit):
            top = y + h - (sg + 1) * (segh + seggap)
            D_.rect(X(bx), Y(top), X(bx + barw), Y(top + segh), tint, 0.55 + 0.45 * sg / maxseg)
        pk = int(max(0, min(maxseg - 1, peaks[i] * maxseg)))
        if pk >= lit and pk > 0:
            top = y + h - (pk + 1) * (segh + seggap)
            D_.rect(X(bx), Y(top), X(bx + barw), Y(top + segh * 0.6), (255, 255, 255), 0.9)
    gx = x
    while gx <= x + w:
        D_.line(X(gx), Y(y), X(gx), Y(y + h), (0, 0, 0), 0.30, 1.1 * u); gx += 5
    gyy = y
    while gyy <= y + h:
        D_.line(X(x), Y(gyy), X(x + w), Y(gyy), (0, 0, 0), 0.30, 1.1 * u); gyy += 5
    D_.d.rounded_rectangle([X(x) * D_.S, Y(y) * D_.S, X(x + w) * D_.S, Y(y + h) * D_.S], radius=3 * u * D_.S,
                           outline=tint + (int(255 * 0.35),), width=max(1, int(1.5 * u * D_.S)))

def lcd_display(D_, rect, tint, freq, call, genre, year, mode, clock, row_text, marquee, mono, loud, nr, eq, bars, peaks):
    l, t_, r_, b_ = rect
    u = (r_ - l) / 910.0
    X = lambda v: l + v * u
    Y = lambda v: t_ + v * u
    ink = (10, 24, 34)
    ghost = (ink, 0.07)
    tagp = 4.6; tx = 26.0
    for label, lit in [('FM', True), ('MONO' if mono else 'ST', True), ('LOUD', loud), ('NR', nr), ('EQ', eq != 0)]:
        cc = cols_of(label)
        dot_row(D_, cc, 0, len(cc), False, X(tx), Y(18), tagp * u, (ink, 0.9 if lit else 0.11), None, flat=True)
        tx += (len(label) * 6 + 3) * tagp
    yc = cols_of(year); yw = len(year) * 6 * tagp
    dot_row(D_, yc, 0, len(yc), False, X(884 - yw), Y(18), tagp * u, (ink, 0.75), None, flat=True)
    cellh = 116.0; cellw = cellh * 0.52; th = cellh * 0.112; gap = th * 1.5; lean = 0.12
    dx = 30.0; dy = 62.0
    if mode == 3:
        seg_text(D_, clock.replace(':', ''), 4, X(dx), Y(dy), cellw * u, cellh * u, th * u, gap * u, lean, ink, ghost)
        for f in (0.30, 0.70):
            cxx = X(dx + 2 * (cellw + gap) - gap * 0.5) + lean * cellh * u * (1 - f)
            D_.circle(cxx, Y(dy) + cellh * u * f, th * u * 0.55, ink)
    else:
        seg_text(D_, freq, 4, X(dx), Y(dy), cellw * u, cellh * u, th * u, gap * u, lean, ink, ghost)
        cc = cols_of('MHZ')
        dot_row(D_, cc, 0, len(cc), False, X(dx + 4 * (cellw + gap) + 2), Y(dy + cellh - 7 * 4.4), 4.4 * u, (ink, 0.75), None, flat=True)
    side = 'TIME' if mode == 3 else ((genre if len(genre) <= 10 else call) if mode == 1 else call)
    sc_ = cols_of(side)
    sp = min(8.0, 230.0 / (max(len(side), 1) * 6))
    sy_ = dy + (cellh - 7 * sp) / 2
    dot_row(D_, sc_, 0, len(sc_), False, X(640 - len(sc_) * sp + sp), Y(sy_), sp * u, (ink, 0.9), ghost, flat=True)
    barw = 13.0; gapx = (226 - 12 * barw) / 11; segh = 10.5; pitchy = 14.1; bottom = 198
    for i in range(12):
        bx = 658 + i * (barw + gapx)
        lit = int(max(0, min(10, bars[i] * 10)))
        pk = int(max(0, min(9, peaks[i] * 10)))
        for sg in range(10):
            on = sg < lit or (sg == pk and pk >= lit and pk > 0)
            top = bottom - (sg + 1) * pitchy + 3.6
            D_.rect(X(bx), Y(top), X(bx + barw), Y(top + segh), ink, 0.88 if on else 0.07)
    D_.rect(X(26), Y(208), X(884), Y(209.6), ink, 0.40)
    cc = cols_of(row_text or ''); vis = 152
    if len(cc) <= vis:
        dot_row(D_, cc, 0, vis, False, X(26), Y(214), 5.6 * u, (ink, 0.9), ghost, flat=True)
    else:
        tape = cc + [0] * 12
        dot_row(D_, tape, int(marquee) % len(tape), vis, True, X(26), Y(214), 5.6 * u, (ink, 0.9), ghost, flat=True)

def dot_display(D_, rect, tint, freq, call, genre, year, mode, clock, row_text, marquee, mono, loud, nr, eq, bars, peaks):
    l, t_, r_, b_ = rect
    u = (r_ - l) / 1170.0
    X = lambda v: l + v * u
    Y = lambda v: t_ + v * u
    ghost = (tint, 0.06)
    bigp = 12.0
    big = big_columns(clock if mode == 3 else freq)
    dot_row(D_, big, 0, len(big), False, X(30 + max(27 - len(big), 0) * bigp), Y(14), bigp * u, (tint, 1.0), None)
    if mode != 3:
        cc = cols_of('MHZ'); dot_row(D_, cc, 0, len(cc), False, X(34 + 27 * bigp), Y(14 + 7 * bigp - 35), 5 * u, (tint, 0.75), None)
    side = 'TIME' if mode == 3 else ((genre if len(genre) <= 10 else call) if mode == 1 else call)
    sc_ = cols_of(side)
    sp = min(bigp, 380.0 / (max(len(side), 1) * 6))
    dot_row(D_, sc_, 0, len(sc_), False, X(480), Y(14 + (7 * bigp - 7 * sp) / 2), sp * u, (tint, 1.0), ghost)
    tp = 4.6; x0 = 890.0
    def tag(txt, x, y, a):
        cc = cols_of(txt); dot_row(D_, cc, 0, len(cc), False, X(x), Y(y), tp * u, (tint, a), None)
    tag('FM1', x0, 14, 1.0)
    yw = len(year) * 6 * tp
    tag(year, 1146 - yw, 14, 0.75)
    tag('MONO' if mono else 'ST', x0, 52, 1.0)
    tag('LOUD', x0 + 30 * tp, 52, 1.0 if loud else 0.14)
    tag('NR', x0, 90, 1.0 if nr else 0.14)
    tag('EQ', x0 + 30 * tp, 90, 1.0 if eq != 0 else 0.14)
    cc = cols_of(row_text or ''); vis = 131
    if len(cc) <= vis:
        dot_row(D_, cc, 0, vis, False, X(30), Y(130), 8.4 * u, (tint, 1.0), ghost)
    else:
        tape = cc + [0] * 12
        dot_row(D_, tape, int(marquee) % len(tape), vis, True, X(30), Y(130), 8.4 * u, (tint, 1.0), ghost)

def spec_display(D_, rect, tint, freq, call, genre, year, mode, clock, row_text, marquee, mono, loud, nr, eq, bars, peaks):
    l, t_, r_, b_ = rect
    u = (r_ - l) / 1290.0
    X = lambda v: l + v * u
    Y = lambda v: t_ + v * u
    ghost = (tint, 0.06)
    hot = tuple(int(v + (255 - v) * 0.55) for v in tint)
    tagp = 6.0; tx = 30.0
    for label, lit in [('FM1', True), ('MONO' if mono else 'ST', True), ('LOUD', loud), ('NR', nr), ('EQ', eq != 0)]:
        cc = cols_of(label)
        dot_row(D_, cc, 0, len(cc), False, X(tx), Y(16), tagp * u, (tint, 1.0 if lit else 0.14), None)
        tx += (len(label) * 6 + 3) * tagp
    yc = cols_of(year); yw = len(year) * 6 * tagp
    dot_row(D_, yc, 0, len(yc), False, X(1262 - yw), Y(16), tagp * u, (tint, 0.75), None)
    bigp = 14.0
    big = big_columns(clock if mode == 3 else freq)
    dot_row(D_, big, 0, len(big), False, X(30 + max(27 - len(big), 0) * bigp), Y(66), bigp * u, (tint, 1.0), None)
    if mode != 3:
        cc = cols_of('MHZ'); dot_row(D_, cc, 0, len(cc), False, X(36 + 27 * bigp), Y(66 + 7 * bigp - 7 * 5.5), 5.5 * u, (tint, 0.75), None)
    side = 'TIME' if mode == 3 else ((genre if len(genre) <= 10 else call) if mode == 1 else call)
    sc_ = cols_of(side)
    sp = min(10.0, 480.0 / (max(len(side), 1) * 6))
    dot_row(D_, sc_, 0, len(sc_), False, X(30), Y(190), sp * u, (tint, 1.0), ghost)
    bw = 44.0; gx = (700 - 12 * bw) / 11; segs = 16; segh = 11.5; pitchy = 15.25; bottom = 66 + 244
    for i in range(12):
        bx = 560 + i * (bw + gx)
        lit = int(max(0, min(segs, bars[i] * segs)))
        pk = int(max(0, min(segs - 1, peaks[i] * segs)))
        for sg in range(segs):
            on = sg < lit
            peak = (not on) and sg == pk and pk > 0
            if peak: col, a = hot, 1.0
            elif not on: col, a = tint, 0.06
            elif sg >= 13: col, a = hot, 1.0
            else: col, a = tint, 0.50 + 0.50 * sg / 12
            top = bottom - (sg + 1) * pitchy + 3.75
            D_.rect(X(bx), Y(top), X(bx + bw), Y(top + segh), col, a)
    D_.rect(X(30), Y(314), X(1262), Y(315.6), tint, 0.30)
    cc = cols_of(row_text or ''); vis = 153
    if len(cc) <= vis:
        dot_row(D_, cc, 0, vis, False, X(30), Y(326), 8.0 * u, (tint, 1.0), ghost)
    else:
        tape = cc + [0] * 12
        dot_row(D_, tape, int(marquee) % len(tape), vis, True, X(30), Y(326), 8.0 * u, (tint, 1.0), ghost)

def reel(D_, rx, ry, pack, hub, ang):
    D_.circle(rx, ry, pack, (0x1C, 0x13, 0x0D)); 
    D_.circle(rx, ry, hub, (0xE0, 0xE0, 0xDB)); D_.circle(rx, ry, hub * 0.5, (8, 8, 10))
    for k in range(6):
        a = math.radians(60 * k + 30 + ang)
        tx = rx + math.cos(a) * hub * 0.46; ty = ry + math.sin(a) * hub * 0.46
        D_.poly([(tx - 3.2, ty - 3.2), (tx + 3.2, ty - 3.2), (tx + 3.2, ty + 3.2), (tx - 3.2, ty + 3.2)], (0xE0, 0xE0, 0xDB))

def lever_cap(D_, lv, db):
    sl = lv['slot']; cw, chh = lv['cap']
    f = min(max((db + 6) / 12, 0), 1)
    cy = sl[3] - chh / 2 - f * ((sl[3] - sl[1]) - chh); cx = (sl[0] + sl[2]) / 2
    D_.rrect(cx - cw / 2 + 2, cy - chh / 2 + 4, cx + cw / 2 + 2, cy + chh / 2 + 4, 7, (0, 0, 0), 0.5)
    D_.rrect(cx - cw / 2, cy - chh / 2, cx + cw / 2, cy + chh / 2, 7, (0xA3, 0xA8, 0xB0))
    for k in (-1, 0, 1):
        D_.rrect(cx - cw / 2 + 7, cy + k * 6 - 0.9, cx + cw / 2 - 7, cy + k * 6 + 0.9, 0.9, (0x3A, 0x3E, 0x44))

def led(D_, l, tint):
    x, y, r = l
    D_.circle(x, y, r * 2.8, tint, 0.14); D_.circle(x, y, r * 1.6, tint, 0.22)
    hw = r + 2.5
    D_.rrect(x - hw, y - 2, x + hw, y + 2, 2, tint)

def render(spec_path, out, tint=(255, 90, 31), **kw):
    spec = json.load(open(spec_path))
    mid = spec['id']
    base = Image.open(os.path.join(OUT, 'fpm_%s_base.webp' % mid)).convert('RGB')
    lit = Image.open(os.path.join(OUT, 'fpm_%s_lit.webp' % mid)).convert('RGB')
    glass = Image.open(os.path.join(OUT, 'fpm_%s_glass.webp' % mid)).convert('RGBA')
    b = np.asarray(base, np.float32) / 255; l = np.asarray(lit, np.float32) / 255
    t = np.array(tint, np.float32) / 255
    comp = np.clip(b + l * t * kw.get('lit_alpha', 1.0), 0, 1)
    im = Image.fromarray((comp * 255 + .5).astype(np.uint8))
    D_ = D(im, 2)
    c = spec.get('cassette')
    if c:
        total = c['pack_min'] ** 2 + c['pack_max'] ** 2
        p = kw.get('p', 0.35)
        rr = c['pack_min'] + (c['pack_max'] - c['pack_min']) * p
        rl = math.sqrt(max(total - rr * rr, c['pack_min'] ** 2))
        (lx, ly, _), (rx, ry, _) = c['reels']
        reel(D_, lx, ly, rl, c['hub'], kw.get('ang', 0)); reel(D_, rx, ry, rr, c['hub'], kw.get('ang', 0) * 0.7)
    if kw.get('on', True):
        args = (spec['display']['rect'], tint, kw.get('freq', '93.3'), kw.get('call', 'WJAM'), kw.get('genre', 'R&B'),
                kw.get('year', '1995'), kw.get('mode', 0), kw.get('clock', '9:05'), kw.get('row', None), kw.get('marquee', 0),
                kw.get('mono', False), kw.get('loud', True), kw.get('nr', False), kw.get('eq', 1))
        kind = spec['display']['kind']
        if kind in ('GFX', 'LCD7', 'DOT', 'SPEC'):
            bars = kw.get('bars', [0.1, 0.35, 0.55, 0.7, 0.8, 0.62, 0.5, 0.66, 0.4, 0.3, 0.2, 0.12])
            fn_ = dict(GFX=gfx_display, LCD7=lcd_display, DOT=dot_display, SPEC=spec_display)[kind]
            fn_(D_, *args, bars, kw.get('peaks', [min(1, b + 0.12) for b in bars]))
        else:
            display(D_, *args)
        for ctl in spec['controls']:
            if ctl.get('led') and ctl['fn'] in kw.get('leds', ['PWR', 'LOUD', 'EQ']):
                led(D_, ctl['led'], tint)
        sel = kw.get('sel', 1)
        ctl = [c_ for c_ in spec['controls'] if c_['fn'] == 'P%d' % (sel + 1)][0]
        x0, y0, x1, y1 = ctl['rect']
        D_.rrect(x0, y0, x1, y1, 11, tint, 0.55)
        for lv in spec['levers']:
            lever_cap(D_, lv, kw.get('bass', 0) if lv['name'] == 'BASS' else kw.get('treble', 0))
    res = D_.finish().convert('RGBA')
    res = Image.alpha_composite(res, glass)
    u = spec['unit']
    res.crop((u[0] - 20, u[1] - 20, u[2] + 20, u[3] + 20)).convert('RGB').save(out, quality=92)

if __name__ == '__main__':
    # usage: sim_display.py MODEL_ID R,G,B [out.png]   (needs build_models.py output in ./out or $FP_OUT)
    mid = sys.argv[1]
    tint = tuple(int(v) for v in sys.argv[2].split(','))
    out = sys.argv[3] if len(sys.argv) > 3 else 'sim_%s.png' % mid
    render(os.path.join(OUT, mid + '.json'), out, tint=tint, mode=2, row='TLC - WATERFALLS', marquee=2, sel=2,
           freq='100.9', call='WKIX', year='1996')
    print('wrote', out)
