#!/usr/bin/env python3
"""Generate Clip It app icons for iOS and macOS from one vector-style drawing.

    python3 scripts/icons/generate_icons.py

Writes:
  ios-clipit/ClipIt/Assets.xcassets/AppIcon.appiconset/   full iPhone + iPad + App Store set (opaque, square)
  desktop-clipit/src-tauri/icons/icon.icns                 all 10 macOS sizes, macOS icon grid (padded, rounded)

Needs Pillow (pip install pillow) and macOS iconutil.
"""
import json
import shutil
import subprocess
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
BG = (83, 74, 183)
BODY = (238, 237, 254)
CLIP = (175, 169, 236)
SS = 4  # supersampling factor


def glyph(draw: ImageDraw.ImageDraw, ox: float, oy: float, s: float) -> None:
    """Clipboard glyph laid out on a 1024 grid, scaled by s and offset by (ox, oy)."""
    def box(x0, y0, x1, y1):
        return [ox + x0 * s, oy + y0 * s, ox + x1 * s, oy + y1 * s]

    draw.rounded_rectangle(box(256, 320, 770, 828), radius=64 * s, fill=BODY)
    draw.rounded_rectangle(box(384, 205, 640, 358), radius=32 * s, fill=CLIP)


def ios_master() -> Image.Image:
    """Opaque full-bleed square; iOS applies its own corner mask."""
    n = 1024 * SS
    im = Image.new("RGB", (n, n), BG)
    glyph(ImageDraw.Draw(im), 0, 0, SS)
    return im.resize((1024, 1024), Image.LANCZOS)


def macos_master() -> Image.Image:
    """macOS grid: 824px rounded square centred in a transparent 1024 canvas."""
    n = 1024 * SS
    im = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    inset = 100 * SS
    size = 824 * SS
    d.rounded_rectangle([inset, inset, inset + size, inset + size], radius=185 * SS, fill=BG + (255,))
    glyph(d, inset, inset, size / 1024)
    return im.resize((1024, 1024), Image.LANCZOS)


IOS_ICONS = [
    # (idiom, point size, scale)
    ("iphone", 20, 2), ("iphone", 20, 3),
    ("iphone", 29, 2), ("iphone", 29, 3),
    ("iphone", 40, 2), ("iphone", 40, 3),
    ("iphone", 60, 2), ("iphone", 60, 3),
    ("ipad", 20, 1), ("ipad", 20, 2),
    ("ipad", 29, 1), ("ipad", 29, 2),
    ("ipad", 40, 1), ("ipad", 40, 2),
    ("ipad", 76, 1), ("ipad", 76, 2),
    ("ipad", 83.5, 2),
    ("ios-marketing", 1024, 1),
]


def fmt(v: float) -> str:
    return str(int(v)) if float(v).is_integer() else str(v)


def write_ios(master: Image.Image) -> None:
    xcassets = ROOT / "ios-clipit/ClipIt/Assets.xcassets"
    out = xcassets / "AppIcon.appiconset"
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True)
    (xcassets / "Contents.json").write_text(json.dumps({"info": {"author": "xcode", "version": 1}}, indent=2) + "\n")
    images = []
    for idiom, pt, scale in IOS_ICONS:
        px = round(pt * scale)
        name = f"AppIcon-{fmt(pt)}@{scale}x.png" if idiom != "ios-marketing" else "AppIcon-1024.png"
        if not (out / name).exists():
            master.resize((px, px), Image.LANCZOS).save(out / name)
        images.append({"filename": name, "idiom": idiom, "scale": f"{scale}x", "size": f"{fmt(pt)}x{fmt(pt)}"})
    (out / "Contents.json").write_text(json.dumps({"images": images, "info": {"author": "xcode", "version": 1}}, indent=2) + "\n")


def write_icns(master: Image.Image) -> None:
    with tempfile.TemporaryDirectory() as tmp:
        iconset = Path(tmp) / "icon.iconset"
        iconset.mkdir()
        for pt in (16, 32, 128, 256, 512):
            master.resize((pt, pt), Image.LANCZOS).save(iconset / f"icon_{pt}x{pt}.png")
            master.resize((pt * 2, pt * 2), Image.LANCZOS).save(iconset / f"icon_{pt}x{pt}@2x.png")
        dest = ROOT / "desktop-clipit/src-tauri/icons/icon.icns"
        subprocess.run(["iconutil", "-c", "icns", "-o", str(dest), str(iconset)], check=True)


if __name__ == "__main__":
    write_ios(ios_master())
    write_icns(macos_master())
    print("icons written")
