#!/usr/bin/env python3
"""Generate DuoCycle's bundled sample art (own art, no third-party images).

Two matched sample pairs (moonlit hills, aurora lake) at Duo top/bottom
sizes, the generic countdown default photo, and the widget picker
preview photo. Run with the workspace venv python (Pillow).
"""
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SAMPLES = os.path.join(ROOT, "app/src/main/assets/samples")
WIDGET = os.path.join(ROOT, "app/src/main/assets/widget")
NODPI = os.path.join(ROOT, "app/src/main/res/drawable-nodpi")


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(w, h, stops):
    img = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        for i in range(len(stops) - 1):
            t0, c0 = stops[i]
            t1, c1 = stops[i + 1]
            if t0 <= t <= t1:
                d.line([(0, y), (w, y)], fill=lerp(c0, c1, (t - t0) / max(1e-6, t1 - t0)))
                break
    return img


def stars(img, n, seed, ymax_frac=0.75):
    rnd = random.Random(seed)
    d = ImageDraw.Draw(img, "RGBA")
    w, h = img.size
    for _ in range(n):
        x, y = rnd.uniform(0, w), rnd.uniform(0, h * ymax_frac)
        r = rnd.uniform(0.6, 2.2)
        a = rnd.randint(90, 255)
        d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 255, 255, a))


def moon(img, cx, cy, r):
    glow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([cx - r * 3.2, cy - r * 3.2, cx + r * 3.2, cy + r * 3.2],
               fill=(255, 240, 200, 70))
    img.paste(Image.alpha_composite(img.convert("RGBA"),
                                    glow.filter(ImageFilter.GaussianBlur(r))), (0, 0))
    d = ImageDraw.Draw(img)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(250, 243, 214))
    for dx, dy, cr in [(-0.35, -0.2, 0.16), (0.3, 0.25, 0.12), (0.05, -0.45, 0.09)]:
        d.ellipse([cx + dx * r - cr * r, cy + dy * r - cr * r,
                   cx + dx * r + cr * r, cy + dy * r + cr * r], fill=(232, 220, 188))


def hills(img, base_y, amp, color, seed, phase=0.0):
    w, h = img.size
    rnd = random.Random(seed)
    pts = []
    for x in range(0, w + 40, 40):
        y = base_y + math.sin(x / w * math.pi * 2.2 + phase) * amp \
            + math.sin(x / w * math.pi * 5.7 + phase * 2) * amp * 0.35 \
            + rnd.uniform(-amp * 0.12, amp * 0.12)
        pts.append((x, y))
    ImageDraw.Draw(img).polygon(pts + [(w, h), (0, h)], fill=color)


def pines(img, y_base, color, seed, n=26, scale=1.0):
    rnd = random.Random(seed)
    d = ImageDraw.Draw(img)
    w, h = img.size
    for _ in range(n):
        x = rnd.uniform(0, w)
        th = rnd.uniform(46, 120) * scale
        y = y_base + rnd.uniform(-14, 26) * scale
        tw = th * 0.34
        for i in range(3):
            yy = y - th * i / 3
            ww = tw * (1 - i * 0.26)
            d.polygon([(x - ww / 2, yy), (x + ww / 2, yy), (x, yy - th / 2.4)], fill=color)
        d.rectangle([x - 3 * scale, y, x + 3 * scale, y + 12 * scale], fill=color)


def moonlit(w, h, seed):
    img = gradient(w, h, [(0.0, (7, 24, 44)), (0.45, (16, 52, 84)),
                          (0.75, (44, 38, 96)), (1.0, (24, 16, 52))])
    stars(img, 420, seed)
    moon(img, w * 0.72, h * 0.26, min(w, h) * 0.085)
    hills(img, h * 0.62, h * 0.045, (22, 44, 66), seed + 1, 0.4)
    hills(img, h * 0.76, h * 0.05, (14, 32, 50), seed + 2, 2.1)
    pines(img, h * 0.80, (10, 24, 38), seed + 3, scale=h / 1080)
    hills(img, h * 0.90, h * 0.035, (8, 18, 32), seed + 4, 4.0)
    return img


def aurora(w, h, seed):
    img = gradient(w, h, [(0.0, (10, 16, 48)), (0.5, (26, 30, 84)),
                          (0.8, (52, 36, 104)), (1.0, (20, 14, 48))])
    stars(img, 380, seed)
    # aurora ribbons
    rib = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rib)
    for band, (col, y0, amp, alpha) in enumerate([
            ((64, 255, 190), 0.16, 0.05, 120),
            ((120, 220, 255), 0.26, 0.06, 90),
            ((190, 140, 255), 0.36, 0.05, 70)]):
        pts_top, pts_bot = [], []
        for x in range(0, w + 20, 20):
            y = h * y0 + math.sin(x / w * math.pi * 2.6 + band * 1.3) * h * amp
            pts_top.append((x, y))
            pts_bot.append((x, y + h * (0.10 + 0.03 * math.sin(x / w * 9 + band))))
        rd.polygon(pts_top + pts_bot[::-1], fill=col + (alpha,))
    img = Image.alpha_composite(img.convert("RGBA"),
                                rib.filter(ImageFilter.GaussianBlur(18))).convert("RGB")
    hills(img, h * 0.66, h * 0.06, (24, 34, 70), seed + 1, 1.2)
    # lake with reflection streaks
    d = ImageDraw.Draw(img, "RGBA")
    lake_y = int(h * 0.80)
    d.rectangle([0, lake_y, w, h], fill=(14, 26, 58, 255))
    rnd = random.Random(seed + 5)
    for _ in range(160):
        x = rnd.uniform(0, w)
        y = rnd.uniform(lake_y + 4, h - 4)
        ln = rnd.uniform(14, 90) * (0.4 + (y - lake_y) / max(1, h - lake_y))
        col = rnd.choice([(64, 255, 190), (150, 200, 255), (220, 190, 255)])
        d.line([(x, y), (x + ln, y)], fill=col + (rnd.randint(40, 130),), width=2)
    pines(img, lake_y + h * 0.01, (10, 18, 40), seed + 3, n=18, scale=h / 1080)
    return img


def main():
    os.makedirs(SAMPLES, exist_ok=True)
    os.makedirs(WIDGET, exist_ok=True)
    jobs = [
        (moonlit(1920, 1080, 11), os.path.join(SAMPLES, "sample-moonlit-hills-top-1920x1080.jpg")),
        (moonlit(1280, 960, 12), os.path.join(SAMPLES, "sample-moonlit-hills-bottom-1280x960.jpg")),
        (aurora(1920, 1080, 21), os.path.join(SAMPLES, "sample-aurora-lake-top-1920x1080.jpg")),
        (aurora(1280, 960, 22), os.path.join(SAMPLES, "sample-aurora-lake-bottom-1280x960.jpg")),
        (moonlit(960, 720, 13), os.path.join(WIDGET, "default-photo.jpg")),
    ]
    for img, path in jobs:
        img.save(path, quality=88)
        print(path, img.size, os.path.getsize(path))
    # widget picker preview photo: centre crop of moonlit top
    top = Image.open(jobs[0][1])
    crop = top.crop((480, 60, 1440, 660)).resize((960, 600))
    crop.save(os.path.join(NODPI, "widget_preview_photo.jpg"), quality=87)
    print("widget_preview_photo.jpg", crop.size)


if __name__ == "__main__":
    main()
