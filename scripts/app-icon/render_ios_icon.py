#!/usr/bin/env python3
"""Render the iOS AppIcon PNGs from the BitMessage mark (design canvas "Brand", 15 Dec 2026).

The mark is drawn on the Android adaptive-icon grid: 108 x 108 units, of which the 72 x 72 square at
(18, 18) is the visible icon. The bubble is 8 x 7 cells of 6.75 units (see BUBBLE). The same geometry is in
app/androidApp/src/main/res/drawable/ic_launcher_foreground.xml. The Android themed layer
(ic_launcher_monochrome.xml) keeps the canvas size of 4.5 units, because Android draws its own plate behind it.

Usage: python3 scripts/app-icon/render_ios_icon.py [size]   (needs numpy and Pillow; default 1024)
Writes the three images of app/iosApp/iosApp/Assets.xcassets/AppIcon.appiconset.

No backing (Ruslan, 18 Dec 2026: "just the bubble on a transparent background"):
- Default (light): an iOS app icon cannot be transparent. The App Store rejects an alpha channel, and iOS fills
  any transparency with black. So the bubble sits on flat black, the colour iOS would show anyway, with no
  gradient and no rim. RGB, no alpha.
- Dark: the bubble on a fully transparent background (RGBA), as Apple asks for dark icons, so the system's own
  dark background shows through.
- Tinted: the bubble in light grey on black (grayscale, RGB); the system applies the tint.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

# Bubble cells on the 108 grid: (x, y, width, height). 1.5x the canvas cell (4.5 -> 6.75 units), so the bubble
# alone fills the icon; at 1024 px a cell is exactly 96 px, so every edge lands on a whole pixel.
BUBBLE = [
    (40.5, 30.375, 27.0, 6.75),
    (33.75, 37.125, 40.5, 6.75),
    (27.0, 43.875, 54.0, 13.5),
    (33.75, 57.375, 40.5, 6.75),
    (40.5, 64.125, 27.0, 6.75),
    (33.75, 70.875, 13.5, 6.75),
]
SIGNAL = (0x00, 0xFF, 0x44)
TINT_GREY = (0xE6, 0xE6, 0xE6)
VISIBLE_ORIGIN, VISIBLE_SIZE = 18.0, 72.0

OUT = Path(__file__).resolve().parents[2] / "app/iosApp/iosApp/Assets.xcassets/AppIcon.appiconset"


def grid(size: int):
    """Grid coordinates of each pixel centre of the visible square."""
    step = VISIBLE_SIZE / size
    c = VISIBLE_ORIGIN + (np.arange(size) + 0.5) * step
    return np.meshgrid(c, c)  # x, y


def bubble_mask(size: int) -> np.ndarray:
    x, y = grid(size)
    mask = np.zeros((size, size), dtype=bool)
    for bx, by, bw, bh in BUBBLE:
        mask |= (x >= bx) & (x < bx + bw) & (y >= by) & (y < by + bh)
    return mask


def opaque(size: int, background, bubble_rgb) -> Image.Image:
    img = np.empty((size, size, 3), dtype=np.uint8)
    img[...] = background
    img[bubble_mask(size)] = bubble_rgb
    return Image.fromarray(img, "RGB")


def clear(size: int, bubble_rgb) -> Image.Image:
    img = np.zeros((size, size, 4), dtype=np.uint8)
    img[bubble_mask(size)] = (*bubble_rgb, 0xFF)
    return Image.fromarray(img, "RGBA")


def main() -> None:
    size = int(sys.argv[1]) if len(sys.argv) > 1 else 1024
    opaque(size, (0, 0, 0), SIGNAL).save(OUT / "app-icon-1024.png", optimize=True)
    clear(size, SIGNAL).save(OUT / "app-icon-1024-dark.png", optimize=True)
    opaque(size, (0, 0, 0), TINT_GREY).save(OUT / "app-icon-1024-tinted.png", optimize=True)


if __name__ == "__main__":
    main()
