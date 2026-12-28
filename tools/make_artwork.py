#!/usr/bin/env python3
"""Generate launcher mipmaps + splash from Vern's chosen MixxDeck artwork.
Icon: 7B puzzle M on vinyl. Splash: 9B groove M."""
from PIL import Image, ImageDraw
import os
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
ICON = os.path.join(ROOT, "icon-options/media-generation-mixxdeck-icon-7b-0-60032d55-d1af-4526-9e83-c97600cfca97.webp")
SPLASH = os.path.join(ROOT, "icon-options/media-generation-mixxdeck-icon-9b-0-a5546d96-8bb6-4c58-85a9-fbe5ad1a6dcd.webp")

icon = Image.open(ICON).convert("RGB")
densities = {"mdpi":48,"hdpi":72,"xhdpi":96,"xxhdpi":144,"xxxhdpi":192}
for d,size in densities.items():
    out = os.path.join(RES, f"mipmap-{d}"); os.makedirs(out, exist_ok=True)
    img = icon.resize((size,size), Image.LANCZOS)
    img.save(os.path.join(out,"ic_launcher.png"), optimize=True)
    # round variant: circular mask, transparent corners
    rgba = img.convert("RGBA")
    mask = Image.new("L",(size*4,size*4),0)
    ImageDraw.Draw(mask).ellipse((0,0,size*4,size*4), fill=255)
    rgba.putalpha(mask.resize((size,size), Image.LANCZOS))
    rgba.save(os.path.join(out,"ic_launcher_round.png"), optimize=True)

# Adaptive-icon foreground: artwork at 72% on transparent 432px canvas
# (108dp @ xxxhdpi), keeping the vinyl circle inside the safe zone.
fg_dir = os.path.join(RES,"drawable-nodpi"); os.makedirs(fg_dir, exist_ok=True)
canvas = Image.new("RGBA",(432,432),(0,0,0,0))
art = icon.resize((312,312), Image.LANCZOS).convert("RGBA")
# circular mask so square corners don't show against the background layer
mask = Image.new("L",(1248,1248),0)
ImageDraw.Draw(mask).ellipse((0,0,1248,1248), fill=255)
art.putalpha(mask.resize((312,312), Image.LANCZOS))
canvas.paste(art,(60,60),art)
canvas.save(os.path.join(fg_dir,"ic_launcher_foreground.png"), optimize=True)

# Splash: crop white rounded corners off 9B, resize to 1024
splash = Image.open(SPLASH).convert("RGB")
w,h = splash.size; inset = int(w*0.08)
splash = splash.crop((inset,inset,w-inset,h-inset)).resize((1024,1024), Image.LANCZOS)
splash.save(os.path.join(fg_dir,"splash.jpg"), quality=88, optimize=True)
print("artwork resources written")
