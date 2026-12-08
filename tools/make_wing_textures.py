#!/usr/bin/env python3
"""Draws the metal wings (64x32, laid out for client/wings/MetalWings.java: gold joints, a frame
and blades of solarium), the icons of the Solarium Wings, the Solarium Strut and the Sunheart,
the blacked-out ingot and gem shown for unknown parts in the Research Log's recipe, and the
books of Soaring (textures/item/soaring_book_{1,2,3}.png). Needs
Pillow. Writes textures/item/unknown_{ingot,gem}.png too (items not yet discovered), and
textures/item/{solarium_wings,solarium_strut,sunheart}.png and textures/gui/unknown_{ingot,gem}.png under
src/main/resources/assets/shatteredislands/. Not textures/entity/metal_wings.png: that one is painted
by hand now (wings_entity() is the generated first version, kept for reference).

  python3 tools/make_wing_textures.py [--preview preview.png]
"""
import os
import random
import sys

from PIL import Image

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                    "assets", "shatteredislands", "textures")
GOLD = [(255, 240, 180), (246, 200, 90), (214, 150, 44), (150, 92, 24)]
STEEL = [(214, 220, 232), (168, 176, 192), (124, 132, 150), (78, 84, 100)]
DARK = [(70, 56, 80), (40, 30, 48)]
VIOLET = (150, 90, 220)
# Solarium, as on the ingot: pale gold at the edges and tips, orange and copper in the body.
SOLARIUM = [(255, 249, 214), (255, 216, 92), (255, 167, 38), (214, 98, 24), (110, 40, 14)]
BLADE = SOLARIUM[:4]
FRAME = SOLARIUM[2:]


def fill(img, x0, y0, w, h, palette, rng):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            # Lighter at the top of each strip, darker at the bottom: rods look round.
            row = (y - y0) / max(1, h - 1)
            k = min(len(palette) - 1, int(row * (len(palette) - 0.01) + rng.random() * 0.6))
            img.putpixel((x, y), palette[k] + (255,))


def wings_entity():
    rng = random.Random(3)
    img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    fill(img, 0, 0, 32, 7, GOLD, rng)        # shoulder, elbow, wrist joints
    fill(img, 32, 0, 8, 4, FRAME, rng)       # socket into the back
    fill(img, 0, 8, 26, 3, FRAME, rng)       # upper arm
    fill(img, 0, 12, 30, 2, FRAME[:2], rng)  # forearm rods
    # The blades: solarium, paling toward the needle tips.
    fill(img, 0, 16, 32, 3, BLADE, rng)
    fill(img, 0, 20, 20, 2, BLADE[:3], rng)
    fill(img, 0, 24, 14, 1, BLADE[:2], rng)
    # A few faint violet glints in the joints.
    for (x, y) in [(3, 2), (15, 1), (26, 2)]:
        img.putpixel((x, y), VIOLET + (255,))
    return img


def outline(img, colour=(30, 20, 34)):
    out = img.copy()
    w, h = img.size
    for y in range(h):
        for x in range(w):
            if img.getpixel((x, y))[3] == 0 and any(
                    0 <= x + dx < w and 0 <= y + dy < h and img.getpixel((x + dx, y + dy))[3] > 0
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), colour + (255,))
    return out


def wings_item():
    """A pair of solarium blade wings, the left drawn here and mirrored for the right: a gold
    joint and a copper arm rising outward, the blades hanging from it, palest at the tips.
    G gold joint, A arm, B blade, b blade shade, t blade tip, L the line between two blades (drawn in
    below: from the arm down, 2 and 4 pixels in from the pale tip edge, so each blade shows)."""
    left = [
        "A.......",
        "GA......",
        "BbAA....",
        "BBbbAG..",
        "tBBbbAA.",
        ".tBBbbbG",
        ".tBBBbb.",
        "..tBBBb.",
        "..tBBbb.",
        "...tBBb.",
        "...tBBb.",
        "....tBb.",
        "....tB..",
        ".....t..",
        "........",
        "........",
    ]
    left = [list(row) for row in left]
    for row in left[5:]:
        if "t" in row:
            edge = row.index("t")
            for k in (2, 4):
                if edge + k < len(row) and row[edge + k] in "Bb":
                    row[edge + k] = "L"
    colours = {"G": GOLD[0], "A": SOLARIUM[3], "B": SOLARIUM[1], "b": SOLARIUM[2], "t": SOLARIUM[0],
               "L": SOLARIUM[3]}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(left):
        for x, ch in enumerate(row):
            if ch in colours:
                img.putpixel((x, y), colours[ch] + (255,))
                img.putpixel((15 - x, y), colours[ch] + (255,))
    return outline(img)


def strut_item():
    """A bar of solarium braced along a sunstone pillar."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for k in range(12):
        x, y = 2 + k, 13 - k
        img.putpixel((x, y), GOLD[1] + (255,))
        img.putpixel((x + 1, y), GOLD[2] + (255,))
        if 3 < k < 9:
            img.putpixel((x, y + 1), (200, 138, 70, 255))   # the sunstone brace
            img.putpixel((x + 1, y + 1), (170, 108, 52, 255))
    for (x, y) in [(3, 12), (13, 2)]:
        img.putpixel((x, y), GOLD[0] + (255,))
    return outline(img)


def sunheart_item():
    """A bright solarium core ringed by four sunstone points, glowing."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5) + abs(y - 7.5)
            if d < 3:
                c = (255, 252, 230)
            elif d < 4.5:
                c = GOLD[1]
            elif d < 5.5:
                c = GOLD[2]
            else:
                continue
            img.putpixel((x, y), c + (255,))
    for (x, y) in [(7, 1), (8, 1), (7, 14), (8, 14), (1, 7), (1, 8), (14, 7), (14, 8)]:
        img.putpixel((x, y), (226, 170, 96, 255))
    for (x, y) in [(5, 6), (10, 9)]:
        img.putpixel((x, y), VIOLET + (255,))
    return outline(img)


