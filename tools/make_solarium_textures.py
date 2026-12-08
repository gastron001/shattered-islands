#!/usr/bin/env python3
"""Draws the solarium textures (16x16 pixel art). Needs Pillow.

Writes into src/main/resources/assets/shatteredislands/textures/:
  item/raw_solarium, solarium_ingot, solarium_nugget, solarium_sword, solarium_multitool,
       solarium_{pickaxe,axe,shovel}_head
  block/solarium_block, solarium_ore_overlay

The ore texture is only the ore spots (transparent elsewhere); the block model lays it over the
sunstone texture, since solarium is only found in sunstone. The multitool and its heads are coloured from
Tinkers' Construct's part textures (tools/tconstruct/, MIT License). Run from anywhere:
  python3 tools/make_solarium_textures.py [--preview preview.png]
"""
import glob
import io
import math
import os
import random
import sys
import zipfile

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..",
                    "src", "main", "resources", "assets", "shatteredislands", "textures")

# Solarium: a hot, sunny gold. 1 = brightest ... 5 = outline.
SOLARIUM = {"1": (255, 249, 214), "2": (255, 216, 92), "3": (255, 167, 38), "4": (214, 98, 24), "5": (110, 40, 14)}
# The ore spots sit on sunstone (amber), so they are hotter and redder to stand out from it.
ORE = {"1": (255, 255, 236), "2": (255, 240, 120), "3": (255, 150, 40), "4": (200, 50, 24), "5": (70, 18, 10)}
# Tool handles: a stick.
HANDLE = {"a": (168, 128, 74), "b": (130, 97, 54), "c": (74, 53, 27)}


def grid():
    return [["."] * 16 for _ in range(16)]


def from_rows(rows):
    assert len(rows) == 16, len(rows)
    g = grid()
    for y, row in enumerate(rows):
        assert len(row) == 16, (y, row, len(row))
        for x, c in enumerate(row):
            g[y][x] = c
    return g


def outline(g, mark="5"):
    """Surrounds every filled pixel with the outline colour (4 neighbours)."""
    out = [row[:] for row in g]
    for y in range(16):
        for x in range(16):
            if g[y][x] != ".":
                continue
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, ny = x + dx, y + dy
                if 0 <= nx < 16 and 0 <= ny < 16 and g[ny][nx] not in (".", mark):
                    out[y][x] = mark if g[ny][nx] not in HANDLE else "c"
                    break
    return out


def image(g, palette):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    colours = dict(HANDLE)
    colours.update(palette)
    for y in range(16):
        for x in range(16):
            c = g[y][x]
            if c != ".":
                img.putpixel((x, y), colours[c] + (255,))
    return img


def handle(g, top_x):
    """A stick from the bottom-left corner up the diagonal to column top_x."""
    for x in range(1, top_x + 1):
        g[15 - x][x] = "a" if x % 2 else "b"
    return g


def sword():
    return outline(from_rows([
        "..............12",
        ".............12.",
        "............23..",
        "...........23...",
        "..........23....",
        ".........23.....",
        "........23......",
        ".......23.......",
        "..43..23........",
        "...4323.........",
        "....43..........",
        "....b43.........",
        "...a..4.........",
        "..b.............",
        ".3..............",
        "................",
    ]))


# ---- the multitool and its heads: Tinkers' Construct's part textures (greyscale, in tools/tconstruct/, MIT
# License, see the README there), coloured in the solarium palette by their grey levels. The multitool is
# put together as Tinkers puts a tool together: shaft, axe up and to the left, half a pickaxe's head (the
# pickadze's pick) curving down on the right, the adze, and the binding over them. Each head on its own is the
# same piece, moved to the middle.
TCONSTRUCT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "tconstruct")
# The heads: the brightest two greys pale, then down the palette to the outline.
HEAD_GREYS = {255: SOLARIUM["1"], 216: SOLARIUM["1"], 178: SOLARIUM["2"], 140: SOLARIUM["3"], 102: SOLARIUM["4"],
              63: SOLARIUM["5"]}
