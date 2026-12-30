#!/usr/bin/env python3
"""Labeled preview mock: DuoCycle v0.3.31 pair-name matching.
Not a screenshot. Usage: make_pair_names_preview.py <stamp>"""
import os, sys
from PIL import Image, ImageDraw, ImageFont
OUT = os.path.expanduser("~/workspace/your_files")
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
stamp = sys.argv[1] if len(sys.argv) > 1 else "preview"
W, H = 1000, 1080
img = Image.new("RGB", (W, H), (16, 14, 34)); d = ImageDraw.Draw(img)
def f(p, s): return ImageFont.truetype(p, s)
TEXT=(245,246,252); MUTED=(150,155,185); TEAL=(0,200,195); PURPLE=(124,77,255)
d.text((W//2, 42), "Pair names (v0.3.31)", font=f(BOLD,38), fill=TEXT, anchor="ma")
d.text((W//2, 98), "preview mock — not a screenshot", font=f(REG,26), fill=MUTED, anchor="ma")
d.rounded_rectangle([50,150,950,1010],28,fill=(26,22,46),outline=(90,80,140),width=3)
d.text((85,178),"NOW PAIRS UP",font=f(BOLD,28),fill=TEAL)
rows=[
 ("0028_01_Top_Pixar_…_Jessie.jpg","top screen"),
 ("0028_02_Bottom_Pixar_…_Buzz.jpg","bottom screen"),
 ("0193_01_Top_Disney_…_Hulkbuster.jpg","top screen"),
 ("0193_02_Bottom_Disney_…_Hulk.jpg","bottom screen"),
]
y=245
for name,role in rows:
    d.text((85,y),name,font=f(MONO,25),fill=TEXT)
    d.text((85,y+38),"→ "+role,font=f(REG,24),fill=TEAL)
    y+=105
d.text((85,y+10),"The 01/02 before Top/Bottom and the different",font=f(REG,26),fill=MUTED)
d.text((85,y+50),"character name after it no longer split the pair.",font=f(REG,26),fill=MUTED)
d.text((85,y+110),"-top / -bottom packs unchanged; laptop/desktop",font=f(REG,26),fill=MUTED)
d.text((85,y+150),"still don't count. Tap Rescan after installing.",font=f(REG,26),fill=MUTED)
img.save(os.path.join(OUT,f"DuoCycle-pair-names-preview-{stamp}.jpg"),quality=90)
print("wrote",stamp)
