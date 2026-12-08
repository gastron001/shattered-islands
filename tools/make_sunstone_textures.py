#!/usr/bin/env python3
"""Draws the sunstone block family (16x16, seamless where it matters). Needs Pillow.

Writes src/main/resources/assets/shatteredislands/textures/block/:
  sunstone, polished_sunstone, sunstone_bricks, sunstone_tiles, chiseled_sunstone,
  sunstone_pillar (side), sunstone_pillar_top, sunstone_focus

  python3 tools/make_sunstone_textures.py [--preview preview.png]
"""
import math
import os
import random
import sys

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "block")

# Darkest to brightest: warm amber stone with golden glints.
P = [(96, 56, 26), (132, 80, 36), (170, 108, 52), (200, 138, 70), (226, 170, 96), (246, 206, 136), (255, 234, 172)]


def shade(i):
    return P[max(0, min(len(P) - 1, i))]


def noise_grid(seed, base, spread):
    """A tileable field of shades around `base`, softened so it reads as rock, not static."""
    rng = random.Random(seed)
    raw = [[rng.uniform(-spread, spread) for _ in range(16)] for _ in range(16)]
    soft = [[0.0] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            total = 0.0
            for dx, dy, w in ((0, 0, 2), (1, 0, 1), (-1, 0, 1), (0, 1, 1), (0, -1, 1)):
                total += raw[(y + dy) % 16][(x + dx) % 16] * w
            soft[y][x] = base + total / 6
    return soft


def to_image(field):
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), shade(int(round(field[y][x]))) + (255,))
    return img


def wrap_d(a, b):
    """Shortest signed distance from b to a on a 16-pixel loop, so features tile seamlessly."""
    return (a - b + 8) % 16 - 8


def sunstone():
    """Natural sunstone: wavy sediment layers with darker lenses (ochrum-like), broken by
    angular crystal shards lit from the top-left (asurine-like)."""
    f = noise_grid(1, 3.1, 1.0)
    # Wavy strata: one full wave across the tile in x, two bands down it, so it tiles.
    for y in range(16):
        for x in range(16):
            wave = 1.3 * math.sin(2 * math.pi * x / 16) + 0.6 * math.sin(4 * math.pi * x / 16 + 1.0)
            f[y][x] += 1.1 * math.sin((y + wave) * 2 * math.pi / 8)
    # Darker, flattened lenses lying along the layers.
    for cx, cy, rx, ry in ((3, 6, 3.4, 1.0), (12, 14, 3.8, 1.0)):
        for y in range(16):
            for x in range(16):
                d = (wrap_d(x, cx) / rx) ** 2 + (wrap_d(y, cy) / ry) ** 2
                if d < 1:
                    f[y][x] = min(f[y][x], 1.2 + 1.0 * d)
    # Crystal shards: diamonds split along a diagonal into a bright and a mid face, with a
    # bright rim on the lit (top-left) edges and a dark rim on the shadowed ones.
    for cx, cy, r in ((10, 5, 3.0), (3, 12, 2.5), (14, 11, 1.6), (6, 1, 1.6), (8, 10, 1.1)):
        for y in range(16):
            for x in range(16):
                dx, dy = wrap_d(x, cx), wrap_d(y, cy)
                m = abs(dx) + abs(dy)
                lit = dx + dy < 0 if (cx + cy) % 2 else dx - dy < 0
                if m <= r - 1:
                    f[y][x] = 5.0 if lit else 3.9
                elif m <= r:
                    f[y][x] = 6 if lit else 4.4
                elif m <= r + 1 and not lit:
                    f[y][x] = min(f[y][x], 1.5)
    return to_image(f)


def bevel(f, x0, y0, x1, y1, light=1.2, dark=-1.4):
    """Light top/left edge, dark bottom/right edge on the rectangle [x0..x1] x [y0..y1]."""
    for x in range(x0, x1 + 1):
        f[y0][x] += light
        f[y1][x] += dark
    for y in range(y0, y1 + 1):
        f[y][x0] += light
        f[y][x1] += dark


