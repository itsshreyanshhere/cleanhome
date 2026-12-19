#!/usr/bin/env python3
"""
Prepare photos for CleanHome's backdrop.

  python3 tools/backdrops/prepare.py <input-folder> <output-folder> [--report report.json]

For every photo in <input-folder> (JPEG/PNG; HEIC is converted first with macOS `sips`):
  1. Apply the camera's rotation flag, so portrait/rotated shots come out upright.
  2. Optional retouch from manifest.json in the input folder (e.g. lens-flare dots).
  3. Crop to 16:9. The window slides to where the detail is (edges/texture), so a 4:3 sunset
     drops empty sky rather than the sun and town. manifest.json can pin the crop instead.
  4. Resize to 3840x2160 (4K).
  5. Convert colour from Display P3 (iPhone) to sRGB, then save as JPEG with ALL metadata
     removed (GPS location, camera, date).
Then it measures brightness behind the clock and behind the rows, so CleanHome can pick how
strong the dark legibility vignette needs to be for that photo.

manifest.json (optional), keyed by file name:
  { "07.jpg": { "crop_y": 0.8,                       # 0 = keep top, 1 = keep bottom (4:3 photos)
                "crop_x": 0.5,                       # same, for photos wider than 16:9
                "retouch": [[x, y, rx, ry], ...] } } # ellipses to heal, in original pixels
"""
import io
import json
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageCms, ImageFilter, ImageOps

TARGET_W, TARGET_H = 3840, 2160
ASPECT = TARGET_W / TARGET_H
EXTS = {".jpg", ".jpeg", ".png", ".heic", ".heif"}


def load(path: Path) -> Image.Image:
    if path.suffix.lower() in {".heic", ".heif"}:
        tmp = Path(tempfile.mkdtemp()) / (path.stem + ".jpg")
        subprocess.run(["sips", "-s", "format", "jpeg", str(path), "--out", str(tmp)], check=True, capture_output=True)
        path = tmp
    img = Image.open(path)
    img = ImageOps.exif_transpose(img)  # step 1: honour rotation
    icc = img.info.get("icc_profile")
    img = img.convert("RGB")
    if icc:  # iPhone photos are Display P3: convert to sRGB, which is what the TV assumes for untagged JPEGs
        src = ImageCms.ImageCmsProfile(io.BytesIO(icc))
        img = ImageCms.profileToProfile(img, src, ImageCms.createProfile("sRGB"),
                                        renderingIntent=ImageCms.Intent.PERCEPTUAL, outputMode="RGB")
    return img


def gaussian(ch: np.ndarray, sigma: float) -> np.ndarray:
    r = int(sigma * 3)
    k = np.exp(-0.5 * (np.arange(-r, r + 1) / sigma) ** 2); k /= k.sum()
    pad = np.pad(ch, r, mode="edge")
    tmp = np.apply_along_axis(lambda v: np.convolve(v, k, "valid"), 1, pad)
    return np.apply_along_axis(lambda v: np.convolve(v, k, "valid"), 0, tmp)


def heal(img: Image.Image, ellipses) -> Image.Image:
    """Fill each ellipse from its surroundings (normalized Gaussian fill). Meant for smooth sky."""
    a = np.asarray(img).astype(np.float32)
    for cx, cy, rx, ry in ellipses:
        pad = int(max(rx, ry) * 2.5)
        x0, y0 = max(0, cx - rx - pad), max(0, cy - ry - pad)
        x1, y1 = min(a.shape[1], cx + rx + pad), min(a.shape[0], cy + ry + pad)
        patch = a[y0:y1, x0:x1]
        yy, xx = np.mgrid[y0:y1, x0:x1]
        d = ((xx - cx) / rx) ** 2 + ((yy - cy) / ry) ** 2
        hole = d <= 1.0
        known = (~hole).astype(np.float32)
        sigma = max(rx, ry) * 0.9
        blur = lambda ch: gaussian(ch, sigma)
        wsum = blur(known)
        filled = np.stack([blur(patch[..., c] * known) for c in range(3)], -1) / np.maximum(wsum[..., None], 1e-3)
        # feathered blend: fully filled inside, fading out over a thin ring
        alpha = np.clip((1.25 - d) / 0.25, 0, 1)[..., None]
        noise = np.random.default_rng(0).normal(0, 1.2, filled.shape)  # keep sensor grain
        a[y0:y1, x0:x1] = patch * (1 - alpha) + (filled + noise) * alpha
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))


