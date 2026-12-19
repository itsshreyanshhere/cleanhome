#!/usr/bin/env python3
"""Visual explanation of what prepare.py did: a step-by-step sheet for one photo and a contact sheet."""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(sys.argv[1] if len(sys.argv) > 1 else "backdrops")
ORIG, PROC, OUT = ROOT / "originals", ROOT / "processed", ROOT / "preview"
OUT.mkdir(exist_ok=True)
report = {r["file"]: r for r in json.loads((ROOT / "report.json").read_text())}
manifest = json.loads((ORIG / "manifest.json").read_text()) if (ORIG / "manifest.json").exists() else {}
FONT = str(Path.home() / "Library/Fonts/Inter-VariableFont_opsz,wght.ttf")
f = lambda s, w=500: (lambda ft: (ft.set_variation_by_axes([14, w]) if hasattr(ft, "set_variation_by_axes") else None, ft)[1])(ImageFont.truetype(FONT, s))
BG, FG, DIM, ACC = (18, 20, 24), (236, 238, 242), (150, 156, 166), (255, 200, 80)


def vignette(img: Image.Image, clock: float, rows: float) -> Image.Image:
    """The same legibility vignette CleanHome draws: dark top-left (clock) and bottom (rows)."""
    w, h = img.size
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    rad = np.clip(1 - np.sqrt(((xx - 0.08 * w) / (0.70 * w)) ** 2 + ((yy - 0.06 * h) / (0.55 * h)) ** 2), 0, 1)
    lin = np.interp(yy / h, [0, 0.3, 0.7, 1.0], [0.1, 0, 0.6, 1.0])
    a = np.clip(rad * clock * 1.3 + lin * rows, 0, 0.85)[..., None]
    return Image.fromarray((np.asarray(img, np.float32) * (1 - a)).astype(np.uint8))


