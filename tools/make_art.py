# Generates the TV banner and launcher icons for CleanHome. Run: python3 tools/make_art.py
import os
from PIL import Image, ImageDraw, ImageFont
ROOT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
BG = (18, 20, 23); ACCENT = (138, 180, 248); FG = (232, 234, 237)

def house(d, cx, cy, s):
    # roof
    d.polygon([(cx - s, cy - s * 0.05), (cx, cy - s * 0.95), (cx + s, cy - s * 0.05)], fill=ACCENT)
    # body
    d.rounded_rectangle([cx - s * 0.72, cy - s * 0.15, cx + s * 0.72, cy + s * 0.8], radius=s * 0.08, fill=FG)
    # door
    d.rounded_rectangle([cx - s * 0.18, cy + s * 0.25, cx + s * 0.18, cy + s * 0.8], radius=s * 0.05, fill=BG)

def font(size):
    for p in ["/System/Library/Fonts/Supplemental/Arial Bold.ttf", "/System/Library/Fonts/Helvetica.ttc"]:
        if os.path.exists(p):
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()

def banner(path, w=320, h=180):
    img = Image.new("RGB", (w, h), BG); d = ImageDraw.Draw(img)
    house(d, w * 0.2, h * 0.52, h * 0.22)
    f = font(int(h * 0.2))
    d.text((w * 0.34, h * 0.5), "CleanHome", fill=FG, font=f, anchor="lm")
    os.makedirs(os.path.dirname(path), exist_ok=True); img.save(path)

def icon(path, size):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0)); d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=size * 0.22, fill=BG)
    house(d, size / 2, size * 0.53, size * 0.3)
    os.makedirs(os.path.dirname(path), exist_ok=True); img.save(path)

banner(os.path.join(ROOT, "drawable-xhdpi", "banner.png"))
icon(os.path.join(ROOT, "mipmap-xhdpi", "ic_launcher.png"), 96)
icon(os.path.join(ROOT, "mipmap-xxxhdpi", "ic_launcher.png"), 192)
print("ok")