def silhouette(rows):
    """A blacked-out item for the recipe in the first Shattered Chronicle: '#' body, '+' a faint
    rim of light so the shape reads on the dark slot."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == "#":
                img.putpixel((x, y), (18, 14, 22, 255))
            elif ch == "+":
                img.putpixel((x, y), (64, 54, 72, 255))
    return img


def unknown_ingot():
    return silhouette([
        "................",
        "................",
        "................",
        "................",
        "........+++.....",
        "......++###+....",
        "....++#######+..",
        "..++##########+.",
        ".+############+.",
        ".+###########+..",
        ".+#########++...",
        "..+######++.....",
        "...+###++.......",
        "....+++.........",
        "................",
        "................",
    ])


def unknown_gem():
    return silhouette([
        "................",
        "................",
        ".....++++++.....",
        "....+######+....",
        "...+########+...",
        "..+##########+..",
        "..############..",
        "..+##########+..",
        "...+########+...",
        "....+######+....",
        ".....+####+.....",
        "......+##+......",
        ".......++.......",
        "................",
        "................",
        "................",
    ])


def with_question(img, dx=0, dy=0):
    """The same silhouette with a pale "?" on it: an item not yet discovered (see client/UnknownItems)."""
    out = img.copy()
    mark = ["..##.", ".#..#", "....#", "...#.", "..#..", ".....", "..#.."]
    for y, row in enumerate(mark):
        for x, ch in enumerate(row):
            if ch == "#":
                out.putpixel((5 + x + dx, 4 + y + dy), (232, 216, 255, 255))
    return out


def soaring_book(level):
    """A book of Soaring (the enchanted book, in place of the vanilla one, see
    assets/minecraft/models/item/enchanted_book.json): a solarium-orange cover with a gold spine
    and corners, a pale wing on the front, and a gold dot for each level along the foot."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    page, page_shade = (240, 232, 210), (206, 194, 168)
    for y in range(3, 15):
        px[13, y] = page if y % 2 else page_shade
    for x in range(3, 14):
        px[x, 14] = page_shade
    for y in range(2, 14):
        for x in range(2, 13):
            k = x + y
            px[x, y] = SOLARIUM[1] if k < 11 else SOLARIUM[2] if k < 19 else SOLARIUM[3]
    for y in range(2, 14):
        px[2, y] = GOLD[2]
        px[3, y] = SOLARIUM[3]
    for (x, y) in ((11, 2), (12, 2), (12, 3), (11, 13), (12, 13), (12, 12)):
        px[x, y] = GOLD[0]
    # a wing: an arm rising to the right, blades hanging from it
    wing = [(6, 8), (7, 7), (8, 6), (9, 5), (10, 5)]
    for (x, y) in wing:
        px[x, y] = (255, 250, 230)
    for i, (x, y) in enumerate(wing[1:]):
        for dy in range(1, 4 - i // 2):
            px[x, y + dy] = (255, 236, 180) if dy < 2 else SOLARIUM[0]
    # the level, as dots along the foot
    for i in range(level):
        px[6 + i * 2, 12] = GOLD[0]
    return outline(img)


def main():
    out = {
        os.path.join(BASE, "item", "solarium_wings.png"): wings_item(),
        os.path.join(BASE, "item", "solarium_strut.png"): strut_item(),
        os.path.join(BASE, "item", "sunheart.png"): sunheart_item(),
        os.path.join(BASE, "item", "soaring_book_1.png"): soaring_book(1),
        os.path.join(BASE, "item", "soaring_book_2.png"): soaring_book(2),
        os.path.join(BASE, "item", "soaring_book_3.png"): soaring_book(3),
        os.path.join(BASE, "gui", "unknown_ingot.png"): unknown_ingot(),
        os.path.join(BASE, "gui", "unknown_gem.png"): unknown_gem(),
        # What an item not yet discovered looks like as an item (client/UnknownItems).
        os.path.join(BASE, "item", "unknown_ingot.png"): with_question(unknown_ingot(), 1, 1),
        os.path.join(BASE, "item", "unknown_gem.png"): with_question(unknown_gem(), 0, -1),
    }
    for path, img in out.items():
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)
    print("wrote", len(out), "textures")
    if "--preview" in sys.argv:
        sheet = Image.new("RGBA", (64 * 4 + 3 * 16 * 8 + 40, 128), (60, 80, 110, 255))
        imgs = list(out.values())[:4]
        sheet.alpha_composite(imgs[0].resize((256, 128), Image.NEAREST), (0, 0))
        for i, img in enumerate(imgs[1:]):
            sheet.alpha_composite(img.resize((128, 128), Image.NEAREST), (266 + i * 136, 0))
        sheet.save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
