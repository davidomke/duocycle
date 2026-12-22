#!/usr/bin/env python3
"""Generate DuoCycle's adaptive-icon layers, legacy launcher PNGs, and the
widget picker preview photo. Run from anywhere; paths are repo-relative.

Icon design (432px = 108dp adaptive canvas, art inside the 66dp safe
circle): deep teal->purple gradient background; foreground is a wide top
screen over a squarer bottom screen (the Duo), white-outlined, with two
white cycle arrows arcing around the stack. No text.
"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RES = os.path.join(ROOT, "app/src/main/res")
SS = 4                      # supersample factor
S = 432 * SS                # working canvas


def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def diagonal_gradient(size, stops):
    """stops: [(pos0..1, (r,g,b)), ...] along the top-left->bottom-right diagonal."""
    small = 256
    strip = Image.new("RGB", (small, 1))
    px = strip.load()
    for x in range(small):
        t = x / (small - 1)
        for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
            if p0 <= t <= p1:
                px[x, 0] = lerp(c0, c1, (t - p0) / max(p1 - p0, 1e-9))
                break
    grad = strip.resize((size * 2, size * 2)).rotate(45, resample=Image.BILINEAR)
    cx = grad.width // 2
    return grad.crop((cx - size // 2, cx - size // 2, cx + size // 2, cx + size // 2))


def rounded_panel(size, box, radius, stops, stroke_w):
    """Gradient-filled rounded rect with white outline, on transparent layer."""
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    grad = diagonal_gradient(size, stops).convert("RGBA")
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle(box, radius, fill=255)
    layer.paste(grad, (0, 0), mask)
    d = ImageDraw.Draw(layer)
    d.rounded_rectangle(box, radius, outline=(255, 255, 255, 255), width=stroke_w)
    return layer


def arrowhead(draw, cx, cy, angle_deg, length, half_w, fill):
    """Triangle tip ahead of (cx,cy) along the clockwise tangent at angle_deg
    (PIL angle coords: 0=east, increasing clockwise)."""
    th = math.radians(angle_deg)
    dx, dy = -math.sin(th), math.cos(th)          # clockwise tangent
    px, py = math.cos(th), math.sin(th)           # radial (perpendicular)
    tip = (cx + dx * length, cy + dy * length)
    base = (cx - dx * length * 0.25, cy - dy * length * 0.25)
    draw.polygon([tip,
                  (base[0] + px * half_w, base[1] + py * half_w),
                  (base[0] - px * half_w, base[1] - py * half_w)], fill=fill)


def make_background():
    bg = diagonal_gradient(S, [(0.0, (4, 62, 72)), (0.52, (18, 38, 94)),
                               (1.0, (62, 26, 112))])
    return bg.resize((432, 432), Image.LANCZOS)


def make_foreground():
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    c = 216 * SS
    r = 124 * SS
    # Cycle arcs behind the panels: right side sweeping down, left side up.
    for start, end in ((305, 35), (125, 205)):
        d.arc([c - r, c - r, c + r, c + r], start, end,
              fill=(255, 255, 255, 235), width=15 * SS)
    # Soft shadow under the panel stack.
    shadow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle([118 * SS, 130 * SS, 314 * SS, 222 * SS], 26 * SS,
                         fill=(0, 0, 0, 110))
    sd.rounded_rectangle([134 * SS, 234 * SS, 298 * SS, 330 * SS], 24 * SS,
                         fill=(0, 0, 0, 110))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(6 * SS)))
    # Top screen: wide 16:9-ish, teal -> blue, moon + stars.
    img.alpha_composite(rounded_panel(
        S, [118 * SS, 122 * SS, 314 * SS, 214 * SS], 26 * SS,
        [(0.0, (0, 184, 178)), (1.0, (29, 111, 209))], 7 * SS))
    # Bottom screen: squarer 4:3-ish, purple -> violet.
    img.alpha_composite(rounded_panel(
        S, [134 * SS, 226 * SS, 298 * SS, 322 * SS], 24 * SS,
        [(0.0, (106, 63, 212)), (1.0, (155, 77, 222))], 7 * SS))
    d = ImageDraw.Draw(img)
    d.ellipse([(272 - 20) * SS, (158 - 20) * SS, (272 + 20) * SS, (158 + 20) * SS],
              fill=(255, 255, 255, 240))
    for x, y, rad in ((160, 150, 5), (196, 176, 4), (238, 146, 4)):
        d.ellipse([(x - rad) * SS, (y - rad) * SS, (x + rad) * SS, (y + rad) * SS],
                  fill=(255, 255, 255, 220))
    d.ellipse([(176 - 15) * SS, (264 - 15) * SS, (176 + 15) * SS, (264 + 15) * SS],
              fill=(255, 255, 255, 240))
    for x, y, rad in ((228, 252, 4), (258, 282, 5)):
        d.ellipse([(x - rad) * SS, (y - rad) * SS, (x + rad) * SS, (y + rad) * SS],
                  fill=(255, 255, 255, 220))
    # Arrowheads at the arc ends, clear of the panels.
    for ang in (35, 205):
        th = math.radians(ang)
        arrowhead(d, c + r * math.cos(th), c + r * math.sin(th), ang,
                  30 * SS, 19 * SS, (255, 255, 255, 255))
    return img.resize((432, 432), Image.LANCZOS)


def main():
    bg = make_background()
    fg = make_foreground()
    nodpi = os.path.join(RES, "drawable-nodpi")
    os.makedirs(nodpi, exist_ok=True)
    bg.save(os.path.join(nodpi, "ic_launcher_background.png"))
    fg.save(os.path.join(nodpi, "ic_launcher_foreground.png"))
    # Legacy full-bleed icon per density (launcher applies its own mask).
    full = bg.convert("RGBA")
    full.alpha_composite(fg)
    for name, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96),
                     ("xxhdpi", 144), ("xxxhdpi", 192)):
        d = os.path.join(RES, "mipmap-" + name)
        os.makedirs(d, exist_ok=True)
        icon = full.resize((px, px), Image.LANCZOS)
        icon.save(os.path.join(d, "ic_launcher.png"))
        icon.save(os.path.join(d, "ic_launcher_round.png"))
    # Widget picker preview photo: bundled aurora sample, 8:5 crop.
    src = Image.open(os.path.join(
        ROOT, "app/src/main/assets/samples/sample-moonlit-hills-top-1920x1080.jpg"))
    w, h = src.size
    crop_h = int(w * 5 / 8)
    top = max(0, (h - crop_h) // 2)
    src.crop((0, top, w, top + crop_h)).resize((960, 600), Image.LANCZOS).save(
        os.path.join(nodpi, "widget_preview_photo.jpg"), quality=87)
    print("icon layers + legacy PNGs + widget preview photo written")


if __name__ == "__main__":
    main()
