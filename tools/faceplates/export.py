"""Writes one model's pictures + spec. Thumbnails get a little fake display content."""
import json, os
import numpy as np, cv2
from PIL import Image
from fpkit import font

ILLUM = ['#FF5A1F', '#FFB000', '#35E06A', '#2FD9E8', '#3C8CFF', '#B45CFF', '#FF3D9A', '#F2F2F2']

def hex2rgb(h):
    h = h.lstrip('#'); return tuple(int(h[i:i+2], 16) / 255.0 for i in (0, 2, 4))

def export_model(c, spec, outdir, thumb_text='93.3', thumb_font='orbitron-700.ttf', tint_index=0, thumb_ink=None, thumb_dy=0.08):
    os.makedirs(outdir, exist_ok=True)
    mid = spec['id']
    c.export_rgb(f'{outdir}/fpm_{mid}_base.webp', 90)
    c.export_lit(f'{outdir}/fpm_{mid}_lit.webp', 86)
    c.export_glass(f'{outdir}/fpm_{mid}_glass.webp', 82)
    tint = np.array(hex2rgb(ILLUM[tint_index]), np.float32)
    base = cv2.resize(np.clip(c.rgb, 0, 1), (c.W, c.H), interpolation=cv2.INTER_AREA)
    lit = cv2.resize(np.clip(c.lit, 0, 1), (c.W, c.H), interpolation=cv2.INTER_AREA)
    g = c.glass.copy(); a = g[..., 3:4]
    pm = cv2.resize(np.concatenate([g[..., :3] * a, a], -1), (c.W, c.H), interpolation=cv2.INTER_AREA)
    out = np.clip(base + lit * tint, 0, 1)
    im = Image.fromarray((out * 255 + 0.5).astype(np.uint8))
    # a little fake glass content so the picker shows a powered-on unit
    from PIL import ImageDraw
    d = spec['display']['rect']
    dr = ImageDraw.Draw(im)
    f = font(thumb_font, (d[3] - d[1]) * 0.42)
    col = tuple(int(v * 255) for v in (thumb_ink if thumb_ink else tint))
    bb = dr.textbbox((0, 0), thumb_text, font=f)
    cx = (d[0] + d[2]) / 2; cy = (d[1] + d[3]) / 2 - (d[3] - d[1]) * thumb_dy
    dr.text((cx - (bb[2] + bb[0]) / 2, cy - (bb[3] + bb[1]) / 2), thumb_text, font=f, fill=col)
    arr = np.asarray(im, np.float32) / 255.0
    arr = arr * (1 - pm[..., 3:4]) + pm[..., :3]
    im = Image.fromarray((np.clip(arr, 0, 1) * 255 + 0.5).astype(np.uint8))
    # crop to the unit with a little margin, then shrink
    u = spec['unit']
    im = im.crop((max(0, u[0] - 20), max(0, u[1] - 20), min(c.W, u[2] + 20), min(c.H, u[3] + 20)))
    tw = 760; th = int(tw * im.height / im.width)
    im.resize((tw, th), Image.LANCZOS).save(f'{outdir}/fpm_{mid}_thumb.webp', quality=86, method=6)
    spec['tint_index'] = tint_index
    json.dump(spec, open(f'{outdir}/{mid}.json', 'w'), indent=1)
    return spec
