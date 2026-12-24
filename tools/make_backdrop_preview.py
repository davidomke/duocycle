#!/usr/bin/env python3
"""Labeled preview mock: DuoCycle v0.3.24 adaptive backdrop.
White-background figure (Tonto-like) in Top layout: before = fixed
teal-purple seam, after = backdrop derived from the white border.
Not a screenshot. Usage: make_backdrop_preview.py <stamp>"""
import os, sys
from PIL import Image, ImageDraw, ImageFont
OUT = os.path.expanduser("~/workspace/your_files")
BOLD = "/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf"
stamp = sys.argv[1] if len(sys.argv) > 1 else "preview"
W, H = 900, 1150
img = Image.new("RGB", (W, H), (16, 14, 34)); d = ImageDraw.Draw(img)
def f(p, s): return ImageFont.truetype(p, s)
d.text((W // 2, 45), "Adaptive backdrop (v0.3.24)", font=f(BOLD, 40),
       fill=(245, 246, 252), anchor="ma")
d.text((W // 2, 100), "preview mock — not a screenshot", font=f(REG, 26),
       fill=(150, 155, 185), anchor="ma")

def phone(x0, label, stops):
    pw, ph = 360, 800; y0 = 190
    # backdrop gradient
    for y in range(ph):
        t = y / ph
        if t < 0.48:
            c1, c2, tt = stops[0], stops[1], t / 0.48
        else:
            c1, c2, tt = stops[1], stops[2], (t - 0.48) / 0.52
        c = tuple(round(c1[i] + (c2[i] - c1[i]) * tt) for i in range(3))
        d.line([(x0, y0 + y), (x0 + pw, y0 + y)], fill=c)
    # white square product shot, top ~58%
    ph_h = int(ph * 0.58)
    d.rectangle([x0, y0, x0 + pw, y0 + ph_h], fill=(250, 250, 248))
    cx = x0 + pw // 2
    # simple figure silhouette
    d.ellipse([cx - 42, y0 + 70, cx + 42, y0 + 175], fill=(238, 232, 222),
              outline=(60, 55, 60), width=3)
    d.polygon([(cx - 58, y0 + 70), (cx, y0 + 30), (cx + 58, y0 + 70)],
              fill=(40, 36, 44))
    d.rounded_rectangle([cx - 62, y0 + 175, cx + 62, y0 + 300], 24,
                        fill=(52, 58, 66))
    d.rectangle([cx - 62, y0 + 300, cx - 8, y0 + 430], fill=(74, 44, 40))
    d.rectangle([cx + 8, y0 + 300, cx + 62, y0 + 430], fill=(74, 44, 40))
    d.ellipse([cx - 120, y0 + 425, cx + 120, y0 + 460], fill=(196, 110, 78))
    d.rounded_rectangle([x0, y0, x0 + pw, y0 + ph], 28,
                        outline=(90, 80, 140), width=3)
    d.text((x0 + pw // 2, y0 + ph + 22), label, font=f(BOLD, 30),
           fill=(245, 246, 252), anchor="ma")

phone(60, "Before",
      [(0, 96, 102), (16, 58, 104), (66, 30, 124)])
# stops for white edge per Backdrop.stops math (approx)
phone(480, "After: adaptive",
      [(220, 232, 232), (178, 196, 214), (140, 128, 178)])
img.save(os.path.join(OUT, f"DuoCycle-backdrop-preview-{stamp}.jpg"), quality=90)
print("wrote", stamp)