def glass_source(img: Image.Image) -> Image.Image:
    w, h = img.size
    return img.resize((w // 8, h // 8)).filter(ImageFilter.GaussianBlur(10)).resize((w, h), Image.BICUBIC)


def label(d, xy, title, sub=None):
    d.text(xy, title, font=f(30, 650), fill=FG)
    if sub: d.text((xy[0], xy[1] + 40), sub, font=f(22, 400), fill=DIM)


def original_with_crop(name: str, width: int) -> Image.Image:
    r = report[name]; o = Image.open(ORIG / name).convert("RGB")
    s = width / o.size[0]; t = o.resize((width, round(o.size[1] * s)))
    a = np.asarray(t, np.float32); x0, y0, x1, y1 = [round(v * s) for v in r["crop_box"]]
    mask = np.ones(a.shape[:2], bool); mask[y0:y1, x0:x1] = False
    a[mask] *= 0.35
    t = Image.fromarray(a.astype(np.uint8)); d = ImageDraw.Draw(t)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=ACC, width=4)
    for cx, cy, rx, ry in manifest.get(name, {}).get("retouch", []):
        d.ellipse([(cx - rx) * s - 10, (cy - ry) * s - 10, (cx + rx) * s + 10, (cy + ry) * s + 10], outline=(255, 90, 90), width=4)
    return t


def steps(name: str):
    r = report[name]; W = 1100; GAP = 60; PAD = 70
    final = Image.open(PROC / name).convert("RGB")
    o = Image.open(ORIG / name).convert("RGB")
    panels = []
    p1 = original_with_crop(name, W)
    panels.append((p1, "1  Original from iPhone", f"{o.size[0]}×{o.size[1]} ({o.size[0]/o.size[1]:.2f}:1). Yellow box = 16:9 crop ({r['crop']}); dimmed part is dropped."))
    rt = manifest.get(name, {}).get("retouch", [])
    if rt:
        cx, cy, rx, ry = rt[0]; s = r["scale"]; bx, by, bx1, by1 = r["crop_box"]
        R = int(min(max(rx, ry) * 1.6, cx - bx, cy - by, bx1 - cx, by1 - cy))  # stay inside the crop
        before = o.crop((cx - R, cy - R, cx + R, cy + R)).resize((W // 2 - 10, W // 2 - 10))
        px, py, PR = (cx - bx) * s, (cy - by) * s, R * s
        after = final.crop((int(px - PR), int(py - PR), int(px + PR), int(py + PR))).resize((W // 2 - 10, W // 2 - 10))
        p2 = Image.new("RGB", (W, W // 2 - 10), BG); p2.paste(before, (0, 0)); p2.paste(after, (W // 2 + 10, 0))
        panels.append((p2, "2  Lens-flare dot healed", "Before (left) and after (right), filled from the surrounding sky."))
    panels.append((final.resize((W, round(W * 9 / 16))), "3  Cropped, colour-corrected, 3840×2160",
                   f"Display P3 → sRGB. Scaled ×{r['scale']}{' (upscaled from the uploaded copy)' if r['upscaled'] else ''}. All metadata removed."))
    vg = vignette(final.resize((W, round(W * 9 / 16))), r["scrim_clock"], r["scrim_rows"])
    panels.append((vg, "4  Legibility vignette (drawn by the app)",
                   f"Brightness behind clock {r['clock_luminance']}, behind rows {r['rows_luminance']} → darkening {r['scrim_clock']} / {r['scrim_rows']}."))
    panels.append((glass_source(final).resize((W, round(W * 9 / 16))), "5  Blurred copy for the glass panes",
                   "Made once per photo; each pane shows its slice of this, so scrolling costs nothing."))
    cols = 2
    row_h = [max(p.size[1] for p, _, _ in panels[i:i + cols]) for i in range(0, len(panels), cols)]
    sheet = Image.new("RGB", (PAD * 2 + cols * W + GAP, PAD + 90 + sum(h + 90 + GAP for h in row_h) + PAD - GAP), BG)
    d = ImageDraw.Draw(sheet)
    d.text((PAD, PAD - 20), f"How photo {Path(name).stem} becomes a backdrop", font=f(44, 700), fill=FG)
    for i, (p, t, s) in enumerate(panels):
        x = PAD + (i % cols) * (W + GAP); y = PAD + 90 + sum(h + 90 + GAP for h in row_h[: i // cols])
        label(d, (x, y), t, s); sheet.paste(p, (x, y + 90))
    sheet.save(OUT / f"steps-{Path(name).stem}.png")


def contact():
    names = sorted(report); W = 700; PAD = 60; GAP = 40; RH = round(W * 9 / 16)
    sheet = Image.new("RGB", (PAD * 2 + 2 * (2 * W + 20) + GAP, PAD + 80 + len(names) // 2 * (RH + 130 + GAP) + (RH + 130 if len(names) % 2 else 0)), BG)
    d = ImageDraw.Draw(sheet)
    d.text((PAD, PAD - 20), "All backdrops: original with crop (left) → final (right)", font=f(40, 700), fill=FG)
    for i, n in enumerate(names):
        r = report[n]
        x = PAD + (i % 2) * (2 * W + 20 + GAP); y = PAD + 80 + (i // 2) * (RH + 130 + GAP)
        o = original_with_crop(n, W)
        if o.size[1] > RH:  # 4:3 originals: fit height
            o = o.resize((round(o.size[0] * RH / o.size[1]), RH))
        sheet.paste(o, (x + (W - o.size[0]) // 2, y + 70))
        sheet.paste(Image.open(PROC / n).convert("RGB").resize((W, RH)), (x + W + 20, y + 70))
        notes = [r["crop"], f"×{r['scale']}"]
        if r["retouched"]: notes.append("flare healed")
        notes.append(f"vignette {r['scrim_clock']}/{r['scrim_rows']}")
        d.text((x, y + 10), n.replace(".jpg", ""), font=f(30, 700), fill=FG)
        d.text((x + 60, y + 18), " · ".join(notes), font=f(22, 400), fill=DIM)
    sheet.save(OUT / "contact-sheet.png")


if __name__ == "__main__":
    steps("07.jpg")
    contact()
    print("ok")
