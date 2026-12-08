#!/usr/bin/env python3
"""Draws the banners over the sections of the mod's creative tab (162x18 pixel art, one creative
row wide). Needs Pillow. Writes src/main/resources/assets/shatteredislands/textures/gui/tab_banner/
{islands,solarium,sunstone,lore,creatures}.png. The section title is drawn over the left part by the game.

  python3 tools/make_tab_banners.py [--preview preview.png]
"""
import math
import os
import random
import sys

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "gui", "tab_banner")
W, H = 162, 18


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def frame(img, dark):
    """A dark line along the bottom and right, a lighter one along the top, as a raised strip."""
    for x in range(W):
        img.putpixel((x, H - 1), dark + (255,))
        top = img.getpixel((x, 0))
        img.putpixel((x, 0), lerp(top[:3], (255, 255, 255), 0.35) + (255,))
    for y in range(H):
        img.putpixel((W - 1, y), dark + (255,))


def islands():
    rng = random.Random(3)
    img = Image.new("RGBA", (W, H))
    for y in range(H):
        for x in range(W):
            img.putpixel((x, y), lerp((88, 140, 214), (176, 206, 240), y / H) + (255,))
    # Clouds.
    for cx, cy, w in ((40, 13, 14), (95, 4, 10), (140, 14, 16)):
        for x in range(cx - w // 2, cx + w // 2):
            for y in (cy, cy + 1):
                if 0 <= x < W and rng.random() < 0.9:
                    img.putpixel((x, y), (236, 242, 250, 255))
    # Floating islands, larger to the right (the title sits on the left).
    for cx, top, w in ((70, 9, 9), (104, 6, 14), (138, 8, 20)):
        for x in range(cx - w // 2, cx + w // 2 + 1):
            depth = int((1 - abs(x - cx) / (w / 2 + 1)) * (w / 3)) + 1
            img.putpixel((x, top), (92, 178, 76, 255))
            for d in range(1, depth + 1):
                if top + d < H - 1:
                    img.putpixel((x, top + d), (116, 92, 68, 255) if d < 2 else (128, 128, 136, 255))
        # A tree.
        img.putpixel((cx, top - 1), (96, 70, 44, 255))
        for dx in (-1, 0, 1):
            img.putpixel((cx + dx, top - 2), (63, 184, 168, 255))
        img.putpixel((cx, top - 3), (63, 184, 168, 255))
    frame(img, (40, 66, 110))
    return img


def solarium():
    img = Image.new("RGBA", (W, H))
    sun_x, sun_y = 140, 9
    for y in range(H):
        for x in range(W):
            base = lerp((120, 40, 18), (232, 120, 30), x / W)
            angle = math.atan2(y - sun_y, x - sun_x)
            ray = 0.5 + 0.5 * math.cos(angle * 12)
            d = math.hypot(x - sun_x, (y - sun_y) * 1.6)
            glow = max(0.0, 1 - d / 60) * (0.55 + 0.45 * ray)
            c = lerp(base, (255, 214, 90), glow)
            if d < 7:
                c = lerp((255, 249, 214), (255, 216, 92), d / 7)
            img.putpixel((x, y), c + (255,))
    # Ore sparks along the bottom.
    rng = random.Random(5)
    for _ in range(26):
        x, y = rng.randrange(40, W - 2), rng.randrange(12, H - 2)
        img.putpixel((x, y), (255, 236, 150, 255))
    frame(img, (90, 30, 12))
    return img


def sunstone():
    """Layered amber cliffs, getting more worked (bricks, a pillar) to the right."""
    rng = random.Random(7)
    img = Image.new("RGBA", (W, H))
    for y in range(H):
        for x in range(W):
            band = 0.5 + 0.5 * math.sin((y + 1.5 * math.sin(x * 0.11)) * 0.9)
            c = lerp((150, 92, 42), (214, 156, 84), band * 0.7 + rng.random() * 0.3)
            img.putpixel((x, y), c + (255,))
    # Bricks on the right part.
    for y in range(1, H - 1):
        for x in range(96, W - 1):
            row = (y - 1) // 4
            if (y - 1) % 4 == 3 or (x + (row % 2) * 4) % 8 == 0:
                img.putpixel((x, y), (120, 72, 34, 255))
    # Pillars between.
    for px in (84, 124, 150):
        for y in range(1, H - 1):
            for dx in range(4):
                c = (236, 190, 116) if dx == 0 else ((200, 138, 70) if dx < 3 else (132, 80, 36))
                img.putpixel((px + dx, y), c + (255,))
    for _ in range(14):
        img.putpixel((rng.randrange(2, 80), rng.randrange(2, H - 2)), (255, 234, 172, 255))
    frame(img, (90, 52, 24))
    return img


def lore():
    """A shelf of the four books against a starry violet night."""
    rng = random.Random(13)
    img = Image.new("RGBA", (W, H))
    for y in range(H):
        for x in range(W):
            img.putpixel((x, y), lerp((26, 14, 48), (60, 34, 96), x / W) + (255,))
    for _ in range(40):
        img.putpixel((rng.randrange(W - 1), rng.randrange(H - 1)), (230, 220, 255, 255))
    # The shelf and the books standing on it, on the right.
    covers = [(196, 120, 48), (44, 150, 140), (126, 72, 170), (52, 70, 160)]
    for x in range(96, W - 4):
        img.putpixel((x, 15), (110, 74, 40, 255))
        img.putpixel((x, 16), (78, 50, 26, 255))
    x = 104
    for i, c in enumerate(covers):
        top = 3 + (i % 2)
        for bx in range(x, x + 7):
            for y in range(top, 15):
                k = 1.15 if bx == x else (0.8 if bx == x + 6 else 1.0)
                img.putpixel((bx, y), tuple(min(255, int(v * k)) for v in c) + (255,))
        for bx in range(x + 1, x + 6):
            img.putpixel((bx, top + 2), (246, 206, 96, 255))
            img.putpixel((bx, 12), (246, 206, 96, 255))
        x += 10
    frame(img, (20, 10, 36))
    return img


def creatures():
    rng = random.Random(9)
    img = Image.new("RGBA", (W, H))
    for y in range(H):
        for x in range(W):
            hill = 11 + 2 * math.sin(x * 0.06) + math.sin(x * 0.17 + 1)
            if y >= hill:
                img.putpixel((x, y), lerp((106, 176, 80), (70, 132, 58), (y - hill) / 6) + (255,))
            else:
                img.putpixel((x, y), lerp((110, 168, 228), (186, 216, 244), y / 12) + (255,))
    # Flowers.
    for _ in range(30):
        x = rng.randrange(30, W - 2)
        y = int(11 + 2 * math.sin(x * 0.06) + math.sin(x * 0.17 + 1)) + rng.randrange(1, 4)
        if y < H - 1:
            img.putpixel((x, y), rng.choice(((240, 220, 80), (230, 120, 160), (250, 250, 250))) + (255,))

    def animal(x, ground, body, spots):
        for dx in range(5):
            for dy in range(2):
                img.putpixel((x + dx, ground - 3 + dy), body + (255,))
        for dx in (0, 1):
            img.putpixel((x + 5 + dx, ground - 4), body + (255,))
        img.putpixel((x + 5, ground - 3), body + (255,))
        for dx in (0, 4):
            img.putpixel((x + dx, ground - 1), lerp(body, (0, 0, 0), 0.4) + (255,))
        for sx in spots:
            img.putpixel((x + sx, ground - 3), (50, 40, 30, 255))

    animal(92, 12, (240, 160, 156), ())       # pig
    animal(118, 11, (232, 232, 232), ())      # sheep
    animal(142, 12, (110, 86, 60), (1, 3))    # cow
    frame(img, (40, 80, 40))
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    banners = {"islands": islands(), "solarium": solarium(), "sunstone": sunstone(), "lore": lore(), "creatures": creatures()}
    for name, img in banners.items():
        img.save(os.path.join(OUT, name + ".png"))
        print("wrote", name)
    if "--preview" in sys.argv:
        sheet = Image.new("RGBA", (W * 4, H * 4 * len(banners) + 8 * len(banners)), (40, 40, 40, 255))
        for i, img in enumerate(banners.values()):
            sheet.alpha_composite(img.resize((W * 4, H * 4), Image.NEAREST), (0, i * (H * 4 + 8)))
        sheet.save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
