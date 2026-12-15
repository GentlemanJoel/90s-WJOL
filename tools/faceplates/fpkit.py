"""fpkit - a small procedural renderer for car-stereo faceplate pictures.

Everything is drawn on a float canvas at SS x supersampling from signed
distance fields, lit with a fixed top-left light, then reduced with INTER_AREA.
Three layers are kept: rgb (the powered-off chassis), lit (an additive glow
layer: backlit legends, indicator halos) and glass (RGBA glare for the display).
Coordinates in every call are in 1x pixels of the final picture.
"""
import math, os
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont

FONT_DIR = os.environ.get('FP_FONTS', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'fonts', 'ttf') + os.sep)
_font_cache = {}

def font(name, px):
    key = (name, int(round(px)))
    if key not in _font_cache:
        path = name if os.path.isabs(name) else FONT_DIR + name
        _font_cache[key] = ImageFont.truetype(path, int(round(px)))
    return _font_cache[key]

def rgb(hexstr):
    h = hexstr.lstrip('#')
    return np.array([int(h[i:i+2], 16) / 255.0 for i in (0, 2, 4)], np.float32)

LIGHT = np.array([-0.50, -0.70, 0.55], np.float32)
LIGHT /= np.linalg.norm(LIGHT)
_Hv = LIGHT + np.array([0, 0, 1], np.float32)
_Hv /= np.linalg.norm(_Hv)

# ----------------------------------------------------------------- SDFs (1x units)
def sd_rrect(cx, cy, hw, hh, r):
    r = min(r, hw, hh)
    def f(X, Y):
        qx = np.abs(X - cx) - (hw - r)
        qy = np.abs(Y - cy) - (hh - r)
        return np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - r
    return f

