#!/usr/bin/env python3
"""Preview mock for v0.3.6: Priority names field + Updates card.
Usage: make_public_preview.py STAMP OUT.jpg  (mock, not a screenshot)"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

STAMP = sys.argv[1] if len(sys.argv) > 1 else "20261222-1249"
OUT = sys.argv[2] if len(sys.argv) > 2 else "DuoCycle-public-preview.jpg"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

BG = (16, 18, 38)
CARD = (32, 28, 56)
EDGE = (74, 60, 122)
TEXT = (245, 246, 252)
MUTED = (178, 182, 205)
TEAL = (0, 190, 185)
PURPLE = (124, 77, 220)
GOLD = (255, 201, 77)

BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"


def font(path, size):
    return ImageFont.truetype(path, size)


img = Image.new("RGB", (1500, 940), BG)
d = ImageDraw.Draw(img)
d.text((48, 36), "DuoCycle v0.3.6 — public-ready preview (mock, not a screenshot)",
       font=font(BOLD, 34), fill=TEXT)
d.text((48, 86), f"Build {STAMP}  •  your priority names, generic defaults, self-update ready",
       font=font(REG, 24), fill=MUTED)

# Left: Cycle card excerpt with priority names
x, y, w = 48, 150, 760
d.rounded_rectangle([x, y, x + w, y + 560], 28, fill=CARD, outline=EDGE, width=2)
d.text((x + 36, y + 30), "CYCLE", font=font(BOLD, 22), fill=TEAL)
d.text((x + 36, y + 78), "★ Favorites boost", font=font(BOLD, 32), fill=TEXT)
for i, label in enumerate(["Off", "Every 4th", "Every 3rd", "Every 2nd"]):
    cx = x + 36 + i * 176
    sel = label == "Every 3rd"
    d.rounded_rectangle([cx, y + 140, cx + 164, y + 206], 33,
                        fill=(20, 110, 130) if sel else (26, 22, 46),
                        outline=TEAL if sel else EDGE, width=2)
    tw = d.textlength(label, font=font(BOLD, 24))
    d.text((cx + (164 - tw) / 2, y + 158), label, font=font(BOLD, 24), fill=TEXT)
d.text((x + 36, y + 232), "Favorites pool: 214 of 2,000 (★ 38, 176 by name)",
       font=font(REG, 23), fill=MUTED)
d.text((x + 36, y + 292), "Priority names", font=font(BOLD, 30), fill=TEXT)
d.text((x + 36, y + 336), "Comma-separated, one word each. Any picture with one of",
       font=font(REG, 23), fill=MUTED)
d.text((x + 36, y + 368), "these names in its filename gets priority treatment.",
       font=font(REG, 23), fill=MUTED)
d.rounded_rectangle([x + 36, y + 416, x + w - 36, y + 486], 16,
                    fill=(26, 22, 46), outline=EDGE, width=2)
d.text((x + 60, y + 434), "Alex, Sam, family", font=font(REG, 28), fill=TEXT)
d.rounded_rectangle([x + 36, y + 502, x + w - 36, y + 560 - 18], 16,
                    fill=(26, 22, 46), outline=EDGE, width=2)
label = "Save priority names"
tw = d.textlength(label, font=font(BOLD, 25))
d.text((x + (w - tw) / 2, y + 512), label, font=font(BOLD, 25), fill=TEXT)

# Right: Updates card + sample art thumb
x2, w2 = 852, 600
d.rounded_rectangle([x2, y, x2 + w2, y + 300], 28, fill=CARD, outline=EDGE, width=2)
d.text((x2 + 36, y + 30), "UPDATES", font=font(BOLD, 22), fill=TEAL)
d.text((x2 + 36, y + 78), "DuoCycle 0.3.6 (build " + STAMP + ").", font=font(REG, 24), fill=MUTED)
d.text((x2 + 36, y + 114), "Updates come from GitHub Releases;", font=font(REG, 24), fill=MUTED)
d.text((x2 + 36, y + 148), "also checks quietly once a day.", font=font(REG, 24), fill=MUTED)
d.rounded_rectangle([x2 + 36, y + 206, x2 + w2 - 36, y + 272], 16,
                    fill=(26, 22, 46), outline=EDGE, width=2)
label = "Check for updates"
tw = d.textlength(label, font=font(BOLD, 25))
d.text((x2 + (w2 - tw) / 2, y + 224), label, font=font(BOLD, 25), fill=TEXT)

sample = Image.open(os.path.join(
    ROOT, "app/src/main/assets/samples/sample-aurora-lake-top-1920x1080.jpg"))
sample = sample.resize((w2, 338))
img.paste(sample, (x2, y + 322))
d.rounded_rectangle([x2, y + 322, x2 + w2, y + 322 + 338], 24, outline=TEAL, width=3)
d.text((x2, y + 676), "Bundled samples: DuoCycle's own generated art",
       font=font(REG, 23), fill=MUTED)

d.text((48, 880), "Existing installs keep their names, countdown and folder — fresh installs start generic.",
       font=font(REG, 24), fill=MUTED)
img.save(OUT, quality=90)
print(OUT, img.size, os.path.getsize(OUT))
