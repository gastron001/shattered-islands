#!/usr/bin/env python3
"""Draws the four books of the Shattered Islands and the Torn Note (16x16). Book 1, the Research Log, is a worn
working notebook; book 2, the mage's notes, a coverless bundle of leaves; book 3, the miner's notebook, a worn
pocket notebook dusted with solarium; book 4, the last survivor's notes, scavenged pages between crate boards,
tied with cord, the sword scratched into the front. The Torn Note is a scrap of paper, folded many times, its lower corner torn away. Needs Pillow.
Writes src/main/resources/assets/shatteredislands/textures/item/shattered_chronicle_{1..4}.png and shattered_note.png.

  python3 tools/make_lore_textures.py [--preview preview.png]
"""
import os
import sys

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "item")
PAGE, PAGE_SHADE, OUTLINE = (238, 228, 204), (196, 182, 156), (40, 26, 20)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def research_log():
    """Book 1, the Research Log: a working notebook, not a fine book. Grey-green cloth boards with
    worn leather corners, a pencil tucked under its band, loose notes sticking out of the pages."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    cloth, corner = (72, 80, 64), (110, 70, 40)
    for y in range(3, 15):
        px[13, y] = PAGE if y % 2 else PAGE_SHADE
    for x in range(3, 14):
        px[x, 14] = PAGE_SHADE
    for y in range(2, 14):
        for x in range(2, 13):
            px[x, y] = shade(cloth, 1.12 if x + y < 12 else 1.0 if x + y < 20 else 0.85)
    for (x, y) in ((4, 4), (9, 6), (6, 10), (10, 11)):   # scuffs
        px[x, y] = shade(cloth, 1.3)
    for y in range(2, 14):
        px[2, y] = shade(cloth, 0.6)
    for (x, y) in ((11, 2), (12, 2), (12, 3), (11, 13), (12, 13), (12, 12)):
        px[x, y] = corner
    # a white label with lines of writing
    for y in range(4, 7):
        for x in range(5, 11):
            px[x, y] = (226, 220, 198)
    for x in (6, 7, 9):
        px[x, 5] = (90, 80, 70)
    # elastic band down the front, a pencil under it
    for y in range(2, 14):
        px[10, y] = (40, 36, 32)
    for i in range(5):
        px[8 + i, 12 - i] = (214, 170, 60) if i < 4 else (230, 200, 160)
    px[7, 13] = (60, 50, 40)
    # notes sticking out at the top
    px[5, 1], px[6, 1], px[9, 1] = (238, 228, 204), (238, 228, 204), (230, 214, 150)
    out = img.copy()
    for y in range(16):
        for x in range(16):
            if img.getpixel((x, y))[3] == 0 and any(
                    0 <= x + dx < 16 and 0 <= y + dy < 16 and img.getpixel((x + dx, y + dy))[3] > 0
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), OUTLINE + (255,))
    return out


def mage_notes():
    """Book 2, the mage's notes: the cover is gone with the pages before them, so a bundle of loose,
    ragged parchment leaves, stitched at the spine with red thread and closed with a violet seal."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    parchment, shade_c = (226, 210, 168), (196, 176, 132)
    for y in range(2, 15):
        for x in range(3, 14):
            if (x == 13 and y % 3 == 0) or (y == 2 and x % 4 == 1) or (y == 14 and x % 3 == 2):
                continue   # ragged edges
            px[x, y] = parchment if (x + y) % 7 else shade_c
    for y in range(3, 15):   # the leaves underneath, offset
        px[14, y] = shade_c if y % 2 else (180, 160, 120)
    for y in range(3, 14, 2):   # stitches
        px[3, y] = (150, 40, 40)
    for y in (5, 7, 9, 11):   # lines of violet writing
        for x in range(5, 12):
            if (x * 7 + y) % 5:
                px[x, y] = (70, 46, 110)
    for (x, y) in ((9, 10), (10, 10), (9, 11), (10, 11), (8, 11), (11, 11), (9, 12), (10, 12)):   # the seal
        px[x, y] = (110, 60, 160)
    px[9, 10] = (150, 100, 200)
    out = img.copy()
    for y in range(16):
        for x in range(16):
            if img.getpixel((x, y))[3] == 0 and any(
                    0 <= x + dx < 16 and 0 <= y + dy < 16 and img.getpixel((x + dx, y + dy))[3] > 0
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), OUTLINE + (255,))
    return out


