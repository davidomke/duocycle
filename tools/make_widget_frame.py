#!/usr/bin/env python3
"""Generate widget_frame.9.png: teal->purple gradient border, transparent
center (v0.3.9).

Why a 9-patch: the old widget_bg shape filled the WHOLE root layout with
an opaque gradient, so the translucent inner card only darkened that
gradient and the wallpaper never showed through (David, S25+ v0.3.8:
"not seeing transparency at all"). A shape cannot punch a transparent
hole inside a gradient border; a 9-patch can. Stretch regions sit in the
middle of each edge so corners keep their radius at any widget size and
the gradient ends stay teal (left) / purple (right).

Output: app/src/main/res/drawable-nodpi/widget_frame.9.png
(nodpi: 1px == 1dp; border 3dp, outer radius 28dp, inner radius 25dp,
matching the old widget_bg / inner-card geometry.)
"""
import os
from PIL import Image, ImageDraw

W = H = 122          # includes 1px 9-patch guide border; content 120x120
R_OUT, R_IN, BORDER = 28, 25, 3
TEAL = (0x00, 0xAA, 0xA5)
MID = (0x2A, 0x6F, 0xA8)
PURPLE = (0x7C, 0x4D, 0xDC)


def grad(x, w):
    t = x / max(1, w - 1)
    if t < 0.5:
        a, b, t = TEAL, MID, t * 2
    else:
        a, b, t = MID, PURPLE, (t - 0.5) * 2
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)


def main():
    # Gradient rounded-rect ring at 4x, downscaled for smooth corners.
    S = 4
    big = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    for x in range(W * S):
        d.line([(x, 0), (x, H * S)], fill=grad(x, W * S))
    mask = Image.new("L", (W * S, H * S), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([S, S, W * S - S - 1, H * S - S - 1],
                         radius=R_OUT * S, fill=255)
    md.rounded_rectangle([(1 + BORDER) * S, (1 + BORDER) * S,
                          (W - 1 - BORDER) * S - 1, (H - 1 - BORDER) * S - 1],
                         radius=R_IN * S, fill=0)
    big.putalpha(mask)
    img = big.resize((W, H), Image.LANCZOS)

    # 9-patch guides: opaque black only. Stretch: middle of top/left
    # edges. Content area: nearly everything (layout padding handles
    # insets), so right/bottom guides span the full content extent.
    px = img.load()
    for x in range(W):
        px[x, 0] = px[x, H - 1] = (0, 0, 0, 0)
    for y in range(H):
        px[0, y] = px[W - 1, y] = (0, 0, 0, 0)
    for x in range(46, 76):
        px[x, 0] = (0, 0, 0, 255)          # horizontal stretch
    for y in range(46, 76):
        px[0, y] = (0, 0, 0, 255)          # vertical stretch
    for x in range(1, W - 1):
        px[x, H - 1] = (0, 0, 0, 255)      # content width
    for y in range(1, H - 1):
        px[W - 1, y] = (0, 0, 0, 255)      # content height

    out = os.path.join(os.path.dirname(__file__), "..", "app", "src",
                       "main", "res", "drawable-nodpi", "widget_frame.9.png")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    img.save(out)
    print("wrote", os.path.normpath(out), img.size)


if __name__ == "__main__":
    main()
