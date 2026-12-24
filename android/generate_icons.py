#!/usr/bin/env python3
"""Generate distinct launcher icons for the four MANN Food role apps."""
from pathlib import Path
from PIL import Image, ImageDraw
import math

ROOT = Path(__file__).resolve().parent
S = 1024  # supersampled canvas, downscaled to 512 and mipmap sizes

def canvas(color):
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([24, 24, S-24, S-24], radius=210, fill=color)
    return img, d

def scooter(d, body=(255,255,255,255), accent=(255,138,0,255)):
    # delivery box
    d.rounded_rectangle([150, 250, 430, 520], radius=55, fill=accent)
    d.ellipse([235, 330, 345, 390], fill=(255,255,255,255))
    d.rectangle([225, 385, 355, 410], fill=(255,255,255,255))
    # scooter body
    d.line([(390, 500), (520, 650), (690, 650)], fill=body, width=72, joint="curve")
    d.line([(690, 650), (760, 430)], fill=body, width=64, joint="curve")
    d.line([(735, 430), (835, 405)], fill=body, width=48)
    d.rounded_rectangle([455, 555, 700, 635], radius=40, fill=body)
    # wheels
    for cx in (330, 735):
        d.ellipse([cx-105, 625, cx+105, 835], fill=(20,35,30,255))
        d.ellipse([cx-48, 682, cx+48, 778], fill=(255,255,255,255))
    # speed lines
    for y, x2 in [(585, 210), (665, 165)]:
        d.line([(70, y), (x2, y)], fill=(255,255,255,210), width=34)

def cloche(d):
    white=(255,255,255,255)
    d.ellipse([470, 205, 555, 290], fill=white)
    d.pieslice([175, 255, 850, 760], start=180, end=360, fill=white)
    d.rounded_rectangle([140, 610, 885, 690], radius=40, fill=white)
    d.rounded_rectangle([250, 735, 775, 790], radius=28, fill=(255,220,180,255))
    # steam
    for x in (365, 512, 660):
        pts=[]
        for i in range(41):
            t=i/40
            pts.append((x+42*math.sin(t*math.pi*2), 205-105*t))
        d.line(pts, fill=(255,255,255,220), width=30, joint="curve")

def driver(d):
    # helmet
    d.pieslice([250, 165, 775, 690], start=180, end=360, fill=(255,255,255,255))
    d.rounded_rectangle([235, 420, 790, 505], radius=42, fill=(255,193,7,255))
    d.rounded_rectangle([500, 300, 735, 430], radius=55, fill=(13,71,161,255))
    # delivery box below
    d.rounded_rectangle([285, 575, 740, 855], radius=60, fill=(255,138,0,255))
    d.ellipse([445, 645, 580, 720], fill=(255,255,255,255))
    d.rectangle([435, 712, 590, 742], fill=(255,255,255,255))

def admin(d):
    white=(255,255,255,255); cyan=(45,212,191,255)
    # dashboard panel
    d.rounded_rectangle([170, 210, 855, 815], radius=70, outline=white, width=46)
    d.line([(170, 345), (855, 345)], fill=white, width=38)
    for x in (265, 360, 455):
        d.ellipse([x-28, 250, x+28, 306], fill=cyan)
    # bars
    for x, h in [(300, 180), (470, 285), (640, 225)]:
        d.rounded_rectangle([x, 720-h, x+95, 720], radius=28, fill=cyan)
    # gear badge
    cx, cy, r = 735, 735, 105
    for a in range(0, 360, 45):
        x1=cx+(r-18)*math.cos(math.radians(a)); y1=cy+(r-18)*math.sin(math.radians(a))
        x2=cx+(r+38)*math.cos(math.radians(a)); y2=cy+(r+38)*math.sin(math.radians(a))
        d.line([(x1,y1),(x2,y2)], fill=(255,193,7,255), width=48)
    d.ellipse([cx-r, cy-r, cx+r, cy+r], fill=(255,193,7,255))
    d.ellipse([cx-42, cy-42, cx+42, cy+42], fill=(15,23,42,255))

ICONS = {
    "customer": ((11,122,67,255), lambda d: scooter(d)),
    "restaurant": ((216,67,21,255), cloche),
    "driver": ((13,71,161,255), driver),
    "admin": ((15,23,42,255), admin),
}
SIZES = {"mdpi":48, "hdpi":72, "xhdpi":96, "xxhdpi":144, "xxxhdpi":192}

def main():
    out = ROOT / "assets" / "icons"
    out.mkdir(parents=True, exist_ok=True)
    for name, (bg, draw_fn) in ICONS.items():
        img, d = canvas(bg)
        draw_fn(d)
        img.resize((512,512), Image.LANCZOS).save(out / f"{name}-512.png")
        for density, size in SIZES.items():
            folder = ROOT / "flavors" / name / "res" / f"mipmap-{density}"
            folder.mkdir(parents=True, exist_ok=True)
            img.resize((size,size), Image.LANCZOS).save(folder / "ic_launcher.png")
    print("icons generated:", ", ".join(ICONS))

if __name__ == "__main__":
    main()
