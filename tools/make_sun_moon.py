#!/usr/bin/env python3
"""Draws the Shattered Islands' sun and moon (client/world/StarSky.java): pixel art like the vanilla ones,
but damaged by the rift's magic: cracked, with pieces broken off and floating free, the cracks
glowing violet. The moon comes in its 8 phases (a 4x2 sheet, like vanilla's). Both are drawn with
additive blending, so black is see-through. Needs numpy and Pillow.
Writes src/main/resources/assets/shatteredislands/textures/environment/sun.png and moon_phases.png.

  python3 tools/make_sun_moon.py [--preview preview.png]
"""
import math
import os
import sys

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "environment")
S = 32
VIOLET = np.array([0.62, 0.25, 0.95])


def crack_mask(seed, n, reach, centre=(15.5, 15.5)):
    """Thin, branching crack lines from near the middle outwards, as a list of pixels."""
    rng = np.random.default_rng(seed)
    pixels = []
    for _ in range(n):
        angle = rng.random() * math.tau
        x, y = centre[0] + rng.normal() * 1.5, centre[1] + rng.normal() * 1.5
        for step in range(int(reach * (0.7 + rng.random() * 0.5))):
            angle += rng.normal() * 0.35
            x += math.cos(angle) * 0.8
            y += math.sin(angle) * 0.8
            if 0 <= int(x) < S and 0 <= int(y) < S and (int(x), int(y)) not in pixels:
                pixels.append((int(x), int(y)))
            if step == 4 and rng.random() < 0.7:  # a branch
                a2, bx, by = angle + rng.choice([-1, 1]) * 0.9, x, y
                for _ in range(4):
                    bx += math.cos(a2) * 0.8
                    by += math.sin(a2) * 0.8
                    if 0 <= int(bx) < S and 0 <= int(by) < S:
                        pixels.append((int(bx), int(by)))
    return pixels


def break_off(img, inside, gap_dir, shift):
    """Cuts the pixels for which inside(x, y) is true off the body and moves them by shift,
    leaving a dark gap with a violet glow along the break."""
    piece = {(x, y): img[y, x].copy() for y in range(S) for x in range(S) if inside(x, y) and img[y, x].sum() > 0}
    for (x, y) in piece:
        img[y, x] = 0
    for (x, y), c in piece.items():
        nx, ny = x + shift[0], y + shift[1]
        if 0 <= nx < S and 0 <= ny < S:
            img[ny, nx] = c
    # Violet glow on the body's broken edge.
    for (x, y) in piece:
        bx, by = x - gap_dir[0], y - gap_dir[1]
        if 0 <= bx < S and 0 <= by < S and img[by, bx].sum() > 0 and (bx, by) not in piece:
            img[by, bx] = VIOLET * 0.8


def sun():
    img = np.zeros((S, S, 3))
    rng = np.random.default_rng(5)
    for y in range(S):
        for x in range(S):
            d = max(abs(x - 15.5), abs(y - 15.5))
            if d < 6:
                c = np.array([1.0, 0.97, 0.8])
            elif d < 9:
                c = np.array([1.0, 0.86, 0.45]) * (1 - (d - 6) / 8)
            elif d < 13:
                c = np.array([0.85, 0.55, 0.2]) * max(0, 1 - (d - 8) / 5) * 0.5
            else:
                c = np.zeros(3)
            img[y, x] = c * (0.92 + 0.08 * rng.random())
    # Cracks through the core: dark lines with violet light seeping through.
    for k, (x, y) in enumerate(crack_mask(11, 3, 9)):
        if max(abs(x - 15.5), abs(y - 15.5)) < 8:
            img[y, x] = VIOLET * (0.9 if k % 3 else 0.5)
    # The top-right corner of the core broken off and drifting away.
    break_off(img, lambda x, y: x - y > 9 and max(abs(x - 15.5), abs(y - 15.5)) < 9, (1, -1), (3, -3))
    return img


def moon_disc(phase):
    """One 32x32 moon: grey and cratered, lit for its phase like vanilla's, cracked and chipped."""
    img = np.zeros((S, S, 3))
    rng = np.random.default_rng(21)
    craters = [(11, 12, 2.5), (19, 18, 3.0), (13, 20, 1.8), (20, 11, 1.6)]
    # Vanilla order: 0 full, 1-3 waning (lit on the left), 4 new, 5-7 waxing (lit on the right).
    lit = [1, 0.75, 0.5, 0.25, 0, 0.25, 0.5, 0.75][phase]
    for y in range(S):
        for x in range(S):
            dx, dy = x - 15.5, y - 15.5
            if max(abs(dx), abs(dy)) >= 9 or dx * dx + dy * dy > 120:
                continue
            c = 0.8 + 0.08 * rng.random()
            for cx, cy, r in craters:
                if (x - cx) ** 2 + (y - cy) ** 2 < r * r:
                    c *= 0.72
            u = (dx + 9) / 18
            shadowed = (u >= lit) if 1 <= phase <= 3 else (u <= 1 - lit) if phase >= 5 else lit == 0
            if shadowed:
                c *= 0.07
            img[y, x] = np.array([c * 0.95, c * 0.97, c])
    for k, (x, y) in enumerate(crack_mask(33, 2, 8)):
        if img[y, x].sum() > 0:
            img[y, x] = VIOLET * (0.8 if k % 3 else 0.45)
    break_off(img, lambda x, y: x - y > 8 and img[y, x].sum() > 0, (1, -1), (3, -3))
    return img


def save(arr, path):
    Image.fromarray((np.clip(arr, 0, 1) * 255).astype(np.uint8), "RGB").save(path)


def main():
    os.makedirs(OUT, exist_ok=True)
    sun_img = sun()
    save(sun_img, os.path.join(OUT, "sun.png"))
    sheet = np.zeros((S * 2, S * 4, 3))
    for phase in range(8):
        col, row = phase % 4, phase // 4
        sheet[row * S:(row + 1) * S, col * S:(col + 1) * S] = moon_disc(phase)
    save(sheet, os.path.join(OUT, "moon_phases.png"))
    print("wrote sun.png and moon_phases.png")
    if "--preview" in sys.argv:
        prev = Image.new("RGB", (S * 5 * 6, S * 2 * 6), (20, 30, 70))
        prev.paste(Image.open(os.path.join(OUT, "sun.png")).resize((S * 6, S * 6), Image.NEAREST), (0, 0))
        prev.paste(Image.open(os.path.join(OUT, "moon_phases.png")).resize((S * 4 * 6, S * 2 * 6), Image.NEAREST), (S * 6, 0))
        prev.save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