def crop_16x9(img: Image.Image, pin_x=None, pin_y=None):
    w, h = img.size
    if abs(w / h - ASPECT) < 0.002:
        cw, ch = w, min(h, round(w / ASPECT))
        box = (0, (h - ch) // 2, cw, (h - ch) // 2 + ch)
        return img.crop(box), box, "already 16:9"
    small = img.convert("L").resize((400, max(1, round(400 * h / w))))
    e = np.asarray(small.filter(ImageFilter.FIND_EDGES), dtype=np.float32)
    if w / h < ASPECT:  # too tall: slide a window vertically
        ch = round(w / ASPECT)
        rows = e.sum(axis=1)
        win = round(ch * small.size[1] / h)
        if pin_y is not None:
            top = round((h - ch) * pin_y); how = f"pinned (crop_y={pin_y})"
        else:
            sums = np.convolve(rows, np.ones(win), "valid")
            top = round(int(np.argmax(sums)) * h / small.size[1]); how = "auto (most detail)"
        top = max(0, min(h - ch, top))
        box = (0, top, w, top + ch)
    else:  # too wide: slide horizontally
        cw = round(h * ASPECT)
        cols = e.sum(axis=0)
        win = round(cw * small.size[0] / w)
        if pin_x is not None:
            left = round((w - cw) * pin_x); how = f"pinned (crop_x={pin_x})"
        else:
            sums = np.convolve(cols, np.ones(win), "valid")
            left = round(int(np.argmax(sums)) * w / small.size[0]); how = "auto (most detail)"
        left = max(0, min(w - cw, left))
        box = (left, 0, left + cw, h)
    return img.crop(box), box, how


def luminance(img: Image.Image, box) -> float:
    """Mean relative luminance (0..1) of a region given as fractions (x0, y0, x1, y1)."""
    w, h = img.size
    region = img.crop((int(box[0] * w), int(box[1] * h), int(box[2] * w), int(box[3] * h))).resize((64, 36))
    a = np.asarray(region, dtype=np.float32) / 255.0
    lin = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return float((lin @ np.array([0.2126, 0.7152, 0.0722])).mean())


def scrim_for(lum: float) -> float:
    """Darkening (0..1) needed for white text: brighter regions get a stronger vignette."""
    return round(float(np.clip(0.18 + lum * 0.9, 0.2, 0.62)), 2)


def glass_tint(lum: float) -> float:
    """Dark tint (0..1) mixed into the glass so pale text stays readable over bright photos."""
    return round(float(np.clip((lum - 0.10) * 1.4, 0.0, 0.42)), 2)


def process(src: Path, out_dir: Path, manifest: dict) -> dict:
    opts = manifest.get(src.name, {})
    img = load(src)
    orig_size = img.size
    if opts.get("retouch"):
        img = heal(img, opts["retouch"])
    cropped, box, how = crop_16x9(img, opts.get("crop_x"), opts.get("crop_y"))
    scale = TARGET_W / cropped.size[0]
    final = cropped.resize((TARGET_W, TARGET_H), Image.LANCZOS)
    out = out_dir / (src.stem + ".jpg")
    final.save(out, "JPEG", quality=90, optimize=True, progressive=True)  # no exif= -> no metadata
    clock_lum = luminance(final, (0.0, 0.0, 0.38, 0.28))
    rows_lum = luminance(final, (0.0, 0.30, 1.0, 1.0))
    return {
        "file": out.name, "source_size": orig_size, "crop_box": box, "crop": how,
        "scale": round(scale, 2), "upscaled": scale > 1.0, "retouched": len(opts.get("retouch", [])),
        "clock_luminance": round(clock_lum, 3), "rows_luminance": round(rows_lum, 3),
        "scrim_clock": scrim_for(clock_lum), "scrim_rows": scrim_for(rows_lum),
        "glass_tint": glass_tint(max(clock_lum, rows_lum)),
        "bytes": out.stat().st_size,
    }


def main():
    if len(sys.argv) < 3:
        print(__doc__); sys.exit(2)
    src_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
    out_dir.mkdir(parents=True, exist_ok=True)
    mf = src_dir / "manifest.json"
    manifest = json.loads(mf.read_text()) if mf.exists() else {}
    sources = [p for p in sorted(src_dir.iterdir()) if p.suffix.lower() in EXTS and not p.name.startswith(".")]
    report = [process(p, out_dir, manifest) for p in sources]
    # Photos removed from the source folder are removed from the output too, so the TV mirrors the folder.
    keep = {p.stem + ".jpg" for p in sources}
    for stale in out_dir.glob("*.jpg"):
        if stale.name not in keep:
            stale.unlink()
            print(f"{stale.name}: removed (no longer in {src_dir})")
    for r in report:
        print(f"{r['file']}: {r['source_size'][0]}x{r['source_size'][1]} -> 3840x2160, crop {r['crop']}, "
              f"x{r['scale']}{' (upscaled)' if r['upscaled'] else ''}, retouch {r['retouched']}, "
              f"vignette clock {r['scrim_clock']} rows {r['scrim_rows']}, glass tint {r['glass_tint']}, {r['bytes'] // 1024} KB")
    if "--report" in sys.argv:
        Path(sys.argv[sys.argv.index("--report") + 1]).write_text(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
