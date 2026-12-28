"""Regenerate PlantBuddy logo assets from tools/brand/plantbuddy_logo_source.webp.

Usage (from repo root):  python tools/gen_logo.py
Requires: Pillow (pip install pillow). No numpy / cairosvg needed.

Outputs:
  app/src/main/res/drawable-nodpi/ic_plantbuddy_mark.png   (512px leaf mark, transparent)
  app/src/main/res/mipmap-*/ic_launcher(.webp|_round.webp) (legacy launcher icons, API 24-25)
  tools/brand/preview_launcher.png                         (visual check)
"""
from PIL import Image, ImageDraw
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "tools", "brand", "plantbuddy_logo_source.webp")
RES = os.path.join(ROOT, "app", "src", "main", "res")

im = Image.open(SRC).convert("RGBA")
# Remove faint alpha noise around the canvas edges
r, g, b, a = im.split()
a = a.point(lambda v: 0 if v <= 10 else v)
im = Image.merge("RGBA", (r, g, b, a))

# Leaf mark only (no wordmark), padded to a square.
# Leaf bbox in the 1024px source (alpha > 60) is (257,178)-(766,678); +6px padding.
mark = im.crop((257 - 6, 178 - 6, 766 + 6, 678 + 6))
side = max(mark.size)
mark_sq = Image.new("RGBA", (side, side), (0, 0, 0, 0))
mark_sq.paste(mark, ((side - mark.width) // 2, (side - mark.height) // 2), mark)

os.makedirs(os.path.join(RES, "drawable-nodpi"), exist_ok=True)
mark_sq.resize((512, 512), Image.LANCZOS).save(
    os.path.join(RES, "drawable-nodpi", "ic_plantbuddy_mark.png"), optimize=True)

# Legacy launcher icons (API 24-25; API 26+ uses the adaptive icon XML)
sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
SS = 4  # supersampling factor
for dens, px in sizes.items():
    big = px * SS
    for name, round_ in (("ic_launcher", False), ("ic_launcher_round", True)):
        canvas = Image.new("RGBA", (big, big), (0, 0, 0, 0))
        d = ImageDraw.Draw(canvas)
        m = int(big * 0.04)
        if round_:
            d.ellipse((m, m, big - m, big - m), fill=(255, 255, 255, 255))
            inner = int(big * 0.62)
        else:
            d.rounded_rectangle((m, m, big - m, big - m), radius=int(big * 0.2), fill=(255, 255, 255, 255))
            inner = int(big * 0.68)
        logo = mark_sq.resize((inner, inner), Image.LANCZOS)
        off = (big - inner) // 2
        canvas.alpha_composite(logo, (off, off))
        out = canvas.resize((px, px), Image.LANCZOS)
        out.save(os.path.join(RES, f"mipmap-{dens}", f"{name}.webp"), "WEBP", lossless=True)

# Preview for review (not packaged in the app)
prev = Image.new("RGBA", (600, 300), (27, 46, 32, 255))
prev.alpha_composite(Image.open(os.path.join(RES, "mipmap-xxxhdpi", "ic_launcher.webp")).convert("RGBA"), (40, 54))
prev.alpha_composite(Image.open(os.path.join(RES, "mipmap-xxxhdpi", "ic_launcher_round.webp")).convert("RGBA"), (300, 54))
prev.save(os.path.join(ROOT, "tools", "brand", "preview_launcher.png"))
print("done")