def polished():
    f = noise_grid(3, 3.6, 0.9)
    bevel(f, 0, 0, 15, 15)
    return to_image(f)


def bricks():
    f = noise_grid(4, 3.4, 1.4)
    for row in range(4):
        y0 = row * 4
        offset = 0 if row % 2 == 0 else 4
        for x in range(16):
            f[y0 + 3][x] = 0.6  # mortar
        for b in range(2):
            x0 = (offset + b * 8) % 16
            f_x = [(x0 + i) % 16 for i in range(8)]
            for y in range(y0, y0 + 3):
                f[y][f_x[7]] = 0.6  # mortar between bricks
                f[y][f_x[0]] += 0.8
            for i in range(7):
                f[y0][f_x[i]] += 0.8
                f[y0 + 2][f_x[i]] -= 0.7
    return to_image(f)


def tiles():
    f = noise_grid(5, 3.5, 1.0)
    for ty in (0, 8):
        for tx in (0, 8):
            bevel(f, tx, ty, tx + 7, ty + 7, 1.0, -1.6)
    return to_image(f)


def chiseled():
    """A framed panel with a carved sun."""
    f = noise_grid(6, 3.4, 0.8)
    bevel(f, 0, 0, 15, 15)
    bevel(f, 2, 2, 13, 13, -1.4, 1.0)
    cx = cy = 7.5
    for y in range(3, 13):
        for x in range(3, 13):
            d = math.hypot(x - cx, y - cy)
            a = math.atan2(y - cy, x - cx)
            if d < 2.2:
                f[y][x] = 6 if d < 1.2 else 5
            elif 3.0 <= d < 4.6 and math.cos(a * 8) > 0.55:
                f[y][x] = 5
            elif 2.2 <= d < 3.0:
                f[y][x] = 1.5
    return to_image(f)


def pillar_side():
    f = noise_grid(7, 3.5, 0.8)
    for y in range(16):
        f[y][0] += 1.2
        f[y][15] -= 1.6
        for x in (4, 11):
            f[y][x] -= 1.6
            f[y][x + 1] += 0.8
    for x in range(16):
        f[0][x] += 0.8
        f[15][x] -= 1.2
    return to_image(f)


def pillar_top():
    f = noise_grid(8, 3.5, 0.6)
    bevel(f, 0, 0, 15, 15)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if 5.0 <= d < 6.0 or 2.2 <= d < 3.0:
                f[y][x] -= 1.4
            elif d < 1.6:
                f[y][x] = 5.5
    return to_image(f)


def focus():
    """A bright, framed sun: where magic links between islands start and end."""
    f = noise_grid(9, 4.2, 0.7)
    bevel(f, 0, 0, 15, 15, 1.4, -1.6)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            a = math.atan2(y - 7.5, x - 7.5)
            if d < 2.4:
                f[y][x] = 6
            elif d < 3.4:
                f[y][x] = 5.5
            elif d < 6.2 and math.cos(a * 8) > 0.6:
                f[y][x] = 5.2
    return to_image(f)


def main():
    out = {
        "sunstone": sunstone(), "polished_sunstone": polished(), "sunstone_bricks": bricks(),
        "sunstone_tiles": tiles(), "chiseled_sunstone": chiseled(),
        "sunstone_pillar": pillar_side(), "sunstone_pillar_top": pillar_top(), "sunstone_focus": focus(),
    }
    os.makedirs(OUT, exist_ok=True)
    for name, img in out.items():
        img.save(os.path.join(OUT, name + ".png"))
        print("wrote", name)
    if "--preview" in sys.argv:
        sheet = Image.new("RGBA", (len(out) * 140, 300), (50, 50, 60, 255))
        for i, img in enumerate(out.values()):
            sheet.alpha_composite(img.resize((128, 128), Image.NEAREST), (i * 140 + 6, 6))
            # 2x2 tiling check.
            tiled = Image.new("RGBA", (32, 32))
            for tx in (0, 16):
                for ty in (0, 16):
                    tiled.alpha_composite(img, (tx, ty))
            sheet.alpha_composite(tiled.resize((128, 128), Image.NEAREST), (i * 140 + 6, 160))
        sheet.save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
