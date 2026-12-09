#!/usr/bin/env python3
"""Draws the mod's icon, shown in the game's mod list (neoforge.mods.toml, logoFile): a floating
island with the rift hanging under its bottom, flattened as seen from the side, as book 4 draws it
(survivor_rift in make_lore_book.py). 64x64 pixel art, saved 4x as src/main/resources/shatteredislands_logo.png.
Needs Pillow.

  python3 tools/make_mod_icon.py [--preview preview.png]
"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "shatteredislands_logo.png")
N = 64
RIFT = (32, 49)   # the rift's centre, under the island
SQUASH = 0.5      # the rift seen from the side: half as tall as wide


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(len(a)))


def sky(img, rng):
    """Dusk: deep blue at the top, violet toward the rift below, a few stars."""
    for y in range(N):
        for x in range(N):
            t = y / N
            c = lerp((18, 16, 48), (70, 52, 120), t)
            d = math.hypot(x - RIFT[0], (y - RIFT[1]) / 0.7)
            glow = max(0.0, 1 - d / 34) ** 2
            img.putpixel((x, y), lerp(c, (150, 70, 190), glow * 0.7) + (255,))
    for _ in range(40):
        x, y = rng.randrange(N), rng.randrange(N - 24)
        if math.hypot(x - RIFT[0], y - RIFT[1]) > 22:
            img.putpixel((x, y), lerp(img.getpixel((x, y))[:3], (255, 244, 220), rng.uniform(0.4, 1)) + (255,))


def rift(img, rng):
    """Panes of shattered glass round one centre, far-away space showing through them,
    glowing rims and cracks, and a bright core: as client/rift/RiftShape.java draws it."""
    cx, cy = RIFT
    space = Image.new("RGBA", (N, N), (6, 2, 20, 255))
    for _ in range(70):
        space.putpixel((rng.randrange(N), rng.randrange(N)), (220, 200, 255, 255))
    for _ in range(12):
        x, y = rng.randrange(N), rng.randrange(N)
        space.putpixel((x, y), (120, 220, 255, 255))
    # shards: wedges between jittered rays, broken across at jittered rings
    rays = 9
    angles = [i * 2 * math.pi / rays + rng.uniform(-0.18, 0.18) for i in range(rays)]
    rings = [0, 8, 17]
    mask = Image.new("L", (N, N), 0)
    rims = []
    for i in range(rays):
        a0, a1 = angles[i], angles[(i + 1) % rays] + (2 * math.pi if i == rays - 1 else 0)
        outer = rings[-1] + rng.randint(-4, 3)
        for j in range(len(rings) - 1):
            r0 = rings[j] + (rng.uniform(-1, 1) if j else 0)
            r1 = min(rings[j + 1] + rng.uniform(-1.5, 1.5), outer)
            if r1 <= r0:
                continue
            k = 1.0 - 0.06 * j   # the panes shrink a little apart, so the gaps between them show
            pts = [(cx + r0 * math.cos(a0 + 0.04) * k, cy + r0 * math.sin(a0 + 0.04) * SQUASH * k),
                   (cx + r1 * math.cos(a0 + 0.04), cy + r1 * math.sin(a0 + 0.04) * SQUASH),
                   (cx + r1 * math.cos(a1 - 0.04), cy + r1 * math.sin(a1 - 0.04) * SQUASH),
                   (cx + r0 * math.cos(a1 - 0.04) * k, cy + r0 * math.sin(a1 - 0.04) * SQUASH * k)]
            if j == len(rings) - 2 and rng.random() < 0.15:
                continue   # a pane that is missing
            ImageDraw.Draw(mask).polygon(pts, fill=255)
            rims.append(pts)
    img.paste(space, (0, 0), mask)
    d = ImageDraw.Draw(img)
    for pts in rims:
        d.line(pts + [pts[0]], fill=(126, 70, 190, 255))
    # cracks running out from the centre past the glass, then a soft violet halo round them
    glow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    g = ImageDraw.Draw(glow)
    for a in angles:
        x, y, ang = cx, cy, a
        pts = [(x, y)]
        for _ in range(rng.randint(4, 6)):
            ang += rng.uniform(-0.35, 0.35)
            x += 4 * math.cos(ang)
            y += 4 * math.sin(ang) * SQUASH
            pts.append((x, y))
        g.line(pts, fill=(170, 60, 240, 70), width=3)
        g.line(pts, fill=(255, 220, 255, 255), width=1)
    img.alpha_composite(glow)
    for r, c in ((4, (190, 110, 255, 120)), (2, (240, 190, 255, 220)), (1, (255, 255, 255, 255))):
        d.ellipse((cx - r, cy - r * SQUASH, cx + r, cy + r * SQUASH), fill=c)


def island(img, rng):
    """The island: grass on top, a band of dirt, then stone tapering to a point over the rift; a tree,
    a few rocks breaking off its underside, and two little fragments drifting by."""
    d = ImageDraw.Draw(img)
    cx, top, half = 32, 24, 22

    def body(cx, top, half, depth, tree):
        for x in range(cx - half, cx + half + 1):
            t = abs(x - cx) / half
            bottom = top + 2 + int((1 - t ** 1.6) * depth) + rng.choice((0, 0, 1))
            for y in range(top, bottom + 1):
                if y == top:
                    c = (104, 190, 80) if rng.random() > 0.15 else (84, 160, 64)
                elif y == top + 1:
                    c = (72, 140, 56) if rng.random() > 0.3 else (104, 190, 80)
                elif y < top + 4:
                    c = (124, 90, 60) if rng.random() > 0.2 else (100, 72, 48)
                else:
                    c = (120, 118, 126) if rng.random() > 0.25 else (96, 94, 104)
                    if (y + x) % 7 == 0:
                        c = (140, 138, 148)
                # shade the underside's far edges and its bottom
                shade = 1 - 0.45 * t if y > top + 3 else 1
                shade *= 1 - 0.3 * max(0, (y - top - 4) / max(1, depth))
                img.putpixel((x, y), tuple(int(v * shade) for v in c) + (255,))
            # the rim of grass hangs a pixel over the edge
        for x in (cx - half - 1, cx + half + 1):
            img.putpixel((x, top), (84, 160, 64, 255))
        if tree:
            tx = cx - 7
            d.line(((tx, top - 1), (tx, top - 6)), fill=(96, 68, 42, 255))
            for (dx, dy, r) in ((0, -9, 4), (-3, -7, 3), (3, -7, 3)):
                d.ellipse((tx + dx - r, top + dy - r, tx + dx + r, top + dy + r), fill=(50, 150, 88, 255))
            for _ in range(14):
                img.putpixel((tx + rng.randint(-5, 5), top - 9 + rng.randint(-3, 3)), (78, 186, 112, 255))
            # a small ruin: two stones of a wall
            d.rectangle((cx + 8, top - 3, cx + 10, top - 1), fill=(150, 148, 156, 255))
            d.rectangle((cx + 11, top - 2, cx + 13, top - 1), fill=(130, 128, 136, 255))
            d.point((cx + 9, top - 3), fill=(176, 174, 182, 255))

    body(cx, top, half, 15, True)
    body(9, 16, 4, 4, False)
    body(56, 20, 5, 5, False)
    # rocks breaking away from the underside's sides, clear of the rift
    for (x, y, s) in ((15, 33, 1), (49, 34, 1), (12, 38, 1)):
        d.rectangle((x, y, x + s, y + s), fill=(96, 94, 104, 255))
    # a golden link from the island to the little fragment on the right, as the magic links run
    pts = [(50, 31), (53, 30), (55, 27), (56, 26)]
    d.line(pts, fill=(255, 210, 110, 200))
    for p in pts[1:3]:
        d.point(p, fill=(255, 245, 200, 255))


def fog(img, rng):
    """The fog the islands float over, wisps at the bottom."""
    over = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    for y in range(N - 10, N):
        a = int(150 * (y - (N - 10)) / 10)
        for x in range(N):
            if rng.random() < 0.85:
                over.putpixel((x, y), (190, 180, 220, max(0, a + rng.randint(-30, 20))))
    img.alpha_composite(over)


def frame(img):
    """A dark rounded border, so it reads as a tile in the mod list."""
    d = ImageDraw.Draw(img)
    d.rectangle((0, 0, N - 1, N - 1), outline=(14, 10, 30, 255))
    for x, y in ((0, 0), (N - 1, 0), (0, N - 1), (N - 1, N - 1)):
        img.putpixel((x, y), (0, 0, 0, 0))


def icon():
    rng = random.Random(211)
    img = Image.new("RGBA", (N, N))
    sky(img, rng)
    rift(img, rng)     # first, so the island is in front of the cracks running up behind it
    island(img, rng)
    fog(img, rng)
    frame(img)
    return img


def main():
    big = icon().resize((N * 4, N * 4), Image.NEAREST)
    big.save(OUT)
    print("wrote", os.path.normpath(OUT))
    if "--preview" in sys.argv:
        big.resize((N * 8, N * 8), Image.NEAREST).save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