# The shaft: a step deeper, gold rather than pale.
SHAFT_GREYS = {255: SOLARIUM["2"], 216: SOLARIUM["2"], 178: SOLARIUM["3"], 140: SOLARIUM["4"], 102: SOLARIUM["4"],
               63: SOLARIUM["5"]}


def tinkers(name, greys):
    """One of the Tinkers' Construct textures, each grey turned to the palette colour of the nearest grey."""
    src = Image.open(os.path.join(TCONSTRUCT, name + ".png")).convert("LA")
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            g, a = src.getpixel((x, y))
            if a:
                out.putpixel((x, y), greys[min(greys, key=lambda k: abs(k - g))] + (255,))
    return out


def centred(img):
    box = img.getbbox()
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    out.alpha_composite(img.crop(box), ((16 - (box[2] - box[0])) // 2, (16 - (box[3] - box[1])) // 2))
    return out


def multitool():
    out = tinkers("pickaxe_handle", SHAFT_GREYS)
    for part in ("mattock_axe", "pickadze_pick", "pickadze_adze", "pickaxe_binding"):
        out.alpha_composite(tinkers(part, HEAD_GREYS))
    return out


def pickaxe_head():
    """Half a pickaxe's head: one arm."""
    return centred(tinkers("pickadze_pick", HEAD_GREYS))


def axe_head():
    return centred(tinkers("mattock_axe", HEAD_GREYS))


def shovel_head():
    return centred(tinkers("pickadze_adze", HEAD_GREYS))


def ingot():
    return outline(from_rows([
        "................",
        "................",
        "................",
        "................",
        "................",
        "......1111......",
        ".....111122.....",
        "....12222223....",
        "...3333333344...",
        "...33333333344..",
        "...44444444444..",
        "................",
        "................",
        "................",
        "................",
        "................",
    ]))


def nugget():
    return outline(from_rows([
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "......12........",
        ".....1223.......",
        ".....22334......",
        "......3344......",
        ".......44.......",
        "................",
        "................",
        "................",
        "................",
        "................",
    ]))


def raw():
    """Vanilla's raw gold, in raw solarium's colours: each of its seven shades (RAW_GOLD) turned to the one in
    the same place in RAW_SOLARIUM. Read from the game's own resources, which the build downloads (run
    ./gradlew compileJava once first)."""
    jars = sorted(glob.glob(os.path.join(ROOT, "..", "..", "..", "..", "..", "..", "build", "moddev", "artifacts",
                                         "*client-extra*minecraft-resources*.jar")))
    if not jars:
        raise SystemExit("raw(): the Minecraft resources jar is not under build/moddev/artifacts: run ./gradlew compileJava")
    with zipfile.ZipFile(jars[-1]) as jar:
        src = Image.open(io.BytesIO(jar.read("assets/minecraft/textures/item/raw_gold.png"))).convert("RGBA")
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            r, g, b, a = src.getpixel((x, y))
            if a:
                out.putpixel((x, y), RAW_SOLARIUM[RAW_GOLD.index((r, g, b))] + (a,))
    return out


# The ingot's colours (textures/item/solarium_ingot.png is painted by hand, past what ingot() draws), palest
# first: a pale highlight, b the gold top, c to f the orange sides, g to i the deep orange underside, j and k
# the dark edge.
INGOT = {"a": (255, 249, 214), "b": (255, 216, 92), "c": (255, 182, 56), "d": (255, 173, 46), "e": (255, 167, 38),
         "f": (241, 162, 48), "g": (241, 121, 48), "h": (237, 118, 45), "i": (214, 98, 24), "j": (110, 40, 14),
         "k": (87, 40, 14)}
# Raw gold's shades, palest first, and raw solarium's for them: the solarium colours, with two of the ingot's
# in between where raw gold has more shades.
RAW_GOLD = [(255, 255, 253), (255, 247, 157), (250, 234, 46), (247, 196, 49), (226, 145, 4), (178, 100, 17), (109, 71, 24)]
RAW_SOLARIUM = [INGOT["a"], INGOT["b"], INGOT["c"], INGOT["e"], INGOT["h"], INGOT["i"], INGOT["j"]]
# Sheen on the panel, (start x, start y, length, colour): each runs up and to the right from its start.
STREAKS = [(3, 6, 3, "a"), (4, 4, 2, "a"), (6, 9, 3, "a"), (9, 5, 2, "a"), (3, 11, 2, "f"),
           (7, 12, 3, "f"), (10, 10, 3, "e"), (11, 6, 2, "f"), (8, 8, 2, "a"), (12, 12, 2, "h")]


def block():
    """A polished metal block, after gold, in the ingot's colours: a bright bevelled rim, a groove inside it,
    and a flat panel with short streaks of sheen running corner to corner."""
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            edge = min(x, y, 15 - x, 15 - y)
            s = x + y
            lit = (x == edge or y == edge) and not (x == 15 - edge or y == 15 - edge)   # top or left side
            corner = (x, y) in ((15 - edge, edge), (edge, 15 - edge))                    # where the two meet
            if edge == 0:
                c = "f" if corner else "a" if lit else "i"
            elif edge == 1:
                c = "e" if corner else "b" if lit else "g"
            elif edge == 2:
                # a groove inside the rim: shadowed on top and left, catching light bottom and right
                c = "e" if corner else "f" if lit else "c"
            else:
                # the panel: the ingot's gold top, warming towards the lower right, with streaks of sheen
                c = "d" if s >= 24 else "c" if s >= 21 else "b"
                for (sx, sy, n, k) in STREAKS:
                    if x - sx == sy - y and 0 <= x - sx < n:
                        c = k
            img.putpixel((x, y), INGOT[c] + (255,))
    img.putpixel((15, 15), INGOT["j"] + (255,))
    return img


def ore_overlay(palette, spots, seed):
    """Small glowing clusters on a transparent background."""
    rng = random.Random(seed)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for sx, sy, size in spots:
        cells = {(sx, sy)}
        while len(cells) < size:
            x, y = rng.choice(sorted(cells))
            dx, dy = rng.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
            if 0 <= x + dx < 16 and 0 <= y + dy < 16:
                cells.add((x + dx, y + dy))
        for (x, y) in cells:
            near = sum((x + dx, y + dy) in cells for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            key = "1" if (x, y) == (sx, sy) else ("2" if near >= 3 else ("3" if near == 2 else "4"))
            img.putpixel((x, y), palette[key] + (255,))
        # A dark rim under each cluster, as on vanilla ores.
        for (x, y) in cells:
            for dx, dy in ((1, 1), (0, 1), (1, 0)):
                nx, ny = x + dx, y + dy
                if 0 <= nx < 16 and 0 <= ny < 16 and (nx, ny) not in cells and img.getpixel((nx, ny))[3] == 0:
                    img.putpixel((nx, ny), palette["5"] + (255,))
    return img


def main():
    items = {
        "raw_solarium": raw(), "solarium_ingot": ingot(), "solarium_nugget": nugget(),
        "solarium_sword": sword(), "solarium_multitool": multitool(),
        "solarium_pickaxe_head": pickaxe_head(), "solarium_axe_head": axe_head(), "solarium_shovel_head": shovel_head(),
    }
    out = {}
    for name, g in items.items():
        out["item/" + name] = g if isinstance(g, Image.Image) else image(g, SOLARIUM)
    out["block/solarium_block"] = block()
    out["block/solarium_ore_overlay"] = ore_overlay(
        ORE, [(3, 3, 7), (11, 3, 6), (7, 8, 8), (12, 11, 6), (3, 12, 6)], 7)
    for name, img in out.items():
        path = os.path.join(ROOT, name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)
        print("wrote", os.path.relpath(path))
    if "--preview" in sys.argv:
        target = sys.argv[sys.argv.index("--preview") + 1]
        sheet = Image.new("RGBA", (len(out) * 136, 136), (60, 60, 70, 255))
        for i, img in enumerate(out.values()):
            sheet.alpha_composite(img.resize((128, 128), Image.NEAREST), (i * 136 + 4, 4))
        sheet.save(target)


if __name__ == "__main__":
    main()
