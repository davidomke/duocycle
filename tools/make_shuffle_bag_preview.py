#!/usr/bin/env python3
"""Labeled preview mock: DuoCycle v0.3.30 shuffle without repeats.
Not a screenshot. Usage: make_shuffle_bag_preview.py <stamp>"""
import os, sys
from PIL import Image, ImageDraw, ImageFont
OUT = os.path.expanduser("~/workspace/your_files")
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
stamp = sys.argv[1] if len(sys.argv) > 1 else "preview"
W, H = 900, 1080
img = Image.new("RGB", (W, H), (16, 14, 34)); d = ImageDraw.Draw(img)
def f(p, s): return ImageFont.truetype(p, s)
TEXT=(245,246,252); MUTED=(150,155,185); TEAL=(0,200,195); PURPLE=(124,77,255)
d.text((W//2, 42), "Shuffle without repeats (v0.3.30)", font=f(BOLD,38), fill=TEXT, anchor="ma")
d.text((W//2, 98), "preview mock — not a screenshot", font=f(REG,26), fill=MUTED, anchor="ma")
d.rounded_rectangle([60,150,840,1000],28,fill=(26,22,46),outline=(90,80,140),width=3)
d.text((95,178),"CYCLE",font=f(BOLD,28),fill=TEAL)
def switch_row(y,title,sub,on):
    d.text((95,y),title,font=f(BOLD,34),fill=TEXT)
    d.text((95,y+48),sub,font=f(REG,24),fill=MUTED)
    # switch track + thumb
    x0,y0,x1,y1=680,y+6,805,y+62
    d.rounded_rectangle([x0,y0,x1,y1],28,fill=PURPLE if on else (70,64,100))
    cx = x1-30 if on else x0+30
    d.ellipse([cx-24,y0+4,cx+24,y1-4],fill=(255,255,255))
switch_row(250,"Shuffle","Random order instead of folder order",True)
switch_row(400,"Shuffle without repeats",
           "Every picture shows once before any repeats",True)
d.text((95,492),"•  bag: 2,431 of 2,632 left",font=f(REG,26),fill=TEAL)
d.text((95,600),"Favorites shown by the boost leave the bag too.",font=f(REG,25),fill=MUTED)
d.text((95,645),"Rescans slot new pictures into the remaining bag.",font=f(REG,25),fill=MUTED)
d.text((95,690),"The bag survives restarts and updates.",font=f(REG,25),fill=MUTED)
d.rounded_rectangle([95,790,805,920],22,fill=(20,17,38),outline=(110,95,170),width=2)
d.text((120,812),"Diagnostics",font=f(BOLD,26),fill=TEXT)
d.text((120,855),"Shuffle: ON; without repeats: ON;",font=f(REG,24),fill=MUTED)
d.text((120,888),"bag 2431 of 2632 remaining",font=f(REG,24),fill=MUTED)
img.save(os.path.join(OUT,f"DuoCycle-shuffle-bag-preview-{stamp}.jpg"),quality=90)
print("wrote",stamp)
