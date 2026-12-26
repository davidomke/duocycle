#!/usr/bin/env python3
"""Labeled preview mock: DuoCycle v0.3.28 favorite tiers.
Cycle card with Gold/Silver/Everything-else timers + star cycle.
Not a screenshot. Usage: make_tiers_preview.py <stamp>"""
import os, sys
from PIL import Image, ImageDraw, ImageFont
OUT = os.path.expanduser("~/workspace/your_files")
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
stamp = sys.argv[1] if len(sys.argv) > 1 else "preview"
W, H = 900, 1250
img = Image.new("RGB", (W, H), (16, 14, 34)); d = ImageDraw.Draw(img)
def f(p, s): return ImageFont.truetype(p, s)
TEXT=(245,246,252); MUTED=(150,155,185); GOLD=(255,201,77); SILVER=(192,200,216)
d.text((W//2, 42), "Favorite tiers (v0.3.28)", font=f(BOLD,40), fill=TEXT, anchor="ma")
d.text((W//2, 98), "preview mock — not a screenshot", font=f(REG,26), fill=MUTED, anchor="ma")

# star cycle row
states=[("☆",TEXT,"none"),("★",SILVER,"silver"),("★",GOLD,"gold"),("☆",TEXT,"none")]
x=150
for i,(star,col,label) in enumerate(states):
    cx=x+i*200
    d.rounded_rectangle([cx-70,150,cx+70,300],24,fill=(32,28,56),outline=(90,80,140),width=3)
    d.text((cx,175),star,font=f(BOLD,72),fill=col,anchor="ma")
    d.text((cx,258),label,font=f(BOLD,28),fill=col,anchor="ma")
    if i<3:
        d.text((cx+100,205),"›",font=f(BOLD,48),fill=MUTED,anchor="ma")
d.text((W//2,322),"tap the star: none → silver → gold → none",font=f(REG,27),fill=MUTED,anchor="ma")

def card(y,title,sub,chips,sel,accent):
    d.rounded_rectangle([60,y,840,y+190],28,fill=(26,22,46),outline=(90,80,140),width=3)
    d.text((95,y+24),title,font=f(BOLD,34),fill=accent)
    d.text((95,y+70),sub,font=f(REG,25),fill=MUTED)
    cx=95
    for c in chips:
        w=118
        fill=(0,110,115) if c==sel else (20,17,38)
        d.rounded_rectangle([cx,y+115,cx+w,y+168],26,fill=fill,outline=(110,95,170),width=2)
        d.text((cx+w//2,y+128),c,font=f(BOLD,25),fill=TEXT,anchor="ma")
        cx+=w+16

card(380,"★ Gold stay","Most beloved: gold stars + priority names",
     ["5 min","15 min","30 min","60 min","120 min"],"60 min",GOLD)
card(600,"★ Silver stay","Secondary favorites: silver stars",
     ["5 min","15 min","30 min","60 min","120 min"],"30 min",SILVER)
card(820,"Everything else","The rest of the folder — an occasional surprise",
     ["1 min","5 min","15 min","30 min","60 min"],"15 min",TEXT)

d.rounded_rectangle([60,1045,840,1185],28,fill=(26,22,46),outline=(90,80,140),width=3)
d.text((95,1068),"★ Favorites boost",font=f(BOLD,32),fill=TEXT)
d.text((95,1115),"Boost turns favor gold 3-to-1 over silver.",font=f(REG,27),fill=MUTED)
img.save(os.path.join(OUT,f"DuoCycle-tiers-preview-{stamp}.jpg"),quality=90)
print("wrote",stamp)
