#!/usr/bin/env python3
"""Render the iOS AppIcon PNGs from the BitMessage mark (design canvas "Brand", 15 Dec 2026).

The mark is drawn on the Android adaptive-icon grid: 108 x 108 units, of which the 72 x 72 square at
(18, 18) is the visible icon. The bubble is 8 x 7 cells of 4.5 units; at 1024 px a cell is exactly 64 px,
so every edge lands on a whole pixel. The same geometry is in
app/androidApp/src/main/res/drawable/ic_launcher_{foreground,background,monochrome}.xml.

Usage: python3 scripts/app-icon/render_ios_icon.py [size]   (needs numpy and Pillow; default 1024)
Writes the three images of app/iosApp/iosApp/Assets.xcassets/AppIcon.appiconset. They are RGB with no
alpha channel, as the App Store requires.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

# Bubble cells on the 108 grid: (x, y, width, height).
BUBBLE = [
    (45.0, 38.25, 18.0, 4.5),
    (40.5, 42.75, 27.0, 4.5),
    (36.0, 47.25, 36.0, 9.0),
    (40.5, 56.25, 27.0, 4.5),
    (45.0, 60.75, 18.0, 4.5),
    (40.5, 65.25, 9.0, 4.5),
]
SIGNAL = (0x00, 0xFF, 0x44)
NIGHT_TOP = (0x02, 0x13, 0x07)  # at y = 0 of the 108 grid
NIGHT_BOTTOM = (0x00, 0x03, 0x00)  # at y = 108
RIM_START, RIM_ALPHA = 0.86, 0.16  # radial edge: clear up to 86% of the radius, 16% Signal at the rim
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


def night(size: int) -> np.ndarray:
    x, y = grid(size)
    t = (y / 108.0)[..., None]
    img = np.array(NIGHT_TOP) * (1 - t) + np.array(NIGHT_BOTTOM) * t
    # The faint green edge: a radial fade over the visible square, centre (54, 54), radius 36.
    r = np.hypot(x - 54.0, y - 54.0) / 36.0
    a = (np.clip((r - RIM_START) / (1 - RIM_START), 0, 1) * RIM_ALPHA)[..., None]
    return img * (1 - a) + np.array(SIGNAL) * a


def flat(size: int, rgb) -> np.ndarray:
    return np.broadcast_to(np.array(rgb, dtype=float), (size, size, 3)).copy()


def compose(background: np.ndarray, bubble_rgb, size: int) -> Image.Image:
    img = background
    img[bubble_mask(size)] = bubble_rgb
    return Image.fromarray(np.rint(img).clip(0, 255).astype(np.uint8), "RGB")


def main() -> None:
    size = int(sys.argv[1]) if len(sys.argv) > 1 else 1024
    compose(night(size), SIGNAL, size).save(OUT / "app-icon-1024.png", optimize=True)
    compose(flat(size, (0, 0, 0)), SIGNAL, size).save(OUT / "app-icon-1024-dark.png", optimize=True)
    compose(flat(size, (0, 0, 0)), (0xE6, 0xE6, 0xE6), size).save(OUT / "app-icon-1024-tinted.png", optimize=True)


if __name__ == "__main__":
    main()
