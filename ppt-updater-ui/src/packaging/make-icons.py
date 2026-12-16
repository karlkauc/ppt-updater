#!/usr/bin/env python3
"""Generates the PPT Updater app icon in all sizes (requires Pillow).

Run from the project directory:  python3 ppt-updater-ui/src/packaging/make-icons.py

Output:
  ppt-updater-ui/src/packaging/ppt-updater.png   512 px (Linux package, docs)
  ppt-updater-ui/src/packaging/ppt-updater.ico   16-256 px incl. 20/24/40/48 (Windows installer, taskbar)
  ppt-updater-ui/src/packaging/ppt-updater.icns  16-1024 px (macOS app, jpackage requires ICNS)
  ppt-updater-ui/src/main/resources/com/pptupdater/ui/icon-<n>.png   window/taskbar icons and logo
  docs/assets/icon.png, docs/assets/favicon.png                      logo and favicon of the documentation

Colors as in the user interface (PowerPoint orange-red from office-light.css); deliberately without a "P" and a folded
document so that the icon does not look like the PowerPoint logo.
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
RESOURCES = HERE.parent / "main" / "resources" / "com" / "pptupdater" / "ui"

# Colors as in the user interface (office-light.css: PowerPoint orange-red)
ACCENT_4 = (217, 86, 47, 255)    # #D9562F
ACCENT_5 = (196, 62, 28, 255)    # #C43E1C
ACCENT_6 = (165, 55, 27, 255)    # #A5371B
ACCENT_3 = (234, 123, 91, 255)   # #EA7B5B
ACCENT_2 = (242, 164, 139, 255)  # #F2A48B
WHITE = (255, 255, 255, 255)


def tile(w: int, pad: int, radius: int) -> Image.Image:
    """Kachel mit senkrechtem Verlauf (oben heller) und dunklerer Kante unten, wie Office-Kacheln."""
    grad = Image.new("RGBA", (w, w))
    gd = ImageDraw.Draw(grad)
    for y in range(w):
        t = y / max(1, w - 1)
        c = tuple(int(ACCENT_4[i] + (ACCENT_5[i] - ACCENT_4[i]) * t) for i in range(3)) + (255,)
        gd.line([(0, y), (w, y)], fill=c)
    mask = Image.new("L", (w, w), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([pad, pad, w - pad, w - pad], radius=radius, fill=255)
    im = Image.new("RGBA", (w, w), (0, 0, 0, 0))
    # Edge: darker tile slightly offset downwards, the gradient tile on top
    edge = Image.new("L", (w, w), 0)
    ImageDraw.Draw(edge).rounded_rectangle([pad, pad + max(1, w // 64), w - pad, w - pad], radius=radius, fill=255)
    im.paste(Image.new("RGBA", (w, w), ACCENT_6), (0, 0), edge)
    inner = Image.new("L", (w, w), 0)
    ImageDraw.Draw(inner).rounded_rectangle([pad, pad, w - pad, w - pad - max(1, w // 64)], radius=radius,
                                            fill=255)
    im.paste(grad, (0, 0), inner)
    return im


def draw(size: int) -> Image.Image:
    """Draws at 4x resolution and scales down (anti-aliasing)."""
    simple = size <= 24  # small sizes: fewer details, bolder shapes
    w = size * 4
    pad = int(w * (0.02 if simple else 0.04))
    im = tile(w, pad, int(w * 0.14))
    d = ImageDraw.Draw(im)

    # Slide
    if simple:
        d.rectangle([int(w * .14), int(w * .20), int(w * .86), int(w * .74)], fill=WHITE)
        base = int(w * .66)
        for (x, top), color in zip([(0.24, 0.48), (0.42, 0.38), (0.60, 0.28)], [ACCENT_2, ACCENT_3, ACCENT_5]):
            d.rectangle([int(w * x), int(w * top), int(w * (x + .14)), base], fill=color)
        return im.resize((size, size), Image.LANCZOS)

    d.rectangle([int(w * .17), int(w * .23), int(w * .83), int(w * .71)], fill=WHITE)
    d.rectangle([int(w * .24), int(w * .30), int(w * .54), int(w * .345)], fill=ACCENT_5)
    base = int(w * .64)
    bars = [(.26, .53, ACCENT_2), (.39, .46, ACCENT_3), (.52, .40, ACCENT_3), (.65, .33, ACCENT_5)]
    for x, top, color in bars:
        d.rectangle([int(w * x), int(w * top), int(w * (x + .09)), base], fill=color)
    # Refresh badge: white circle with a dark red arrow
    r = int(w * .14)
    cx, cy = int(w * .78), int(w * .76)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=ACCENT_6)
    ri = int(r * .84)
    d.ellipse([cx - ri, cy - ri, cx + ri, cy + ri], fill=WHITE)
    ra = int(r * .5)
    width = max(2, int(r * .18))
    d.arc([cx - ra, cy - ra, cx + ra, cy + ra], start=210, end=480, fill=ACCENT_6, width=width)
    # Arrowhead at the end of the arc (angle 120°, continuing clockwise)
    end = math.radians(120)
    ex, ey = cx + ra * math.cos(end), cy + ra * math.sin(end)
    tx, ty = -math.sin(end), math.cos(end)      # direction of the arc
    nx, ny = math.cos(end), math.sin(end)       # outwards
    head = r * .34
    d.polygon([(ex + tx * head, ey + ty * head),
               (ex + nx * head * .75, ey + ny * head * .75),
               (ex - nx * head * .75, ey - ny * head * .75)], fill=ACCENT_6)
    return im.resize((size, size), Image.LANCZOS)


def main() -> None:
    draw(512).save(HERE / "ppt-updater.png")
    # macOS: ICNS with all Retina sizes (Pillow scales down from the 1024 image)
    draw(1024).save(HERE / "ppt-updater.icns")
    ico_sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256]
    # Pillow stores the matching scaled image per size; small sizes drawn separately
    images = {s: draw(s) for s in ico_sizes}
    images[256].save(HERE / "ppt-updater.ico", sizes=[(s, s) for s in ico_sizes],
                     append_images=[images[s] for s in ico_sizes if s != 256])
    for old in RESOURCES.glob("icon-*.png"):
        old.unlink()
    for s in ico_sizes:
        images[s].save(RESOURCES / f"icon-{s}.png")
    docs = HERE.parents[2] / "docs" / "assets"
    images[64].save(docs / "icon.png")
    images[32].save(docs / "favicon.png")
    print("Icons geschrieben:", ", ".join(str(s) for s in ico_sizes), "+ 512 + .ico + .icns")


if __name__ == "__main__":
    main()
