#!/usr/bin/env python3
"""Redraws moon phases 1-7 in moon_phases.png from the hand-drawn full moon (phase 0, top left),
so every phase shows the same cracks and broken-off pieces. Each phase keeps its own glow around
the moon and its lit/shadowed shape, which is read from the phase as it is now: flat 0c121f is
the shadowed side, flat 2b2f38 the terminator, anything else is lit. Run it once after redrawing
the full moon; running it again keeps the result the same. Needs numpy and Pillow.

  python3 tools/make_moon_phases.py
"""
import os

import numpy as np
from PIL import Image

PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                    "assets", "shatteredislands", "textures", "environment", "moon_phases.png")
S = 32
DISC = (8, 24)  # the unbroken disc covers these rows and columns in every tile, in 2x2 blocks
SHADOW = np.array([0x0c, 0x12, 0x1f])
TERMINATOR = np.array([0x2b, 0x2f, 0x38])
# Lit (#), terminator (t) and shadow (.) per 2x2 block, as in the vanilla-style phases.
MASKS = {
    1: ["####t...", "#####t..", "######t.", "######t.", "######t.", "######t.", "#####t..", "####t..."],
    2: ["####t..."] * 8,
    3: ["###t....", "##t.....", "#t......", "#t......", "#t......", "#t......", "##t.....", "###t...."],
    4: ["tttttttt"] + ["t......t"] * 6 + ["tttttttt"],
    5: ["....t###", ".....t##", "......t#", "......t#", "......t#", "......t#", ".....t##", "....t###"],
    6: ["...t####"] * 8,
    7: ["...t####", "..t#####", ".t######", ".t######", ".t######", ".t######", "..t#####", "...t####"],
}


def tile(sheet, phase):
    col, row = phase % 4, phase // 4
    return sheet[row * S:(row + 1) * S, col * S:(col + 1) * S]


def moon_pixels(full):
    """Which pixels of the full moon belong to the moon (body, broken pieces, cracks), not the glow."""
    mask = np.zeros((S, S), bool)
    for y in range(DISC[0] - 3, DISC[1] + 3):
        for x in range(DISC[0] - 3, DISC[1] + 3):
            r, g, b = full[y, x, :3]
            bright = max(r, g, b) >= 0x14
            crack = max(r, g, b) <= 0x10 and b - r <= 4  # near-black and grey; the glow is bluish
            mask[y, x] = bright or crack
    return mask


def main():
    sheet = np.array(Image.open(PATH).convert("RGBA")).astype(int)
    full = tile(sheet, 0).copy()
    moon = moon_pixels(full)
    lo, hi = DISC[0], DISC[1] - 1
    for phase, rows in MASKS.items():
        out = tile(sheet, phase)
        for y in range(S):
            for x in range(S):
                if not moon[y, x]:
                    if lo <= y <= hi and lo <= x <= hi:
                        out[y, x] = full[y, x]  # a gap where a piece broke away
                    continue
                # Pieces that broke off past the disc keep the light of the edge they came from.
                by, bx = (min(max(y, lo), hi) - lo) // 2, (min(max(x, lo), hi) - lo) // 2
                kind = rows[by][bx]
                c = full[y, x, :3]
                if kind == ".":
                    c = np.minimum(c, SHADOW)  # cracks stay a touch darker than the shadow
                elif kind == "t":
                    c = np.minimum(c, TERMINATOR)
                out[y, x, :3] = c
                out[y, x, 3] = 255
    Image.fromarray(sheet.astype(np.uint8), "RGBA").save(PATH)
    print("redrew phases 1-7 from the full moon")


if __name__ == "__main__":
    main()