def miner_notebook():
    """Book 3, the miner's notebook: a small, cheap pocket notebook, its brown card cover worn pale
    at the corners and edges, a pencil stub clipped to it, solarium dust rubbed into it in orange."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    card, worn = (96, 74, 54), (150, 132, 110)
    for y in range(3, 15):
        px[12, y] = PAGE if y % 2 else PAGE_SHADE
    for x in range(4, 13):
        px[x, 14] = PAGE_SHADE
    for y in range(3, 14):
        for x in range(3, 12):
            px[x, y] = shade(card, 1.1 if x + y < 11 else 1.0 if x + y < 19 else 0.85)
    for (x, y) in ((3, 3), (4, 3), (3, 4), (11, 3), (11, 13), (10, 13), (3, 13), (6, 3), (11, 8)):   # worn pale
        px[x, y] = worn
    for y in range(3, 14):   # the stapled spine
        px[3, y] = shade(card, 0.7) if px[3, y] != worn else worn
    for (x, y) in ((5, 6), (6, 7), (8, 10), (9, 9), (7, 5), (10, 11)):   # solarium dust
        px[x, y] = (236, 150, 40)
    px[6, 6] = (255, 226, 140)
    for i in range(6):   # a pencil stub along the right edge
        px[13, 4 + i] = (214, 170, 60)
    px[13, 10] = (60, 56, 52)
    px[13, 3] = (200, 120, 120)
    out = img.copy()
    for y in range(16):
        for x in range(16):
            if img.getpixel((x, y))[3] == 0 and any(
                    0 <= x + dx < 16 and 0 <= y + dy < 16 and img.getpixel((x + dx, y + dy))[3] > 0
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), OUTLINE + (255,))
    return out


def survivor_notes():
    """Book 4, the last survivor's notes: uneven scavenged pages between grey boards cut from a
    crate, tied round with cord, the great sword scratched into the front, point down."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    board, cord = (122, 112, 98), (196, 168, 112)
    for y in range(3, 14):   # pages of different sizes
        px[13, y] = PAGE if y % 3 else PAGE_SHADE
        if y in (5, 6, 10):
            px[14, y] = PAGE_SHADE
    for x in range(3, 13):
        px[x, 14] = PAGE_SHADE if x % 3 else (170, 156, 130)
    for y in range(2, 14):
        for x in range(2, 13):
            px[x, y] = shade(board, (1.1, 1.0, 1.05, 0.94)[y % 4] * (1.05 if x + y < 14 else 0.88))
    for x in range(2, 13):   # the gaps between the slats
        px[x, 5] = px[x, 10] = shade(board, 0.62)
    px[12, 2], px[2, 13] = (0, 0, 0, 0), (0, 0, 0, 0)   # chipped corners
    for y in range(2, 14):   # the cord
        if px[4, y][3]:
            px[4, y] = cord if y % 2 else shade(cord, 0.75)
    for y in range(3, 13):   # the sword
        px[8, y] = (232, 150, 52) if y > 5 else (74, 52, 36)
    for x in range(6, 11):
        px[x, 5] = (196, 104, 34)
    px[8, 3] = (196, 104, 34)
    px[8, 12] = (255, 214, 120)
    out = img.copy()
    for y in range(16):
        for x in range(16):
            if img.getpixel((x, y))[3] == 0 and any(
                    0 <= x + dx < 16 and 0 <= y + dy < 16 and img.getpixel((x + dx, y + dy))[3] > 0
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), OUTLINE + (255,))
    return out


def torn_note():
    """The Torn Note: a scrap of paper, folded many times (the creases still show), torn off along
    the bottom so that the writing breaks off, its torn edge singed by the rift sword's fall."""
    # p paper, l lit, s shaded, c crease, i ink, f torn fibres, b singed
    rows = ("................",
            "................",
            "...lllclllpp....",
            "...lppcppppcp...",
            "...liiciiipcp...",
            "...lppcppppcs...",
            "...pipciipics...",
            "...cccscccccs...",
            "...pppcppppcs...",
            "...piiciiipcf...",
            "...pppcppppfb...",
            "...piiciifb.....",
            "...pppcpfb......",
            "...pfffb........",
            "...fb...........",
            "................")
    colours = {"p": (228, 214, 180), "l": (244, 234, 208), "s": (198, 180, 142), "c": (206, 188, 150),
               "i": (74, 62, 58), "f": (250, 244, 228), "b": (124, 84, 52)}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key != ".":
                img.putpixel((x, y), colours[key] + (255,))
    out = img.copy()
    for y in range(16):
        for x in range(16):
            if img.getpixel((x, y))[3] == 0 and any(
                    0 <= x + dx < 16 and 0 <= y + dy < 16 and img.getpixel((x + dx, y + dy))[3] > 0
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), OUTLINE + (255,))
    return out


def main():
    drawn = (research_log, mage_notes, miner_notebook, survivor_notes)
    images = {f"shattered_chronicle_{v}": draw() for v, draw in enumerate(drawn, 1)}
    images["shattered_note"] = torn_note()
    for name, img in images.items():
        img.save(os.path.join(OUT, f"{name}.png"))
        print("wrote", name)
    if "--preview" in sys.argv:
        sheet = Image.new("RGBA", (len(images) * 136, 136), (60, 60, 70, 255))
        for i, img in enumerate(images.values()):
            sheet.alpha_composite(img.resize((128, 128), Image.NEAREST), (i * 136 + 4, 4))
        sheet.save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