def sd_box(x0, y0, x1, y1, r=0):
    return sd_rrect((x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2, (y1 - y0) / 2, r)

def sd_circle(cx, cy, r):
    return lambda X, Y: np.hypot(X - cx, Y - cy) - r

def sd_ellipse(cx, cy, rx, ry):
    # cheap, good enough for shading (not exact distance)
    def f(X, Y):
        k = np.hypot((X - cx) / rx, (Y - cy) / ry)
        return (k - 1.0) * min(rx, ry)
    return f

def sd_sub(a, b):      # a minus b
    return lambda X, Y: np.maximum(a(X, Y), -b(X, Y))

def sd_union(*fs):
    return lambda X, Y: np.minimum.reduce([f(X, Y) for f in fs])

def sd_poly(pts):
    """Exact-ish distance to a convex/concave polygon (1x pts)."""
    pts = np.asarray(pts, np.float32)
    def f(X, Y):
        n = len(pts)
        d = np.full(X.shape, 1e9, np.float32)
        s = np.ones(X.shape, np.float32)
        for i in range(n):
            a = pts[i]; b = pts[(i + 1) % n]
            e = b - a
            w = np.stack([X - a[0], Y - a[1]], -1)
            t = np.clip((w[..., 0] * e[0] + w[..., 1] * e[1]) / (e @ e), 0, 1)
            px = w[..., 0] - e[0] * t; py = w[..., 1] - e[1] * t
            d = np.minimum(d, px * px + py * py)
            c1 = Y >= a[1]; c2 = Y < b[1]
            c3 = e[0] * w[..., 1] > e[1] * w[..., 0]
            flip = (c1 & c2 & c3) | (~c1 & ~c2 & ~c3)
            s = np.where(flip, -s, s)
        return s * np.sqrt(d)
    return f

# ----------------------------------------------------------------- canvas
class Canvas:
    def __init__(self, W, H, ss=2, seed=11, bg=(0, 0, 0)):
        self.W, self.H, self.ss = W, H, ss
        self.w, self.h = W * ss, H * ss
        self.rgb = np.zeros((self.h, self.w, 3), np.float32)
        self.rgb[:] = np.asarray(bg, np.float32)
        self.lit = np.zeros((self.h, self.w, 3), np.float32)
        self.glass = np.zeros((self.h, self.w, 4), np.float32)   # straight alpha
        self.rng = np.random.default_rng(seed)
        self._brush = {}

    # -- geometry helpers
    def roi(self, x0, y0, x1, y1):
        s = self.ss
        X0 = max(0, int(math.floor(x0 * s))); Y0 = max(0, int(math.floor(y0 * s)))
        X1 = min(self.w, int(math.ceil(x1 * s))); Y1 = min(self.h, int(math.ceil(y1 * s)))
        xs = (np.arange(X0, X1, dtype=np.float32) + 0.5) / s
        ys = (np.arange(Y0, Y1, dtype=np.float32) + 0.5) / s
        X, Y = np.meshgrid(xs, ys)
        return (slice(Y0, Y1), slice(X0, X1)), X, Y

    def aa(self, d):
        return np.clip(0.5 - d * self.ss, 0.0, 1.0)

    # -- textures
    def brush(self, orient='h', long=70.0, thin=0.7):
        key = (orient, long, thin)
        if key not in self._brush:
            r = np.random.default_rng(5)
            if orient == 'h':
                n = r.standard_normal((self.h, self.w)).astype(np.float32)
                n = cv2.GaussianBlur(n, (0, 0), sigmaX=long * self.ss / 2, sigmaY=thin * self.ss)
            else:
                n = r.standard_normal((self.w, self.h)).astype(np.float32)
                n = cv2.GaussianBlur(n, (0, 0), sigmaX=long * self.ss / 2, sigmaY=thin * self.ss).T.copy()
            n /= (n.std() + 1e-6)
            self._brush[key] = np.clip(n / 3.0, -1, 1)
        return self._brush[key]

    def grain(self, sigma=0.6):
        key = ('g', sigma)
        if key not in self._brush:
            r = np.random.default_rng(9)
            n = r.standard_normal((self.h, self.w)).astype(np.float32)
            if sigma > 0:
                n = cv2.GaussianBlur(n, (0, 0), sigma * self.ss / 2)
            n /= (n.std() + 1e-6)
            self._brush[key] = np.clip(n / 3.0, -1, 1)
        return self._brush[key]

    # -- compositing primitives
    def shadow(self, sdf, bbox, dx=3, dy=5, blur=6, strength=0.55, spread=0):
        if strength <= 0 or blur <= 0:
            return
        x0, y0, x1, y1 = bbox
        pad = blur * 3 + abs(dx) + abs(dy) + spread + 2
        sl, X, Y = self.roi(x0 - pad, y0 - pad, x1 + pad, y1 + pad)
        m = self.aa(sdf(X - dx, Y - dy) - spread)
        m = cv2.GaussianBlur(m, (0, 0), blur * self.ss / 2.0)
        self.rgb[sl] *= (1.0 - strength * m)[..., None]

    def solid(self, sdf, bbox, color, *, bevel=3.0, height=1.0, crown=0.0, tex=None, tex_amt=0.0,
              ks=0.25, shin=28.0, metal=0.0, shadow=None, alpha=1.0, kd=0.65, spec_color=(1, 1, 1),
              inner_dark=0.0, rim=None, lit_edge=0.0):
        """Draw one bevelled solid. Returns (sl, X, Y, mask) for follow-ups."""
        x0, y0, x1, y1 = bbox
        if shadow:
            self.shadow(sdf, bbox, *shadow)
        pad = 3
        sl, X, Y = self.roi(x0 - pad, y0 - pad, x1 + pad, y1 + pad)
        d = sdf(X, Y)
        mask = self.aa(d) * alpha
        t = np.clip(-d, 0, None)
        u = np.clip(t / max(bevel, 1e-3), 0, 1)
        h = height * (1 - (1 - u) ** 2)
        if crown:
            tm = max(float(t.max()), 1e-3)
            h = h + crown * (1 - (1 - np.clip(t / tm, 0, 1)) ** 2)
        gy, gx = np.gradient(h, 1.0 / self.ss)
        nx, ny = -gx, -gy
        nz = np.ones_like(nx)
        inv = 1.0 / np.sqrt(nx * nx + ny * ny + nz * nz)
        nx *= inv; ny *= inv; nz *= inv
        diff = np.clip(nx * LIGHT[0] + ny * LIGHT[1] + nz * LIGHT[2], 0, 1) / LIGHT[2]
        shade = (1 - kd) + kd * diff
        col = np.asarray(color, np.float32)
        if col.ndim == 1:
            col = np.broadcast_to(col, X.shape + (3,))
        else:
            col = col[sl] if col.shape[:2] == (self.h, self.w) else col
        if tex is not None and tex_amt:
            tx = tex[sl] if tex.shape == (self.h, self.w) else tex
            col = col * (1 + tex_amt * tx)[..., None]
        out = col * shade[..., None]
        if metal > 0:
            env = 0.5 + 0.5 * np.clip(-1.4 * ny - 0.35 * nx, -1, 1)
            m = col * (0.45 + 0.95 * env)[..., None] * (0.7 + 0.3 * diff)[..., None]
            out = (1 - metal) * out + metal * m
        sp = np.clip(nx * _Hv[0] + ny * _Hv[1] + nz * _Hv[2], 0, 1) ** shin
        out = out + (ks * sp)[..., None] * np.asarray(spec_color, np.float32)
        if inner_dark:
            out = out * (1 - inner_dark * np.exp(-t / 5.0))[..., None]
        if rim is not None:
            rc, rw = rim
            rm = np.clip(1 - np.abs(d + rw / 2) / (rw / 2 + 1e-3), 0, 1)
            out = out * (1 - rm[..., None]) + np.asarray(rc, np.float32) * rm[..., None]
        if lit_edge:
            out = out + lit_edge * np.exp(-t / 1.5)[..., None]
        a = mask[..., None]
        self.rgb[sl] = self.rgb[sl] * (1 - a) + np.clip(out, 0, 1.5) * a
        return sl, X, Y, mask

    def fill(self, sdf, bbox, color, alpha=1.0, layer='rgb'):
        x0, y0, x1, y1 = bbox
        sl, X, Y = self.roi(x0 - 2, y0 - 2, x1 + 2, y1 + 2)
        m = (self.aa(sdf(X, Y)) * alpha)[..., None]
        tgt = self.rgb if layer == 'rgb' else self.lit
        col = np.asarray(color, np.float32)
        if layer == 'rgb':
            tgt[sl] = tgt[sl] * (1 - m) + col * m
        else:
            tgt[sl] = tgt[sl] + col * m
        return sl, X, Y, m[..., 0]

    def gradient_fill(self, sdf, bbox, c_top, c_bot, angle=90.0, alpha=1.0, layer='rgb', mid=None):
        x0, y0, x1, y1 = bbox
        sl, X, Y = self.roi(x0 - 2, y0 - 2, x1 + 2, y1 + 2)
        m = (self.aa(sdf(X, Y)) * alpha)[..., None]
        a = math.radians(angle)
        dx, dy = math.cos(a), math.sin(a)
        p = (X - x0) * dx + (Y - y0) * dy
        pr = (x1 - x0) * abs(dx) + (y1 - y0) * abs(dy)
        if dx < 0: p = p + (x1 - x0) * abs(dx) * 0  # keep simple
        t = np.clip(p / max(pr, 1), 0, 1)[..., None]
        ct = np.asarray(c_top, np.float32); cb = np.asarray(c_bot, np.float32)
        if mid is not None:
            cm = np.asarray(mid, np.float32)
            col = np.where(t < 0.5, ct + (cm - ct) * (t * 2), cm + (cb - cm) * ((t - 0.5) * 2))
        else:
            col = ct + (cb - ct) * t
        tgt = self.rgb if layer == 'rgb' else self.lit
        if layer == 'rgb':
            tgt[sl] = tgt[sl] * (1 - m) + col * m
        else:
            tgt[sl] = tgt[sl] + col * m

    def add_lit(self, sdf, bbox, color, gain=1.0, halo=0.0, halo_gain=0.5):
        """Additive light from a shape, with an optional blurred halo."""
        x0, y0, x1, y1 = bbox
        pad = halo * 3 + 3
        sl, X, Y = self.roi(x0 - pad, y0 - pad, x1 + pad, y1 + pad)
        m = self.aa(sdf(X, Y))
        col = np.asarray(color, np.float32)
        out = m[..., None] * col * gain
        if halo > 0:
            hm = cv2.GaussianBlur(m, (0, 0), halo * self.ss / 2.0)
            out = out + hm[..., None] * col * halo_gain
        self.lit[sl] += out

    # -- text
    def _text_mask(self, txt, fnt, size, tracking=0.0, skew=0.0, stroke=0.0):
        s = self.ss
        f = font(fnt, size * s)
        if tracking == 0:
            bb = f.getbbox(txt, stroke_width=int(stroke * s))
            w = bb[2] + int(abs(skew) * (bb[3] - bb[1])) + 8 * s
            h = bb[3] + 8 * s
            im = Image.new('L', (int(w), int(h)), 0)
            ImageDraw.Draw(im).text((4 * s, 2 * s), txt, font=f, fill=255, stroke_width=int(stroke * s), stroke_fill=255)
        else:
            adv = [f.getlength(ch) + tracking * s for ch in txt]
            w = int(sum(adv) + 12 * s + abs(skew) * size * s)
            h = int(size * s * 1.6)
            im = Image.new('L', (w, h), 0)
            dr = ImageDraw.Draw(im)
            x = 4 * s
            for ch, a in zip(txt, adv):
                dr.text((x, 2 * s), ch, font=f, fill=255, stroke_width=int(stroke * s), stroke_fill=255)
                x += a
        arr = np.asarray(im, np.float32) / 255.0
        if skew:
            hgt = arr.shape[0]
            M = np.float32([[1, -skew, skew * hgt * 0.8], [0, 1, 0]])
            arr = cv2.warpAffine(arr, M, (arr.shape[1], arr.shape[0]), flags=cv2.INTER_LINEAR)
        # trim to ink bbox
        ys, xs = np.where(arr > 0.02)
        if len(xs) == 0:
            return arr[:1, :1], 0, 0
        x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
        return arr[y0:y1, x0:x1], x0, y0

    def text(self, txt, x, y, fnt, size, color, *, anchor='lt', tracking=0.0, skew=0.0, stroke=0.0,
             layer='rgb', alpha=1.0, halo=0.0, halo_gain=0.6, gain=1.0, shade=None):
        """anchor: two letters, horizontal l/c/r + vertical t/m/b, relative to the INK box."""
        m, ox, oy = self._text_mask(txt, fnt, size, tracking, skew, stroke)
        mh, mw = m.shape
        s = self.ss
        ax = {'l': 0, 'c': mw / 2, 'r': mw}[anchor[0]]
        ay = {'t': 0, 'm': mh / 2, 'b': mh}[anchor[1]]
        px = int(round(x * s - ax)); py = int(round(y * s - ay))
        pad = int(halo * 3 * s) + 2
        X0 = px - pad; Y0 = py - pad; X1 = px + mw + pad; Y1 = py + mh + pad
        cx0, cy0 = max(0, X0), max(0, Y0); cx1, cy1 = min(self.w, X1), min(self.h, Y1)
        if cx1 <= cx0 or cy1 <= cy0:
            return
        full = np.zeros((Y1 - Y0, X1 - X0), np.float32)
        full[pad:pad + mh, pad:pad + mw] = m
        sub = full[cy0 - Y0:cy1 - Y0, cx0 - X0:cx1 - X0]
        sl = (slice(cy0, cy1), slice(cx0, cx1))
        col = np.asarray(color, np.float32)
        if layer in ('rgb', 'both'):
            a = (sub * alpha)[..., None]
            c2 = col
            if shade is not None:      # vertical gradient across the glyph box (top color, bottom color)
                tt = np.linspace(0, 1, sub.shape[0], dtype=np.float32)[:, None, None]
                c2 = np.asarray(shade[0], np.float32) * (1 - tt) + np.asarray(shade[1], np.float32) * tt
            self.rgb[sl] = self.rgb[sl] * (1 - a) + c2 * a
        if layer in ('lit', 'both'):
            out = sub[..., None] * col * gain
            if halo > 0:
                hm = cv2.GaussianBlur(sub, (0, 0), halo * s / 2.0)
                out = out + hm[..., None] * col * halo_gain
            self.lit[sl] += out
        return (px / s, py / s, mw / s, mh / s)

    def text_size(self, txt, fnt, size, tracking=0.0, skew=0.0):
        m, _, _ = self._text_mask(txt, fnt, size, tracking, skew)
        return m.shape[1] / self.ss, m.shape[0] / self.ss

    # -- glass overlay (RGBA, straight alpha)
    def glare(self, sdf, bbox, strength=0.10, angle=-24.0, width=0.28, offset=0.35, tint=(1, 1, 1)):
        x0, y0, x1, y1 = bbox
        sl, X, Y = self.roi(x0, y0, x1, y1)
        m = self.aa(sdf(X, Y))
        a = math.radians(angle)
        u = ((X - x0) * math.cos(a) + (Y - y0) * math.sin(a)) / max(x1 - x0, 1)
        v = np.clip(1 - np.abs(u - offset) / width, 0, 1)
        sheen = (v ** 1.5) * strength
        top = np.clip(1 - (Y - y0) / max((y1 - y0) * 0.55, 1), 0, 1) ** 1.8 * strength * 0.8
        al = np.clip((sheen + top) * m, 0, 1)
        g = self.glass[sl]
        a0 = g[..., 3]
        a1 = al + a0 * (1 - al)
        for i in range(3):
            g[..., i] = (g[..., i] * a0 * (1 - al) + tint[i] * al) / np.maximum(a1, 1e-4)
        g[..., 3] = a1

    # -- export
    def export_rgb(self, path, quality=90):
        im = cv2.resize(np.clip(self.rgb, 0, 1), (self.W, self.H), interpolation=cv2.INTER_AREA)
        Image.fromarray((im * 255 + 0.5).astype(np.uint8)).save(path, quality=quality, method=6)
        return im

    def export_lit(self, path, quality=88, base=None):
        im = cv2.resize(np.clip(self.lit, 0, 1), (self.W, self.H), interpolation=cv2.INTER_AREA)
        Image.fromarray((im * 255 + 0.5).astype(np.uint8)).save(path, quality=quality, method=6)
        return im

    def export_glass(self, path, quality=85):
        g = self.glass.copy()
        a = g[..., 3:4]
        pm = np.concatenate([g[..., :3] * a, a], -1)
        pm = cv2.resize(pm, (self.W, self.H), interpolation=cv2.INTER_AREA)
        a2 = pm[..., 3:4]
        straight = np.where(a2 > 1e-4, pm[..., :3] / np.maximum(a2, 1e-4), 0)
        out = np.concatenate([straight, a2], -1)
        Image.fromarray((np.clip(out, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGBA').save(path, quality=quality, method=6)
        return out

    def preview(self, path, lit_gain=1.0, glass=True, scale=1.0, tint=(1, 1, 1)):
        base = cv2.resize(np.clip(self.rgb, 0, 1), (self.W, self.H), interpolation=cv2.INTER_AREA)
        lit = cv2.resize(np.clip(self.lit, 0, 1), (self.W, self.H), interpolation=cv2.INTER_AREA)
        out = np.clip(base + lit * lit_gain * np.asarray(tint, np.float32), 0, 1)
        if glass:
            g = self.glass.copy(); a = g[..., 3:4]
            pm = cv2.resize(np.concatenate([g[..., :3] * a, a], -1), (self.W, self.H), interpolation=cv2.INTER_AREA)
            out = out * (1 - pm[..., 3:4]) + pm[..., :3]
        im = Image.fromarray((np.clip(out, 0, 1) * 255 + 0.5).astype(np.uint8))
        if scale != 1.0:
            im = im.resize((int(self.W * scale), int(self.H * scale)), Image.LANCZOS)
        im.save(path)
        return im

# ----------------------------------------------------------------- composite parts
def unit_body(c, box, radius=34, face=(0.06, 0.065, 0.075), trim=(0.62, 0.64, 0.68), trim_w=9, face_tex='h',
              face_tex_amt=0.05, face_grad=(1.10, 0.90)):
    """Chrome trim ring with the face panel set inside it (the picture's 'unit')."""
    x0, y0, x1, y1 = box
    outer = sd_box(x0, y0, x1, y1, radius)
    c.solid(outer, box, trim, bevel=trim_w * 0.9, height=1.2, metal=0.85, ks=0.5, shin=40,
            shadow=(0, 6, 14, 0.7), tex=c.brush('h'), tex_amt=0.10)
    inner_box = (x0 + trim_w, y0 + trim_w, x1 - trim_w, y1 - trim_w)
    inner = sd_box(*inner_box, radius - trim_w + 2)
    tex = c.brush('h') if face_tex == 'h' else (c.grain(0.8) if face_tex == 'g' else None)
    c.solid(inner, inner_box, face, bevel=3.0, height=0.8, tex=tex, tex_amt=face_tex_amt, ks=0.10, kd=0.55)
    # slow vertical light falloff over the face
    sl, X, Y = c.roi(*inner_box)
    m = c.aa(inner(X, Y))
    t = np.clip((Y - inner_box[1]) / (inner_box[3] - inner_box[1]), 0, 1)
    k = face_grad[0] + (face_grad[1] - face_grad[0]) * t
    c.rgb[sl] = c.rgb[sl] * (1 + (k[..., None] - 1) * m[..., None])
    return inner_box

def key_cap(c, cx, cy, w, h, color, *, r=10, bevel=4.0, height=1.0, shadow=(1, 3, 4, 0.55), tex=None,
            tex_amt=0.0, ks=0.35, crown=0.25, shin=30, metal=0.0, kd=0.7):
    box = (cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    f = sd_rrect(cx, cy, w / 2, h / 2, r)
    # dark well around the cap
    well = sd_rrect(cx, cy, w / 2 + 3, h / 2 + 3, r + 3)
    c.fill(well, (box[0] - 4, box[1] - 4, box[2] + 4, box[3] + 4), (0.012, 0.012, 0.015), alpha=0.9)
    c.solid(f, box, color, bevel=bevel, height=height, crown=crown, shadow=shadow, tex=tex, tex_amt=tex_amt,
            ks=ks, shin=shin, metal=metal, kd=kd)
    return f, box

def knob(c, cx, cy, R, *, ring=(0.05, 0.05, 0.055), cap=(0.62, 0.64, 0.67), cap_ratio=0.74, knurl=60,
         mark=None, shadow=(2, 7, 9, 0.7), spin=0.0, lathe=True):
    box = (cx - R, cy - R, cx + R, cy + R)
    # body with knurled edge
    c.shadow(sd_circle(cx, cy, R), box, *shadow)
    sl, X, Y = c.roi(cx - R - 3, cy - R - 3, cx + R + 3, cy + R + 3)
    d = np.hypot(X - cx, Y - cy) - R
    th = np.arctan2(Y - cy, X - cx)
    m = c.aa(d)
    t = np.clip(-d, 0, None)
    kn = 0.5 + 0.5 * np.cos(knurl * th)
    edge = np.clip(1 - t / (R * (1 - cap_ratio) + 1e-3), 0, 1)
    col = np.asarray(ring, np.float32)
    # ring lit like a cylinder: bright on the upper-left rim
    lamb = 0.55 + 0.45 * np.cos(th - math.radians(-130))
    shade = 0.55 + 0.9 * lamb * (0.5 + 0.5 * edge) * (0.55 + 0.45 * kn * edge + 0.45 * (1 - edge))
    out = col * shade[..., None] * 1.8
    # fine rim highlight
    rim = np.exp(-t / 1.6) * (0.25 + 0.5 * lamb)
    out = out + rim[..., None] * 0.55
    a = m[..., None]
    c.rgb[sl] = c.rgb[sl] * (1 - a) + out * a
    # metal cap
    rc = R * cap_ratio
    dc = np.hypot(X - cx, Y - cy) - rc
    mc = c.aa(dc)
    tc = np.clip(-dc, 0, None)
    capc = np.asarray(cap, np.float32)
    # conic (anisotropic) highlight: two bright lobes, rotates with `spin`
    conic = 0.62 + 0.38 * np.cos(2 * (th - math.radians(-135) - spin)) ** 3
    conic = conic + 0.12 * np.cos(2 * (th - math.radians(-45) - spin)) ** 3
    if lathe:
        rr = np.hypot(X - cx, Y - cy)
        r_rng = np.random.default_rng(3)
        rings = 0.5 + 0.5 * np.sin(rr * 2.6 * c.ss * 0.35 + 3 * np.sin(rr * 0.37))
        conic = conic * (0.94 + 0.06 * rings)
    bev = np.clip(1 - tc / 3.0, 0, 1)
    ocap = capc * conic[..., None] * (1 - 0.35 * bev[..., None]) + 0.30 * np.exp(-tc / 1.4)[..., None]
    # dark groove between ring and cap
    groove = np.exp(-np.abs(dc + 1.0) / 1.3)
    a2 = mc[..., None]
    c.rgb[sl] = c.rgb[sl] * (1 - a2) + ocap * a2
    c.rgb[sl] *= (1 - 0.45 * groove * m)[..., None]
    if mark is not None:       # indicator line on the cap
        ang = math.radians(mark)
        x1 = cx + math.cos(ang) * rc * 0.9; y1 = cy + math.sin(ang) * rc * 0.9
        x0 = cx + math.cos(ang) * rc * 0.45; y0 = cy + math.sin(ang) * rc * 0.45
        line_poly = sd_poly([(x0 - 1.6 * math.sin(ang), y0 + 1.6 * math.cos(ang)), (x1 - 1.6 * math.sin(ang), y1 + 1.6 * math.cos(ang)),
                             (x1 + 1.6 * math.sin(ang), y1 - 1.6 * math.cos(ang)), (x0 + 1.6 * math.sin(ang), y0 - 1.6 * math.cos(ang))])
        c.fill(line_poly, (cx - rc, cy - rc, cx + rc, cy + rc), (0.08, 0.08, 0.09), alpha=0.85)
    return (cx - R, cy - R, cx + R, cy + R)

def inset(c, box, r=8, depth=0.6, color=(0.01, 0.01, 0.012)):
    """A dark recessed pocket (display well / window)."""
    f = sd_box(*box, r)
    c.solid(f, box, color, bevel=3.0, height=-depth * 0 + 0.0, ks=0.0, kd=0.0)
    return f

def led_dot(c, cx, cy, r, color, gain=1.0, halo=10, off_color=(0.10, 0.02, 0.02)):
    f = sd_circle(cx, cy, r)
    c.solid(f, (cx - r, cy - r, cx + r, cy + r), off_color, bevel=r * 0.7, height=0.6, ks=0.5, shin=20, crown=0.3)
    c.add_lit(f, (cx - r, cy - r, cx + r, cy + r), color, gain=gain, halo=halo, halo_gain=0.45)

# ----------------------------------------------------------------- icons & small parts
def poly_fill(c, pts, color, layer='rgb', gain=1.0, halo=0.0, halo_gain=0.5, alpha=1.0):
    xs = [p[0] for p in pts]; ys = [p[1] for p in pts]
    bbox = (min(xs) - 1, min(ys) - 1, max(xs) + 1, max(ys) + 1)
    f = sd_poly(pts)
    if layer == 'rgb':
        c.fill(f, bbox, color, alpha=alpha)
    else:
        c.add_lit(f, bbox, color, gain=gain, halo=halo, halo_gain=halo_gain)

def icon(c, kind, cx, cy, s, color, layer='rgb', gain=1.0, halo=0.0):
    """Little silkscreen pictograms. s = half-size in px."""
    P = lambda pts: poly_fill(c, pts, color, layer, gain, halo)
    if kind == 'eject':
        P([(cx - s, cy + s * 0.15), (cx + s, cy + s * 0.15), (cx, cy - s * 0.85)])
        P([(cx - s, cy + s * 0.45), (cx + s, cy + s * 0.45), (cx + s, cy + s * 0.85), (cx - s, cy + s * 0.85)])
    elif kind in ('seek_l', 'seek_r'):
        d = -1 if kind == 'seek_l' else 1
        for k in (-0.5, 0.5):
            x = cx + k * s * 1.1
            P([(x + d * s * 0.55, cy), (x - d * s * 0.55, cy - s * 0.8), (x - d * s * 0.55, cy + s * 0.8)])
    elif kind == 'play':
        P([(cx - s * 0.6, cy - s), (cx + s, cy), (cx - s * 0.6, cy + s)])
    elif kind == 'arrows_lr':
        P([(cx - s, cy), (cx - s * 0.2, cy - s * 0.7), (cx - s * 0.2, cy + s * 0.7)])
        P([(cx + s, cy), (cx + s * 0.2, cy - s * 0.7), (cx + s * 0.2, cy + s * 0.7)])
    elif kind == 'power':
        r = s
        ring = lambda X, Y: np.abs(np.hypot(X - cx, Y - cy) - r * 0.82) - r * 0.16
        gap = sd_poly([(cx - r * 0.35, cy - r * 1.3), (cx + r * 0.35, cy - r * 1.3), (cx + r * 0.35, cy - r * 0.1), (cx - r * 0.35, cy - r * 0.1)])
        f = lambda X, Y: np.maximum(ring(X, Y), -gap(X, Y))
        bb = (cx - r - 2, cy - r - 2, cx + r + 2, cy + r + 2)
        if layer == 'rgb':
            c.fill(f, bb, color)
        else:
            c.add_lit(f, bb, color, gain=gain, halo=halo)
        bar = sd_box(cx - r * 0.13, cy - r * 1.05, cx + r * 0.13, cy - r * 0.05, r * 0.1)
        if layer == 'rgb':
            c.fill(bar, bb, color)
        else:
            c.add_lit(bar, bb, color, gain=gain, halo=halo)

def groove(c, x0, y0, x1, y1, depth=0.55):
    """Thin panel seam: dark line with a light edge under it (horizontal or vertical)."""
    if abs(x1 - x0) >= abs(y1 - y0):
        f1 = sd_box(x0, y0 - 1.0, x1, y0 + 1.0, 1.0); c.fill(f1, (x0, y0 - 3, x1, y0 + 3), (0, 0, 0), alpha=depth)
        f2 = sd_box(x0, y0 + 1.0, x1, y0 + 2.2, 0.6); c.fill(f2, (x0, y0 - 3, x1, y0 + 4), (1, 1, 1), alpha=depth * 0.22)
    else:
        f1 = sd_box(x0 - 1.0, y0, x0 + 1.0, y1, 1.0); c.fill(f1, (x0 - 3, y0, x0 + 3, y1), (0, 0, 0), alpha=depth)
        f2 = sd_box(x0 + 1.0, y0, x0 + 2.2, y1, 0.6); c.fill(f2, (x0 - 3, y0, x0 + 4, y1), (1, 1, 1), alpha=depth * 0.22)

def screw(c, cx, cy, r=7, color=(0.42, 0.43, 0.45), angle=35):
    f = sd_circle(cx, cy, r)
    c.solid(f, (cx - r, cy - r, cx + r, cy + r), color, bevel=r * 0.8, height=0.8, metal=0.8, ks=0.5, shadow=(1, 2, 3, 0.5), crown=0.3)
    a = math.radians(angle)
    sl = sd_poly([(cx - math.cos(a) * r * 0.75 - math.sin(a) * 1.0, cy - math.sin(a) * r * 0.75 + math.cos(a) * 1.0),
                  (cx + math.cos(a) * r * 0.75 - math.sin(a) * 1.0, cy + math.sin(a) * r * 0.75 + math.cos(a) * 1.0),
                  (cx + math.cos(a) * r * 0.75 + math.sin(a) * 1.0, cy + math.sin(a) * r * 0.75 - math.cos(a) * 1.0),
                  (cx - math.cos(a) * r * 0.75 + math.sin(a) * 1.0, cy - math.sin(a) * r * 0.75 - math.cos(a) * 1.0)])
    c.fill(sl, (cx - r, cy - r, cx + r, cy + r), (0.08, 0.08, 0.09), alpha=0.9)

def vent_slots(c, x0, y0, x1, y1, n, vertical=False, color=(0.0, 0.0, 0.0), w=5):
    for i in range(n):
        if vertical:
            x = x0 + (x1 - x0) * i / max(n - 1, 1)
            f = sd_box(x - w / 2, y0, x + w / 2, y1, w / 2)
        else:
            y = y0 + (y1 - y0) * i / max(n - 1, 1)
            f = sd_box(x0, y - w / 2, x1, y + w / 2, w / 2)
        c.fill(f, (x0 - 4, y0 - 4, x1 + 4, y1 + 4), color, alpha=0.85)

def backlit_cap(c, cx, cy, w, h, body, legend, *, fnt='chakra-petch-700.ttf', size=30, ink=(0.12, 0.12, 0.12),
                lit_color=(1.0, 1.0, 1.0), r=12, tex=None, tex_amt=0.0, cap_glow=0.22, kind=None, icon_s=0.0,
                bevel=4.0, crown=0.25, ks=0.35, sub=None, sub_size=15, legend_dy=0.0, metal=0.0, tracking=0.0,
                shadow=(1, 3, 4, 0.55)):
    """A key cap with a printed legend (rgb) and the same legend lit (lit layer, tintable)."""
    f, box = key_cap(c, cx, cy, w, h, body, r=r, bevel=bevel, crown=crown, tex=tex, tex_amt=tex_amt, ks=ks,
                     metal=metal, shadow=shadow)
    # cap glow (light bleeding through a translucent cap)
    if cap_glow > 0:
        sl, X, Y = c.roi(*box)
        m = c.aa(f(X, Y))
        yy = (Y - box[1]) / (box[3] - box[1])
        g = (cap_glow * (0.7 + 0.5 * np.sin(np.pi * yy)))[..., None]
        c.lit[sl] += m[..., None] * g
    dy = legend_dy
    if kind:
        icon(c, kind, cx, cy + dy, icon_s or h * 0.22, ink, 'rgb')
        icon(c, kind, cx, cy + dy, icon_s or h * 0.22, lit_color, 'lit', gain=1.0, halo=6)
    if legend:
        c.text(legend, cx, cy + dy, fnt, size, ink, anchor='cm', layer='rgb', tracking=tracking)
        c.text(legend, cx, cy + dy, fnt, size, lit_color, anchor='cm', layer='lit', halo=7, tracking=tracking)
    if sub:
        c.text(sub, cx, cy + h * 0.30, fnt, sub_size, ink, anchor='cm', layer='rgb')
        c.text(sub, cx, cy + h * 0.30, fnt, sub_size, lit_color, anchor='cm', layer='lit', halo=4)
    return f, box


def wjol_badge(c, cx, cy, w=150, h=34, *, body=(0.05, 0.05, 0.06), edge=(0.55, 0.57, 0.62), c1=(1.0, 0.85, 0.15),
               c2=(0.95, 0.95, 0.97), size=None, lit_gain=0.55, r=None):
    """Small '90s WJOL' station badge: a rounded plate with the name printed on it.
    The text is also drawn on the lit layer so it glows with ILLUM."""
    r = r if r is not None else h * 0.28
    size = size or h * 0.62
    box = (cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    f = sd_box(*box, r)
    c.solid(f, (box[0] - 6, box[1] - 6, box[2] + 6, box[3] + 6), body, bevel=2.5, height=0.5, ks=0.3, shadow=(0, 2, 3, 0.55))
    ring = lambda X, Y: np.abs(sd_box(*box, r)(X, Y) + 2.5) - 0.9
    c.fill(ring, box, edge)
    tw1, _ = c.text_size('90s', 'audiowide-400.ttf', size, tracking=1)
    tw2, _ = c.text_size('WJOL', 'audiowide-400.ttf', size, tracking=1)
    gap = size * 0.35
    x0 = cx - (tw1 + gap + tw2) / 2
    for layer, k1, k2 in (('rgb', c1, c2), ('lit', (1, 1, 1), (1, 1, 1))):
        kw = dict(layer=layer, gain=lit_gain, halo=3) if layer == 'lit' else {}
        c.text('90s', x0, cy, 'audiowide-400.ttf', size, k1, anchor='lm', tracking=1, skew=0.10, **kw)
        c.text('WJOL', x0 + tw1 + gap, cy, 'audiowide-400.ttf', size, k2, anchor='lm', tracking=1, skew=0.10, **kw)


def peeled_sticker(c, cx, cy, w=300, h=96, angle=-5.0, *, paper=(0.93, 0.92, 0.86), c1=(0.85, 0.1, 0.45),
                   c2=(0.1, 0.35, 0.65), curl=0.22):
    """Crooked paper '90s WJOL' sticker with a peeled (curled) bottom-right corner and a soft shadow.
    Drawn into c.rgb only (a sticker does not glow). angle in degrees, negative = counterclockwise."""
    S = 3
    pad = 30
    W, H = int((w + pad * 2) * S), int((h + pad * 2) * S)
    img = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = pad * S, pad * S, (pad + w) * S, (pad + h) * S
    k = int(curl * min(w, h) * S)
    pc = tuple(int(v * 255) for v in paper)
    d.rounded_rectangle((x0, y0, x1, y1), radius=int(h * 0.12 * S), fill=pc + (255,))
    # peeled corner: cut triangle, then draw the folded-back flap (lighter, shadowed)
    d.polygon([(x1 - k, y1), (x1 + 2, y1 + 2), (x1 + 2, y1 - k)], fill=(0, 0, 0, 0))
    d.polygon([(x1 - k, y1), (x1, y1 - k), (x1 - k * 0.15, y1 - k * 0.15)], fill=(214, 211, 200, 255))
    d.line([(x1 - k, y1), (x1, y1 - k)], fill=(150, 148, 140, 255), width=max(1, S))
    fnt = font('audiowide-400.ttf', int(h * 0.40 * S))
    t1, t2 = '90s', 'WJOL'
    gap = int(h * 0.2 * S)
    w1 = d.textlength(t1, font=fnt)
    w2 = d.textlength(t2, font=fnt)
    tx = (W - (w1 + gap + w2)) / 2
    ty = H / 2
    d.text((tx, ty), t1, font=fnt, fill=tuple(int(v * 255) for v in c1) + (255,), anchor='lm')
    d.text((tx + w1 + gap, ty), t2, font=fnt, fill=tuple(int(v * 255) for v in c2) + (255,), anchor='lm')
    img = img.rotate(-angle, resample=Image.BICUBIC, expand=True)
    img = img.resize((img.width // S, img.height // S), Image.LANCZOS)
    a = np.asarray(img, np.float32) / 255.0
    rgb, al = a[..., :3], a[..., 3]
    sh = cv2.GaussianBlur(al, (0, 0), 3.0) * 0.55
    ox, oy = int(cx - img.width / 2), int(cy - img.height / 2)
    y_a, x_a = max(0, oy), max(0, ox)
    y_b, x_b = min(c.h, oy + img.height), min(c.w, ox + img.width)
    if y_b <= y_a or x_b <= x_a:
        return
    sy, sx = y_a - oy, x_a - ox
    hh, ww = y_b - y_a, x_b - x_a
    dst = c.rgb[y_a:y_b, x_a:x_b]
    sm = np.roll(np.roll(sh, 3, 0), 3, 1)[sy:sy + hh, sx:sx + ww]
    dst *= (1 - sm)[..., None]
    A = al[sy:sy + hh, sx:sx + ww][..., None]
    dst[:] = dst * (1 - A) + rgb[sy:sy + hh, sx:sx + ww] * A
