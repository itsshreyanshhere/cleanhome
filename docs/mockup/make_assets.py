# Placeholder art for the UI mockup only (not shipped). The real backdrop will be the user's photos.
import random, math
from PIL import Image, ImageDraw, ImageFilter, ImageFont
random.seed(7)
W, H = 3840, 2160

def lerp(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))

def grad(w, h, stops):
    img = Image.new("RGB", (w, h)); d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / (h - 1)
        for i in range(len(stops) - 1):
            (p0, c0), (p1, c1) = stops[i], stops[i + 1]
            if p0 <= t <= p1:
                d.line([(0, y), (w, y)], fill=lerp(c0, c1, (t - p0) / (p1 - p0))); break
    return img

def ridge(w, base, amp, rough, seed):
    rnd = random.Random(seed); pts = []; y = base; v = 0
    for x in range(0, w + 40, 40):
        v = v * 0.85 + rnd.uniform(-rough, rough); y = max(base - amp, min(base + amp * 0.4, y + v))
        pts.append((x, y))
    return pts

# Dusk sky over mountains and a lake
sky = grad(W, H, [(0, (18, 30, 72)), (0.35, (70, 70, 130)), (0.55, (232, 136, 92)), (0.62, (250, 190, 120)), (1, (40, 40, 70))])
glow = Image.new("L", (W, H), 0); ImageDraw.Draw(glow).ellipse([W*0.55, H*0.40, W*0.75, H*0.68], fill=255)
glow = glow.filter(ImageFilter.GaussianBlur(220))
sky = Image.composite(Image.new("RGB", (W, H), (255, 214, 150)), sky, glow.point(lambda p: int(p * 0.8)))
d = ImageDraw.Draw(sky)
layers = [((92, 70, 110), H*0.52, 260, 22, 1), ((64, 48, 92), H*0.57, 220, 26, 2), ((40, 32, 66), H*0.61, 180, 30, 3), ((22, 20, 42), H*0.64, 120, 18, 4)]
horizon = int(H * 0.66)
for col, base, amp, rough, seed in layers:
    pts = ridge(W, base, amp, rough, seed)
    d.polygon(pts + [(W, horizon), (0, horizon)], fill=col)
# water: mirrored, darkened, blurred
top = sky.crop((0, 0, W, horizon)).transpose(Image.FLIP_TOP_BOTTOM).resize((W, H - horizon))
top = top.filter(ImageFilter.GaussianBlur(14)).point(lambda p: int(p * 0.62))
sky.paste(top, (0, horizon))
dd = ImageDraw.Draw(sky)
for i in range(260):
    y = horizon + random.randint(10, H - horizon - 10); x = random.randint(0, W); l = random.randint(80, 600)
    dd.line([(x, y), (x + l, y)], fill=(255, 210, 160) if abs(x - W*0.65) < 500 else (120, 110, 150), width=2)
noise = Image.effect_noise((W, H), 18).convert("RGB")
sky = Image.blend(sky, noise, 0.04).filter(ImageFilter.GaussianBlur(1.2))
sky.save("assets/backdrop.jpg", quality=90)
# Pre-blurred copy, as the app will produce for the glass panes
sky.resize((W // 8, H // 8)).filter(ImageFilter.GaussianBlur(12)).resize((W, H), Image.BICUBIC).save("assets/backdrop_blur.jpg", quality=88)

# Fictional posters
font = lambda s: ImageFont.truetype("/System/Library/Fonts/Supplemental/Arial Bold.ttf", s)
posters = [("monsoon", "MONSOON CITY", (20, 60, 90), (220, 120, 60)), ("orbit", "ORBIT", (8, 10, 30), (90, 60, 200)),
           ("spice", "The Spice Road", (90, 30, 10), (240, 180, 70)), ("deep", "DEEP BLUE", (0, 40, 80), (0, 170, 200)),
           ("hills", "Hill Station", (20, 70, 40), (190, 220, 140))]
for name, title, a, b in posters:
    w, h = 1280, 720
    img = grad(w, h, [(0, a), (1, b)]); dr = ImageDraw.Draw(img)
    rnd = random.Random(name)
    for _ in range(14):
        r = rnd.randint(40, 260); x = rnd.randint(0, w); y = rnd.randint(0, h)
        dr.ellipse([x - r, y - r, x + r, y + r], outline=tuple(min(255, c + 40) for c in b), width=3)
    img = img.filter(ImageFilter.GaussianBlur(2)); dr = ImageDraw.Draw(img)
    shade = Image.new("L", (w, h), 0); ImageDraw.Draw(shade).rectangle([0, h * 0.55, w, h], fill=170)
    img = Image.composite(Image.new("RGB", (w, h), (0, 0, 0)), img, shade.filter(ImageFilter.GaussianBlur(80)))
    dr = ImageDraw.Draw(img); dr.text((60, h - 70), title, fill=(255, 255, 255), font=font(88), anchor="ls")
    img.save(f"assets/{name}.jpg", quality=88)
print("ok")
