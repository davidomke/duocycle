#!/usr/bin/env python3
"""Labeled preview mock: DuoCycle v0.3.29 tier counts in Cycle card.
Not a screenshot. Usage: make_tier_counts_preview.py <stamp>"""
import os, sys
from PIL import Image, ImageDraw, ImageFont
OUT = os.path.expanduser("~/workspace/your_files")
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
stamp = sys.argv[1] if len(sys.argv) > 1 else "preview"
W, H = 900, 1080
img = Image.new("RGB", (W, H), (16, 14, 34)); d = ImageDraw.Draw(img)
def f(p, s): return ImageFont.truetype(p, s)
TEXT=(245,246,252); MUTED=(150,155,185); GOLD=(255,201,77); SILVER=(192,200,216)
d.text((W//2, 42), "Tier counts (v0.3.29)", font=f(BOLD,40), fill=TEXT, anchor="ma")
d.text((W//2, 98), "preview mock — not a screenshot", font=f(REG,26), fill=MUTED, anchor="ma")
d.rounded_rectangle([60,150,840,1000],28,fill=(26,22,46),outline=(90,80,140),width=3)
d.text((95,178),"CYCLE",font=f(BOLD,28),fill=(0,200,195))
def section(y,title,sub,chips,sel,accent):
    d.text((95,y),title,font=f(BOLD,34),fill=accent)
    d.text((95,y+48),sub,font=f(REG,24),fill=MUTED)
    cx=95
    for c in chips:
        w=118
        fill=(0,110,115) if c==sel else (20,17,38)
        d.rounded_rectangle([cx,y+92,cx+w,y+145],26,fill=fill,outline=(110,95,170),width=2)
        d.text((cx+w//2,y+105),c,font=f(BOLD,24),fill=TEXT,anchor="ma")
        cx+=w+16
section(240,"★ Gold stay — 12 pictures","Most beloved: 5 gold stars + 7 priority-name pictures",
        ["5 min","15 min","30 min","60 min","120 min"],"30 min",GOLD)
section(470,"★ Silver stay — 48 pictures","Secondary favorites: silver stars",
        ["5 min","15 min","30 min","60 min","120 min"],"15 min",SILVER)
section(700,"Everything else — 2572 pictures","The rest of the folder — an occasional surprise",
        ["1 min","5 min","15 min","30 min","60 min"],"1 min",TEXT)
d.text((95,930),"Counts update live as you star, rescan, or exclude.",font=f(REG,25),fill=MUTED)
img.save(os.path.join(OUT,f"DuoCycle-tier-counts-preview-{stamp}.jpg"),quality=90)
print("wrote",stamp)
