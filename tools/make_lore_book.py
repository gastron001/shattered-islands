#!/usr/bin/env python3
"""Draws the open books of the Shattered Islands (each a 320x200 two-page spread on a 512x256
sheet, see client/LoreBookScreen): textures/gui/lore_book.png, a bound journal, and
textures/gui/lore_log.png, the scientist's working notebook the Research Log is written in, and
textures/gui/lore_mage.png, what is left of the mage's notes (its back board still on, violet), and
textures/gui/lore_mage_first.png, its first opening, only the stubs of torn-out leaves on the left, and textures/gui/lore_miner.png, the
miner's pocket notebook, and textures/gui/lore_survivor.png, the last survivor's scavenged pages, and textures/gui/lore_note.png, the note from the rift sword (one sheet, the
rest clear, with a hole burnt through it); the same books shut (lore_*_cover.png),
the insides of their covers (lore_*_front.png, lore_log_end.png), and the drawings in them
(textures/gui/lore/*.png). The drawings carry no words, only digits:
names are put over them by the book itself, translated, or listed in a legend under them.
Needs Pillow.

  python3 tools/make_lore_book.py [--preview preview.png]
"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw

GUI = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "gui")

INK = (58, 38, 20, 255)
PENCIL = (120, 92, 62, 200)
FAINT = (120, 92, 62, 110)
SUN = (214, 128, 36, 255)
SUN_FAINT = (214, 128, 36, 120)
MAD = (110, 30, 18, 255)

DIGITS = {
    "0": ["111", "101", "101", "101", "111"], "1": ["010", "110", "010", "010", "111"],
    "2": ["111", "001", "111", "100", "111"], "3": ["111", "001", "011", "001", "111"],
    "4": ["101", "101", "111", "001", "001"], "5": ["111", "100", "111", "001", "111"],
    "6": ["111", "100", "111", "101", "111"], "7": ["111", "001", "010", "010", "010"],
    "8": ["111", "101", "111", "101", "111"], "9": ["111", "101", "111", "001", "111"],
    ":": ["0", "1", "0", "1", "0"], "=": ["000", "111", "000", "111", "000"],
    "+": ["000", "010", "111", "010", "000"],
    "-": ["000", "000", "111", "000", "000"],
}


def digits(img, x, y, text, colour=INK):
    """Tiny hand-lettered digits (3x5)."""
    for ch in text:
        rows = DIGITS[ch]
        for dy, row in enumerate(rows):
            for dx, bit in enumerate(row):
                if bit == "1":
                    img.putpixel((x + dx, y + dy), colour)
        x += len(rows[0]) + 1


def marker(img, x, y, n):
    """A circled number, pointing out part n of a drawing."""
    d = ImageDraw.Draw(img)
    d.ellipse((x - 1, y - 1, x + 5, y + 7), outline=INK)
    digits(img, x + 1, y + 1, str(n))


def shaky_line(d, points, colour, rng, jitter=0.4, width=1):
    pts = [(x + rng.uniform(-jitter, jitter), y + rng.uniform(-jitter, jitter)) for x, y in points]
    d.line(pts, fill=colour, width=width)


def dashed(d, a, b, colour, dash=3, gap=2):
    (x0, y0), (x1, y1) = a, b
    length = math.hypot(x1 - x0, y1 - y0)
    t = 0
    while t < length:
        t1 = min(length, t + dash)
        d.line((x0 + (x1 - x0) * t / length, y0 + (y1 - y0) * t / length,
                x0 + (x1 - x0) * t1 / length, y0 + (y1 - y0) * t1 / length), fill=colour)
        t += dash + gap


def arrow(d, a, b, colour=INK):
    d.line((a, b), fill=colour)
    ang = math.atan2(b[1] - a[1], b[0] - a[0])
    for s in (-1, 1):
        d.line((b, (b[0] - 4 * math.cos(ang + s * 0.5), b[1] - 4 * math.sin(ang + s * 0.5))), fill=colour)


def axes(d, x0, y0, x1, y1):
    d.line(((x0, y1), (x0, y0)), fill=INK)
    d.line(((x0, y1), (x1, y1)), fill=INK)
    d.line(((x0 - 2, y0 + 2), (x0, y0), (x0 + 2, y0 + 2)), fill=INK)
    d.line(((x1 - 2, y1 - 2), (x1, y1), (x1 - 2, y1 + 2)), fill=INK)


def hatch(d, box, colour=FAINT, step=4):
    x0, y0, x1, y1 = box
    for k in range(-int(y1 - y0), int(x1 - x0), step):
        a = (x0 + max(0, k), y0 + max(0, -k))
        b_x = x0 + k + (y1 - y0)
        b = (min(x1, b_x), y1 - max(0, b_x - x1))
        d.line((a, b), fill=colour)


# ---------------------------------------------------------------- the book

def book():
    rng = random.Random(11)
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # leather cover
    d.rounded_rectangle((0, 0, 319, 199), radius=8, fill=(92, 52, 28, 255))
    for _ in range(2500):
        x, y = rng.randrange(320), rng.randrange(200)
        p = img.getpixel((x, y))
        if p[3]:
            k = rng.uniform(0.85, 1.1)
            img.putpixel((x, y), tuple(min(255, int(c * k)) for c in p[:3]) + (255,))
    d.rounded_rectangle((3, 3, 316, 196), radius=6, outline=(150, 96, 46, 255))
    # page block edges under the pages
    for i in range(3):
        d.rectangle((8 + i, 9 + i, 311 - i, 192 - i), fill=(200 - 12 * i, 184 - 12 * i, 150 - 12 * i, 255))
    # the two pages
    for x0 in (10, 162):
        for y in range(8, 190):
            for x in range(x0, x0 + 148):
                n = rng.random()
                base = (234, 220, 188) if n > 0.08 else (224, 208, 174)
                img.putpixel((x, y), base + (255,))
    # Shading goes on a layer of its own and is blended over the pages.
    shade = Image.new("RGBA", img.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shade)
    # stains: old tea rings
    for (cx, cy, r) in [(60, 150, 14), (268, 40, 9), (230, 170, 6)]:
        sd.ellipse((cx - r, cy - r, cx + r, cy + r), outline=(150, 100, 50, 70))
        sd.ellipse((cx - r + 1, cy - r + 1, cx + r - 1, cy + r - 1), outline=(150, 100, 50, 30))
    # the spine: shade into the fold
    for i in range(12):
        a = int(110 * (1 - i / 12) ** 1.5)
        sd.line(((160 - i, 8), (160 - i, 189)), fill=(70, 44, 20, a))
        sd.line(((161 + i, 8), (161 + i, 189)), fill=(70, 44, 20, a))
    # outer page edges a touch darker
    for i in range(4):
        a = 50 - i * 12
        sd.line(((10 + i, 8), (10 + i, 189)), fill=(110, 80, 40, a))
        sd.line(((309 - i, 8), (309 - i, 189)), fill=(110, 80, 40, a))
    img.alpha_composite(shade)
    d = ImageDraw.Draw(img)
    d.line(((160, 6), (161, 6)), fill=(60, 36, 20, 255))
    d.line(((160, 8), (160, 189)), fill=(80, 50, 26, 255))
    return img


def log_book():
    """The Research Log: a working notebook, not a fine book. Cloth boards worn through at the
    corners, squared paper with a margin rule, rings and burns from the bench, and the pages
    scrawled over in faint pencil: sums, columns of readings, half-erased words, struck-out lines.
    The scrawl stays faint so the entries written over it read clearly."""
    rng = random.Random(23)
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # cloth boards, scuffed
    d.rounded_rectangle((0, 0, 319, 199), radius=5, fill=(64, 70, 58, 255))
    for _ in range(4000):
        x, y = rng.randrange(320), rng.randrange(200)
        p = img.getpixel((x, y))
        if p[3]:
            k = rng.uniform(0.8, 1.15)
            img.putpixel((x, y), tuple(min(255, int(c * k)) for c in p[:3]) + (255,))
    for cx, cy in ((0, 0), (319, 0), (0, 199), (319, 199)):   # leather corners
        for y in range(200):
            for x in range(320):
                if abs(x - cx) + abs(y - cy) < 14:
                    img.putpixel((x, y), (94, 60, 34, 255))
    # page block
    for i in range(3):
        d.rectangle((8 + i, 9 + i, 311 - i, 192 - i), fill=(196 - 14 * i, 188 - 14 * i, 160 - 14 * i, 255))
    paper = (230, 226, 206)
    for x0 in (10, 162):
        for y in range(8, 190):
            for x in range(x0, x0 + 148):
                v = rng.random()
                c = paper if v > 0.1 else (222, 216, 192)
                img.putpixel((x, y), c + (255,))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    # squared paper, every fifth line a little darker; a red margin rule on each page
    for x0 in (10, 162):
        for k, x in enumerate(range(x0 + 3, x0 + 148, 6)):
            o.line(((x, 8), (x, 189)), fill=(110, 140, 170, 60 if k % 5 else 90))
        for k, y in enumerate(range(11, 190, 6)):
            o.line(((x0, y), (x0 + 147, y)), fill=(110, 140, 170, 60 if k % 5 else 90))
        o.line(((x0 + 5, 8), (x0 + 5, 189)), fill=(190, 70, 60, 110))
    # bench marks: rings, a scorch, an ink blot
    for (cx, cy, r) in [(250, 150, 13), (58, 34, 8)]:
        o.ellipse((cx - r, cy - r, cx + r, cy + r), outline=(140, 96, 50, 90))
        o.ellipse((cx - r + 1, cy - r + 2, cx + r - 1, cy + r), outline=(140, 96, 50, 40))
    for _ in range(60):
        a, r = rng.uniform(0, 2 * math.pi), rng.uniform(0, 7)
        o.point((300 + r * math.cos(a), 182 + r * math.sin(a) * 0.6), fill=(90, 50, 20, rng.randint(40, 110)))
    o.ellipse((128, 170, 133, 174), fill=(40, 34, 52, 160))
    o.point((135, 172), fill=(40, 34, 52, 160))
    o.point((131, 176), fill=(40, 34, 52, 140))
    img.alpha_composite(over)

    # faint pencil all over: readings, sums, scraps of words, things struck out
    scrawl = Image.new("RGBA", img.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(scrawl)

    def pencil(alpha):
        return (90, 80, 70, alpha)

    def number(x, y, alpha):
        text = "".join(rng.choice("0123456789") for _ in range(rng.randint(2, 5)))
        if rng.random() < 0.3:
            text = text[:2] + ":" + text[2:]
        digits(scrawl, x, y, text, pencil(alpha))
        return x + len(text) * 4

    def word(x, y, alpha):
        """A scrawled word: a run of loops and strokes no one could read now."""
        n = rng.randint(4, 12)
        pts = [(x + i, y + 3 + rng.choice((-2, -1, 0, 1, 1, 2))) for i in range(n)]
        sd.line(pts, fill=pencil(alpha))
        return x + n + 3

    for x0 in (10, 162):
        # rows of readings down the outer edge of each page
        col = x0 + 140 if x0 == 162 else x0 + 1
        for y in range(14, 184, 7):
            if rng.random() < 0.8:
                digits(scrawl, col, y, rng.choice("0123456789"), pencil(rng.randint(40, 60)))
        # lines of half-erased working across the page
        y = 12
        while y < 182:
            x = x0 + 8 + rng.randint(0, 10)
            alpha = rng.randint(22, 42)
            while x < x0 + 136:
                if rng.random() < 0.45:
                    x = number(x, y, alpha) + 3
                else:
                    x = word(x, y, alpha)
                if rng.random() < 0.08:
                    break
            if rng.random() < 0.12:   # struck through
                sd.line(((x0 + 8, y + 2), (min(x, x0 + 140), y + 3)), fill=pencil(alpha + 25))
            y += rng.choice((6, 6, 12))
        # a sum worked down in the top corner, a little darker
        sx, sy = x0 + 100, 30
        for _ in range(3):
            number(sx, sy, 38)
            sy += 7
        sd.line(((sx - 2, sy - 1), (sx + 20, sy - 1)), fill=pencil(45))
        number(sx, sy + 1, 45)
    img.alpha_composite(scrawl)

    # the spine: shade into the fold, and its stitching
    shade = Image.new("RGBA", img.size, (0, 0, 0, 0))
    sh = ImageDraw.Draw(shade)
    for i in range(10):
        a = int(100 * (1 - i / 10) ** 1.5)
        sh.line(((160 - i, 8), (160 - i, 189)), fill=(60, 50, 30, a))
        sh.line(((161 + i, 8), (161 + i, 189)), fill=(60, 50, 30, a))
    img.alpha_composite(shade)
    d = ImageDraw.Draw(img)
    d.line(((160, 8), (160, 189)), fill=(70, 60, 44, 255))
    for y in range(14, 186, 12):
        d.line(((160, y), (160, y + 4)), fill=(200, 190, 160, 255))
    return img


# ---------------------------------------------------------------- the mage's notes

VIOLET = (52, 32, 86, 255)
VIOLET_FAINT = (90, 64, 130, 120)
GOLD_INK = (176, 128, 40, 255)


def mage_board(img, rng):
    """The back board, still on: violet leather under the right-hand pages, a tooled line round it."""
    d = ImageDraw.Draw(img)
    d.rounded_rectangle((157, 1, 318, 198), radius=7, fill=(74, 40, 108, 255))
    d.rectangle((157, 1, 166, 198), fill=(74, 40, 108, 255))   # square at the spine
    for _ in range(2200):
        x, y = rng.randrange(157, 319), rng.randrange(1, 199)
        p = img.getpixel((x, y))
        if p[3]:
            k = rng.uniform(0.8, 1.12)
            img.putpixel((x, y), tuple(min(255, int(c * k)) for c in p[:3]) + (255,))
    d.rounded_rectangle((160, 3, 316, 196), radius=5, outline=(122, 84, 160, 255))
    d.line(((157, 1), (157, 198)), fill=(46, 24, 70, 255))
    # worn through at the corners
    for (cx, cy) in ((316, 3), (316, 196)):
        for _ in range(40):
            a, r = rng.uniform(0, 2 * math.pi), rng.uniform(0, 4)
            img.putpixel((int(cx + r * math.cos(a)) - 1, int(cy + r * math.sin(a))), (150, 120, 96, 255))
    # the page block's edge, between the board and the page
    for i in range(2):
        d.rectangle((163 + i, 4 + i, 313 - i, 194 - i), fill=(200 - 14 * i, 186 - 14 * i, 146 - 14 * i, 255))


def torn_stubs(img, rng):
    """Where the leaves before were torn out: their stubs along the spine, ragged where they tore, one with a
    corner left of the page it was, and the end of a line of his violet writing on it."""
    d = ImageDraw.Draw(img)
    # (how far it reaches, where along the spine it tore least), back to front: the widest behind
    leaves = [(40, None), (20, 0.25), (13, 0.7), (9, 0.1), (5, 0.5)]
    for k, (reach, held) in enumerate(leaves):
        shade = 0.84 + 0.04 * k
        colour = tuple(int(c * shade) for c in (224, 208, 166)) + (255,)
        edge = []
        y = 7 + k
        while y <= 190 - k:
            along = (y - 7) / 183
            if held is None:   # a corner left of a page: wide at the top, torn away to a stub
                w = reach * max(0.12, 1.25 - along * 2.6)
            else:
                w = reach * max(0.25, 1 - abs(along - held) * 1.6)
            edge.append((157 - max(2, w + rng.uniform(-2, 2)), y))
            y += rng.randint(2, 4)
        d.polygon([(157, 7 + k)] + edge + [(157, 190 - k)], fill=colour)
        d.line(edge, fill=tuple(int(c * 0.78) for c in colour[:3]) + (255,))
    # the biggest scrap: what is left of three lines of writing, cut off by the tear
    for row, y in enumerate((20, 30, 40)):
        x = 157 - 22
        while x > 100:
            if img.getpixel((x - 2, y))[3] and img.getpixel((x, y))[:3] != (0, 0, 0):
                if (x + row * 3) % 9 < 7:
                    d.point((x, y + round(math.sin(x * 1.3 + row) * 1.2)), fill=VIOLET)
            x -= 1
    # a shadow from the pages over the stubs
    shade = Image.new("RGBA", img.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shade)
    for i in range(6):
        sd.line(((157 - i, 6), (157 - i, 191)), fill=(60, 36, 20, 70 - 11 * i))
    img.alpha_composite(shade)


def mage_book(first=False):
    """The mage's notes: what is left after the front cover was torn away with the pages before it. The back
    board is still on, violet leather, under the right-hand pages; on the left the leaves have no board.
    Heavy parchment, ragged at the edges, the stubs of torn-out leaves along the stitched spine, a ribbon,
    a scorch, and faint circles of old workings showing through. The first opening (first) has no left page:
    only the stubs of the leaves torn out before it (textures/gui/lore_mage_first.png)."""
    rng = random.Random(31)
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    mage_board(img, rng)
    rng = random.Random(31)
    paper = (226, 210, 168)
    for x0 in ((162,) if first else (8, 162)):
        for y in range(6, 192):
            for x in range(x0, x0 + 150):
                # ragged outer edges, top and bottom
                outer = x - x0 if x0 == 8 else x0 + 149 - x
                if outer < rng.randint(0, 3) or y - 6 < rng.randint(0, 2) or 191 - y < rng.randint(0, 2):
                    continue
                v = rng.random()
                c = paper if v > 0.12 else (214, 196, 152)
                img.putpixel((x, y), c + (255,))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    # age: darker toward the edges
    for i in range(12):
        a = int(70 * (1 - i / 12) ** 2)
        if not first:
            o.rectangle((8 + i, 6 + i, 157 - i, 191 - i), outline=(120, 80, 30, a))
        o.rectangle((162 + i, 6 + i, 311 - i, 191 - i), outline=(120, 80, 30, a))
    # faint circles of old workings, showing through from the other side
    for (cx, cy, r) in [(236, 92, 40)] if first else [(84, 100, 46), (236, 92, 40)]:
        for k in range(3):
            o.ellipse((cx - r + k * 6, cy - r + k * 6, cx + r - k * 6, cy + r - k * 6), outline=(90, 64, 130, 28))
        for k in range(8):
            a = k * math.pi / 4
            o.line(((cx + (r - 18) * math.cos(a), cy + (r - 18) * math.sin(a)),
                    (cx + r * math.cos(a), cy + r * math.sin(a))), fill=(90, 64, 130, 24))
    # a scorch in a corner
    for _ in range(300):
        a, r = rng.uniform(0, 2 * math.pi), rng.uniform(0, 14) ** 1.0
        o.point((302 + r * math.cos(a), 184 + r * math.sin(a) * 0.7), fill=(70, 40, 16, int(140 * (1 - r / 14))))
    img.alpha_composite(over)
    if first:
        torn_stubs(img, rng)
    d = ImageDraw.Draw(img)
    # the stubs of the torn-out leaves, along the spine on the left
    for k in range(0 if first else 6):
        x = 152 + k
        y = 8
        while y < 190:
            h = rng.randint(3, 9)
            if rng.random() < 0.8:
                d.line(((x, y), (x, y + h)), fill=(206 - k * 6, 188 - k * 6, 146 - k * 6, 255))
            y += h + rng.randint(0, 2)
    # the spine: stitches of thread
    d.line(((160, 6), (160, 191)), fill=(90, 66, 40, 255))
    d.line(((161, 6), (161, 191)), fill=(120, 92, 58, 255))
    for y in range(12, 188, 14):
        d.line(((158, y), (163, y + 2)), fill=(150, 40, 40, 255))
    # a violet ribbon hanging out at the bottom
    for y in range(180, 200):
        d.line(((200, y), (203, y)), fill=(96, 50, 140, 255))
    d.polygon(((200, 199), (203, 199), (201, 196)), fill=(0, 0, 0, 0))
    return img


def mage_wing_study():
    """One strut of the wings, drawn large, with the mage's runes and measures around it."""
    rng = random.Random(41)
    img = Image.new("RGBA", (128, 58), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # the strut: a rod bound along a carved column
    d.rectangle((20, 26, 108, 32), outline=VIOLET)
    for x in range(26, 104, 10):
        d.line(((x, 27), (x + 4, 31)), fill=VIOLET_FAINT)
    d.line(((18, 22), (110, 22)), fill=GOLD_INK)
    d.line(((18, 21), (110, 21)), fill=GOLD_INK)
    for x in (30, 64, 98):   # bindings
        d.rectangle((x - 2, 19, x + 2, 34), outline=VIOLET)
    # blades hanging from it, faint
    for k in range(7):
        x = 28 + k * 11
        dashed(d, (x, 34), (x + 6, 56 - k), VIOLET_FAINT, 2, 2)
    # where the sun goes in, and where it goes out
    for k in range(4):
        arrow(d, (10 + k * 4, 4), (24 + k * 6, 18), GOLD_INK)
    arrow(d, (110, 40), (124, 54), VIOLET)
    # runes and figures in the margin
    for k in range(6):
        x, y = rng.randint(4, 120), rng.choice((2, 4, 44, 48, 52))
        if 36 < y < 44:
            continue
        d.line(((x, y), (x + 2, y + 3), (x + 4, y), (x + 2, y + 5)), fill=VIOLET_FAINT)
    marker(img, 2, 26, 1)
    return img


def mage_drain():
    """How the wings hold their power: draining in flight, filling on the ground, against what
    the spell makes of it (the gold line)."""
    img = Image.new("RGBA", (124, 56), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.line(((8, 2), (8, 46), (120, 46)), fill=VIOLET)
    for a, b in ((30, 54), (84, 108)):   # time in the air, hatched
        for k in range(a, b, 4):
            d.line(((k, 4), (k - 4, 45)), fill=(90, 64, 130, 60))
    pts_plain, pts_spell = [], []
    plain = spell = 1.0
    for x in range(9, 120):
        flying = 30 <= x < 54 or 84 <= x < 108
        plain = max(0.0, plain - 0.045) if flying else min(1.0, plain + 0.03)
        spell = max(0.0, spell - 0.022) if flying else min(1.0, spell + 0.03)
        pts_plain.append((x, 45 - plain * 38))
        pts_spell.append((x, 45 - spell * 38))
    d.line(pts_plain, fill=VIOLET)
    d.line(pts_spell, fill=GOLD_INK)
    return img


def mage_sigil():
    """The spell, as a working: rings within rings, a wing at the heart, the sun drawn into it."""
    img = Image.new("RGBA", (96, 72), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = 48, 36
    for r, c in ((33, VIOLET), (28, VIOLET), (18, GOLD_INK)):
        d.ellipse((cx - r, cy - r, cx + r, cy + r), outline=c)
    for k in range(12):   # runes between the outer rings
        a = k * math.pi / 6
        x, y = cx + 30.5 * math.cos(a), cy + 30.5 * math.sin(a)
        d.line(((x - 1, y - 1), (x + 1, y + 1)), fill=VIOLET)
    pts = [(cx + 28 * math.cos(-math.pi / 2 + k * 4 * math.pi / 5), cy + 28 * math.sin(-math.pi / 2 + k * 4 * math.pi / 5))
           for k in range(6)]
    d.line(pts, fill=VIOLET_FAINT)
    # a wing at the heart: an arm and five blades
    d.line(((cx - 10, cy + 4), (cx + 2, cy - 8), (cx + 12, cy - 6)), fill=GOLD_INK)
    for k in range(5):
        d.line(((cx - 6 + k * 4, cy - 4 - k), (cx - 9 + k * 5, cy + 9)), fill=GOLD_INK)
    # the sun, drawn in from above
    d.ellipse((cx - 3, 0, cx + 3, 6), outline=GOLD_INK)
    dashed(d, (cx, 7), (cx, cy - 19), GOLD_INK, 2, 2)
    return img


def mage_rite():
    """The rite from above: the table in the middle with the book on it, a pedestal on each side
    bearing its offering (two nuggets, a cloud, a bottle of the rift's air), the sun over all, light running in."""
    img = Image.new("RGBA", (110, 63), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = 52, 31
    # the table, and the book on it
    d.rectangle((cx - 7, cy - 7, cx + 7, cy + 7), outline=VIOLET)
    d.rectangle((cx - 4, cy - 3, cx + 4, cy + 3), outline=GOLD_INK)
    d.line(((cx, cy - 3), (cx, cy + 3)), fill=GOLD_INK)
    marker(img, cx - 16, cy - 15, 1)
    pedestals = [(cx, cy - 25), (cx + 30, cy), (cx, cy + 25), (cx - 30, cy)]
    for i, (px, py) in enumerate(pedestals):
        d.ellipse((px - 6, py - 6, px + 6, py + 6), outline=VIOLET)
        dashed(d, (px + (cx - px) * 0.25, py + (cy - py) * 0.25), (px + (cx - px) * 0.7, py + (cy - py) * 0.7), GOLD_INK, 2, 2)
        if i in (0, 2):   # a nugget
            d.polygon(((px - 2, py + 1), (px, py - 2), (px + 2, py + 1)), outline=GOLD_INK)
        elif i == 1:      # a cloud
            d.arc((px - 4, py - 2, px, py + 2), 90, 270, fill=INK)
            d.arc((px - 2, py - 4, px + 2, py), 180, 360, fill=INK)
            d.arc((px, py - 2, px + 4, py + 2), 270, 90, fill=INK)
            d.line(((px - 2, py + 2), (px + 2, py + 2)), fill=INK)
        else:             # a bottle of the rift's air
            d.rectangle((px - 1, py - 4, px + 1, py - 3), outline=INK)
            d.ellipse((px - 3, py - 2, px + 3, py + 4), outline=INK)
            d.point((px, py + 1), fill=VIOLET)
    marker(img, cx + 36, cy - 14, 2)
    # the measure: from the table's edge to the pedestal, one to three blocks
    mx0, mx1, my = cx + 8, cx + 24, cy + 11
    d.line(((mx0, my), (mx1, my)), fill=INK)
    d.line(((mx0, my - 2), (mx0, my + 2)), fill=INK)
    d.line(((mx1, my - 2), (mx1, my + 2)), fill=INK)
    digits(img, mx0 + 3, my + 3, "1-3")
    # the sun over it
    d.ellipse((96, 2, 106, 12), outline=GOLD_INK)
    for k in range(8):
        a = k * math.pi / 4
        d.line(((101 + 7 * math.cos(a), 7 + 7 * math.sin(a)), (101 + 9 * math.cos(a), 7 + 9 * math.sin(a))), fill=GOLD_INK)
    return img


def mage_machine():
    """The machine, as the man drew it for him, badly: a great wheel of parts around a dark heart,
    pipes running into it from every side, nothing coming out."""
    rng = random.Random(43)
    img = Image.new("RGBA", (124, 72), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = 62, 38
    shaky_line(d, [(cx + 30 * math.cos(a / 20 * 2 * math.pi), cy + 26 * math.sin(a / 20 * 2 * math.pi)) for a in range(21)],
               INK, rng, 0.8)
    for k in range(10):   # teeth
        a = k / 10 * 2 * math.pi
        d.rectangle((cx + 31 * math.cos(a) - 2, cy + 27 * math.sin(a) - 2, cx + 31 * math.cos(a) + 2, cy + 27 * math.sin(a) + 2),
                    outline=INK)
    d.ellipse((cx - 11, cy - 10, cx + 11, cy + 10), fill=(30, 20, 30, 255))
    d.ellipse((cx - 6, cy - 5, cx + 6, cy + 5), fill=(70, 20, 40, 255))
    for k in range(6):   # pipes in from every side, arrows pointing in
        a = k / 6 * 2 * math.pi + 0.3
        arrow(d, (cx + 58 * math.cos(a), cy + 36 * math.sin(a)), (cx + 34 * math.cos(a), cy + 29 * math.sin(a)), PENCIL)
    # the mage's own mark over it: a question, as a circle and a stroke
    d.arc((104, 2, 118, 16), 200, 520, fill=VIOLET)
    d.line(((111, 16), (111, 19)), fill=VIOLET)
    d.point((111, 22), fill=VIOLET)
    return img


def ink_spill():
    """Laid over the last words of the notes: the hand jerked away, the pen dragged across the
    page and the ink went over everything."""
    rng = random.Random(47)
    img = Image.new("RGBA", (132, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    ink = (34, 20, 58)
    # the big blot, lumpy
    for _ in range(44):
        x, y, r = rng.randint(10, 100), rng.randint(12, 40), rng.randint(6, 13)
        d.ellipse((x - r, y - r * 0.8, x + r, y + r * 0.8), fill=ink + (255,))
    # splatters
    for _ in range(40):
        a, dist = rng.uniform(0, 2 * math.pi), rng.uniform(18, 50)
        x, y = 56 + dist * math.cos(a), 27 + dist * 0.55 * math.sin(a)
        r = rng.choice((0, 1, 1, 2))
        d.ellipse((x - r, y - r, x + r, y + r), fill=ink + (255,))
    # the pen dragged off to the edge of the page, and drips running down
    pts, x, y = [], 98, 30
    while x < 132:
        pts.append((x, y))
        x += rng.randint(3, 6)
        y += rng.randint(-3, 4)
    d.line(pts, fill=ink + (255,), width=2)
    for x in (18, 40, 62, 86):
        d.line(((x, 36), (x, 36 + rng.randint(8, 24))), fill=ink + (255,), width=2)
    return img


# ---------------------------------------------------------------- Volume I drawings

def crater():
    rng = random.Random(1)
    img = Image.new("RGBA", (124, 56), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    ground = []
    for x in range(124):
        if 38 <= x <= 86:
            y = 30 + math.sin((x - 38) / 48 * math.pi) * 18
        else:
            y = 30 - 6 * math.sin(x / 124 * math.pi * 2.2) ** 2
        ground.append((x, y))
    shaky_line(d, ground, INK, rng)
    # rock under the ground, hatched
    for x in range(0, 124, 5):
        top = ground[x][1] + 3
        d.line(((x, top), (x - 3, top + 6)), fill=FAINT)
    # veins of the metal through the crater wall
    for _ in range(7):
        x = rng.randint(34, 90)
        y = 32 + math.sin(max(0, min(48, x - 38)) / 48 * math.pi) * 18 + rng.randint(1, 5)
        pts = [(x, y)]
        for _ in range(3):
            x += rng.choice((-3, 3))
            y += rng.randint(1, 3)
            pts.append((x, y))
        d.line(pts, fill=SUN)
    # the light falling into it
    for dx in (-3, 0, 3):
        dashed(d, (62 + dx * 2, 0), (62 + dx, 44), SUN_FAINT)
    d.line(((58, 0), (62, 44)), fill=SUN)
    # a small figure at the rim for scale
    d.line(((20, 20), (20, 26)), fill=INK)
    d.ellipse((19, 17, 21, 19), outline=INK)
    d.line(((18, 29), (20, 26), (22, 29)), fill=INK)
    return img


def graph_glow():
    img = Image.new("RGBA", (124, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = 10, 10, 120, 52
    # night bands hatched
    for a, b in ((38, 66), (94, 120)):
        hatch(d, (a, y0, b, y1 - 1))
    axes(d, x0, y0 - 6, x1, y1)
    pts = []
    level = 0.05
    for x in range(x0 + 1, x1):
        night = 38 <= x < 66 or x >= 94
        level = level * 0.93 if night else min(1, level + 0.06)
        pts.append((x, y1 - 2 - level * (y1 - y0 - 6)))
    d.line(pts, fill=INK)
    return img


def graph_smelt():
    img = Image.new("RGBA", (100, 60), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    axes(d, 8, 4, 96, 48)
    d.rectangle((22, 12, 40, 47), outline=INK)
    hatch(d, (23, 13, 39, 46), SUN_FAINT, 3)
    for k in range(5):   # rays
        a = -math.pi / 2 + (k - 2) * 0.45
        d.line(((31 + 10 * math.cos(a), 10 + 10 * math.sin(a)), (31 + 14 * math.cos(a), 10 + 14 * math.sin(a))), fill=SUN)
    d.rectangle((62, 44, 80, 47), outline=INK)
    arrow(d, (44, 30), (58, 40), PENCIL)
    return img


def pedestal():
    """Front view: polished-focus-polished on top, a pillar under the focus, three polished stones as the base."""
    img = Image.new("RGBA", (132, 62), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    s = 13
    x0 = (132 - 3 * s) // 2
    rows = [(18, ["P", "F", "P"]), (18 + s, [None, "L", None]), (18 + 2 * s, ["P", "P", "P"])]
    for y, row in rows:
        for i, kind in enumerate(row):
            if kind is None:
                continue
            bx = x0 + i * s
            d.rectangle((bx, y, bx + s - 1, y + s - 1), outline=INK)
            if kind == "F":
                d.ellipse((bx + 4, y + 4, bx + s - 5, y + s - 5), outline=SUN)
                for k in range(8):
                    a = k * math.pi / 4
                    d.point((bx + s / 2 + 5 * math.cos(a), y + s / 2 + 5 * math.sin(a)), fill=SUN)
            elif kind == "L":
                d.line(((bx + 3, y + 1), (bx + 3, y + s - 2)), fill=PENCIL)
                d.line(((bx + s - 4, y + 1), (bx + s - 4, y + s - 2)), fill=PENCIL)
            else:
                d.line(((bx + 2, y + 2), (bx + 5, y + 2)), fill=FAINT)
    # the dull bar above, and the sun on it
    d.polygon(((x0 + 15, 11), (x0 + 27, 11), (x0 + 25, 8), (x0 + 17, 8)), outline=INK)
    d.ellipse((108, 2, 120, 14), outline=SUN)
    for k in range(8):
        a = k * math.pi / 4
        d.line(((114 + 8 * math.cos(a), 8 + 8 * math.sin(a)), (114 + 10 * math.cos(a), 8 + 10 * math.sin(a))), fill=SUN)
    dashed(d, (106, 12), (x0 + 30, 10), SUN_FAINT)
    # markers
    marker(img, x0 + 2 * s + 6, 2, 1)      # focus
    marker(img, x0 - 12, 20, 2)            # polished
    marker(img, x0 + 3 * s + 6, 18 + s + 3, 3)   # pillar
    marker(img, x0 - 12, 18 + 2 * s + 3, 4)      # base
    d.line(((x0 - 5, 24), (x0 + 3, 24)), fill=PENCIL)
    d.line(((x0 + 3 * s + 5, 18 + s + 7), (x0 + 2 * s, 18 + s + 7)), fill=PENCIL)
    d.line(((x0 - 5, 18 + 2 * s + 7), (x0 + 3, 18 + 2 * s + 7)), fill=PENCIL)
    d.line(((x0 + 2 * s + 6, 8), (x0 + 2 * s - 2, 20)), fill=PENCIL)
    return img


def create_works():
    """Millstone grinding sunstone, a mixer with water, a spout over the dull bar."""
    rng = random.Random(4)
    img = Image.new("RGBA", (132, 58), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # 1 millstone
    d.ellipse((4, 18, 30, 44), outline=INK)
    d.ellipse((13, 27, 21, 35), outline=PENCIL)
    d.rectangle((12, 6, 21, 14), outline=INK)
    arrow(d, (17, 15), (17, 20), PENCIL)
    for _ in range(14):
        d.point((rng.randint(10, 24), rng.randint(47, 52)), fill=SUN)
    marker(img, 2, 2, 1)
    arrow(d, (34, 40), (48, 40))
    # 2 mixer basin with water and whisk
    d.line(((52, 26), (54, 50), (78, 50), (80, 26)), fill=INK)
    for x in range(55, 78, 3):
        d.point((x, 36 + (x % 2)), fill=PENCIL)
    d.line(((66, 8), (66, 40)), fill=INK)
    d.line(((61, 40), (71, 40)), fill=INK)
    d.rectangle((60, 4, 72, 8), outline=INK)
    digits(img, 56, 52, "1:20")
    marker(img, 46, 2, 2)
    arrow(d, (82, 40), (96, 40))
    # 3 spout and the bar
    d.rectangle((102, 6, 122, 16), outline=INK)
    d.polygon(((108, 16), (116, 16), (113, 22), (111, 22)), outline=INK)
    for y in (26, 31):
        d.point((112, y), fill=SUN)
    d.polygon(((102, 46), (122, 46), (119, 40), (105, 40)), outline=INK)
    marker(img, 96, 2, 3)
    return img


def graph_charge():
    img = Image.new("RGBA", (124, 56), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = 10, 10, 120, 44
    for a, b in ((52, 78),):
        hatch(d, (a, y0, b, y1 - 1))
    axes(d, x0, y0 - 6, x1, y1)
    dashed(d, (x0, y0 + 2), (x1, y0 + 2), PENCIL)
    pts, level = [], 0.0
    for x in range(x0 + 1, x1):
        if not 52 <= x < 78:
            level = min(1.0, level + 1 / 64)
        pts.append((x, y1 - 2 - level * (y1 - y0 - 4)))
    d.line(pts, fill=SUN)
    return img


def ratio():
    """One measure of powder to twenty of water makes the golden liquor."""
    img = Image.new("RGBA", (124, 48), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.polygon(((6, 34), (22, 34), (14, 24)), outline=SUN)
    digits(img, 12, 38, "1")
    digits(img, 28, 26, "+")
    d.line(((38, 12), (40, 36), (62, 36), (64, 12)), fill=INK)
    for x in range(42, 62, 3):
        d.point((x, 20), fill=PENCIL)
    digits(img, 46, 40, "20")
    digits(img, 70, 22, "=")
    d.line(((84, 12), (86, 36), (108, 36), (110, 12)), fill=INK)
    hatch(d, (87, 18, 107, 35), SUN_FAINT, 3)
    return img


def graph_hardness():
    img = Image.new("RGBA", (124, 48), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.line(((54, 2), (54, 44)), fill=INK)
    # how long each lasts: iron, diamond, then solarium, which runs off the end of the scale
    for i, (length, colour) in enumerate(((16, PENCIL), (38, INK), (60, SUN))):
        y = 4 + i * 14
        if colour is SUN:
            d.line(((55, y), (55 + length, y)), fill=colour)
            d.line(((55, y + 7), (55 + length, y + 7)), fill=colour)
            d.line(((55, y), (55, y + 7)), fill=colour)
            hatch(d, (56, y + 1, 54 + length, y + 6), SUN_FAINT, 3)
            for k in range(3):   # and on, past the page
                d.line(((57 + length + k * 3, y + 1), (59 + length + k * 3, y + 3.5), (57 + length + k * 3, y + 6)), fill=colour)
        else:
            d.rectangle((55, y, 55 + length, y + 7), outline=colour)
    return img


def levitation():
    img = Image.new("RGBA", (100, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rectangle((40, 30, 60, 62), outline=INK)
    d.line(((44, 31), (44, 61)), fill=PENCIL)
    d.line(((56, 31), (56, 61)), fill=PENCIL)
    d.polygon(((38, 22), (62, 22), (59, 17), (41, 17)), outline=INK)
    # the gap, measured
    d.line(((68, 22), (68, 30)), fill=INK)
    d.line(((66, 22), (70, 22)), fill=INK)
    d.line(((66, 30), (70, 30)), fill=INK)
    d.line(((72, 26), (80, 26)), fill=PENCIL)
    d.ellipse((80, 23, 86, 29), outline=PENCIL)   # a fingertip, for the width
    for k in range(3):
        dashed(d, (50 - 8 + k * 8, 14), (50 - 12 + k * 12, 2), SUN_FAINT)
    return img


def wing_frame():
    """The frame as he dreamt it: four struts as wing bones, two binding bars, the heart."""
    rng = random.Random(7)
    img = Image.new("RGBA", (132, 84), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = 66, 44
    # the heart: a block held by four glowing stones
    d.rectangle((cx - 5, cy - 5, cx + 5, cy + 5), outline=INK)
    for dx, dy in ((0, -9), (0, 9), (-9, 0), (9, 0)):
        d.ellipse((cx + dx - 2, cy + dy - 2, cx + dx + 2, cy + dy + 2), outline=SUN)
    # binding bars to each side
    for s in (-1, 1):
        a, b = sorted((cx + s * 12, cx + s * 24))
        d.rectangle((a, cy - 2, b, cy + 2), outline=INK)
    # four struts: bones of the wings, a rod bound to a carved column
    for s in (-1, 1):
        for up in (-1, 1):
            ax, ay = cx + s * 24, cy + up * 4
            bx, by = cx + s * 60, cy + up * 32 - 6
            shaky_line(d, [(ax, ay), (bx, by)], INK, rng, 0.3)
            # the column it is bound to, drawn alongside
            mx, my = (ax + bx) / 2, (ay + by) / 2
            nx, ny = -(by - ay), (bx - ax)
            ln = math.hypot(nx, ny)
            nx, ny = nx / ln * 3, ny / ln * 3
            d.line(((ax + (bx - ax) * 0.25 + nx, ay + (by - ay) * 0.25 + ny),
                    (ax + (bx - ax) * 0.75 + nx, ay + (by - ay) * 0.75 + ny)), fill=PENCIL)
            for t in (0.3, 0.5, 0.7):
                px, py = ax + (bx - ax) * t, ay + (by - ay) * t
                d.line(((px, py), (px + nx, py + ny)), fill=PENCIL)
    # the blades he imagined hanging from it, faintly
    for s in (-1, 1):
        for k in range(6):
            ax = cx + s * (30 + k * 5)
            ay = cy - 22 + k * 3
            dashed(d, (ax, ay), (ax + s * 4, ay + 26 - k * 2), FAINT, 2, 2)
    marker(img, cx + 40, cy - 32, 1)
    marker(img, cx - 2, cy + 14, 2)
    marker(img, cx + 14, cy - 12, 3)
    return img


def winged_pig():
    img = Image.new("RGBA", (112, 56), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # the flight: a smooth loop
    pts = [(8 + t * 1.0, 46 - 18 * math.sin(t / 20) - 6 * math.sin(t / 7)) for t in range(0, 60)]
    for a, b in zip(pts[::3], pts[1::3]):
        d.line((a, b), fill=PENCIL)
    # the pig
    x, y = 70, 26
    d.rounded_rectangle((x, y, x + 26, y + 14), radius=4, outline=INK)
    d.rectangle((x + 26, y + 3, x + 32, y + 11), outline=INK)
    d.rectangle((x + 32, y + 5, x + 34, y + 9), outline=INK)
    for lx in (x + 3, x + 20):
        d.line(((lx, y + 14), (lx, y + 19)), fill=INK)
        d.line(((lx + 3, y + 14), (lx + 3, y + 19)), fill=INK)
    d.point((x + 29, y + 6), fill=INK)
    # its wing, of blades
    d.line(((x + 12, y + 2), (x + 4, y - 14)), fill=SUN)
    for k in range(5):
        d.line(((x + 4 + k * 2, y - 14 + k * 3), (x - 8 + k * 3, y - 6 + k * 3)), fill=SUN)
    return img


def blade_section():
    img = Image.new("RGBA", (112, 56), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.polygon(((10, 28), (40, 6), (102, 22), (102, 34), (40, 50)), outline=INK)
    hatch(d, (12, 8, 100, 48), SUN_FAINT, 4)
    d.polygon(((22, 28), (42, 14), (90, 24), (90, 32), (42, 42)), fill=(240, 228, 200, 255), outline=INK)
    d.ellipse((40, 22, 66, 34), outline=INK)            # bone
    d.ellipse((44, 25, 62, 31), outline=PENCIL)
    for k in range(4):                                  # sinew
        d.arc((66 + k * 4, 20, 80 + k * 4, 36), 200, 340, fill=(150, 60, 50, 220))
    marker(img, 2, 2, 1)
    d.line(((8, 10), (24, 18)), fill=PENCIL)
    marker(img, 50, 44, 2)
    d.line(((53, 43), (53, 35)), fill=PENCIL)
    marker(img, 96, 42, 3)
    d.line(((96, 42), (84, 32)), fill=PENCIL)
    return img


def family_tree():
    img = Image.new("RGBA", (124, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def pig(x, y, size, winged):
        d.rounded_rectangle((x, y, x + size, y + size * 0.55), radius=2, outline=INK)
        if winged:
            d.line(((x + size * 0.4, y), (x + size * 0.1, y - size * 0.45)), fill=SUN)
            d.line(((x + size * 0.1, y - size * 0.45), (x + size * 0.45, y - size * 0.15)), fill=SUN)

    pig(30, 10, 20, True)
    pig(74, 10, 20, False)
    d.line(((40, 22), (40, 28), (84, 28), (84, 22)), fill=INK)
    d.line(((62, 28), (62, 36)), fill=INK)
    d.line(((14, 36), (110, 36)), fill=INK)
    for i in range(5):
        x = 10 + i * 22
        d.line(((x + 5, 36), (x + 5, 46)), fill=INK)
        pig(x, 48, 11, True)
    return img


def graph_flight():
    rng = random.Random(9)
    img = Image.new("RGBA", (124, 56), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    axes(d, 6, 2, 84, 52)
    d.line([(7 + t, 16 + 5 * math.sin(t / 9)) for t in range(0, 76)], fill=SUN)
    pts, y = [], 40.0
    for t in range(0, 76, 3):
        y = max(26, min(50, y + rng.uniform(-6, 6)))
        pts.append((7 + t, y))
    d.line(pts, fill=INK)
    return img


def sun_scribble():
    """Drawn over and over, harder each time."""
    rng = random.Random(13)
    img = Image.new("RGBA", (112, 72), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = 56, 36
    for k in range(9):
        r = 12 + k * 1.3
        pts = []
        for i in range(40):
            a = i / 39 * 2 * math.pi + k
            rr = r + rng.uniform(-1.5, 1.5)
            pts.append((cx + rr * math.cos(a), cy + rr * 0.9 * math.sin(a)))
        d.line(pts, fill=MAD if k % 3 == 0 else INK)
    for i in range(16):
        a = i / 16 * 2 * math.pi + rng.uniform(-0.1, 0.1)
        r0, r1 = 26, 32 + rng.uniform(0, 8)
        d.line(((cx + r0 * math.cos(a), cy + r0 * 0.9 * math.sin(a)),
                (cx + r1 * math.cos(a), cy + r1 * 0.9 * math.sin(a))), fill=INK)
    for _ in range(4):   # scored through
        y = rng.randint(10, 62)
        d.line(((rng.randint(0, 20), y), (rng.randint(92, 111), y + rng.randint(-8, 8))), fill=MAD, width=1)
    return img


# Book 3, the miner's notebook: written in pencil; solarium dust rubbed off on everything.
GRAPHITE = (64, 64, 72, 235)
GRAPHITE_FAINT = (64, 64, 72, 110)
SOLARIUM_DUST = (236, 150, 40)


def solarium_marks(o, rng, cx, cy, spread, count):
    """A smear of solarium dust: orange specks thick in the middle, a few bright glints."""
    for _ in range(count):
        a, r = rng.uniform(0, 2 * math.pi), abs(rng.gauss(0, spread))
        x, y = cx + r * math.cos(a), cy + r * math.sin(a) * 0.6
        bright = rng.random() < 0.08
        c = (255, 226, 140) if bright else SOLARIUM_DUST
        o.point((x, y), fill=c + (rng.randint(150, 230) if bright else rng.randint(40, 110),))


def miner_book():
    """The miner's notebook: a cheap pocket notebook carried down the shafts. Card covers worn
    through to grey at the corners, ruled paper gone yellow, grubby thumbprints, a dog-eared
    corner, a water stain, and orange solarium dust rubbed into it everywhere it was handled."""
    rng = random.Random(53)
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # card covers, scuffed and worn through at the corners
    d.rounded_rectangle((0, 0, 319, 199), radius=3, fill=(78, 62, 48, 255))
    for _ in range(5000):
        x, y = rng.randrange(320), rng.randrange(200)
        p = img.getpixel((x, y))
        if p[3]:
            k = rng.uniform(0.75, 1.2)
            img.putpixel((x, y), tuple(min(255, int(c * k)) for c in p[:3]) + (255,))
    for cx, cy in ((0, 0), (319, 0), (0, 199), (319, 199)):
        for y in range(200):
            for x in range(320):
                dist = abs(x - cx) + abs(y - cy)
                if dist < 12 + rng.randint(0, 3):
                    img.putpixel((x, y), (120, 112, 100, 255) if dist > 4 else (0, 0, 0, 0))
    # page block
    for i in range(3):
        d.rectangle((8 + i, 9 + i, 311 - i, 192 - i), fill=(190 - 14 * i, 178 - 14 * i, 140 - 14 * i, 255))
    paper = (228, 218, 186)
    for x0 in (10, 162):
        for y in range(8, 190):
            for x in range(x0, x0 + 148):
                v = rng.random()
                c = paper if v > 0.12 else (216, 204, 168)
                img.putpixel((x, y), c + (255,))
    # the dog-eared top corner of the right page, folded over
    for k in range(12):
        for j in range(12 - k):
            img.putpixel((309 - j, 8 + k), (0, 0, 0, 0))
    d.polygon(((297, 8), (309, 20), (297, 20)), fill=(206, 194, 156, 255), outline=(150, 136, 100, 255))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    # ruled lines, a little crooked, and a margin
    for x0 in (10, 162):
        for y in range(20, 190, 10):
            o.line(((x0, y), (x0 + 147, y + rng.choice((0, 0, 1)))), fill=(110, 130, 160, 55))
        o.line(((x0 + 8, 8), (x0 + 8, 189)), fill=(170, 80, 70, 70))
    # age: darker towards the edges, and along the fold
    for i in range(10):
        a = int(60 * (1 - i / 10) ** 2)
        o.rectangle((10 + i, 8 + i, 157 - i, 189 - i), outline=(110, 80, 30, a))
        o.rectangle((162 + i, 8 + i, 309 - i, 189 - i), outline=(110, 80, 30, a))
        o.line(((160 - i, 8), (160 - i, 189)), fill=(60, 44, 24, int(90 * (1 - i / 10))))
        o.line(((161 + i, 8), (161 + i, 189)), fill=(60, 44, 24, int(90 * (1 - i / 10))))
    # grubby thumbprints: rings of grey
    for (cx, cy) in ((30, 176), (290, 172), (150, 30)):
        for r in range(2, 9, 2):
            o.ellipse((cx - r, cy - r * 1.3, cx + r, cy + r * 1.3), outline=(70, 60, 50, 45))
    # a water stain
    o.ellipse((196, 120, 236, 150), outline=(140, 110, 70, 70))
    o.ellipse((198, 122, 234, 148), outline=(140, 110, 70, 30))
    # solarium dust, rubbed in everywhere it was handled; a long smear across the left page
    for (cx, cy, spread, count) in ((24, 150, 9, 260), (296, 40, 7, 180), (140, 184, 6, 140), (250, 186, 8, 160),
                                    (176, 24, 5, 90)):
        solarium_marks(o, rng, cx, cy, spread, count)
    for t in range(60):
        solarium_marks(o, rng, 30 + t * 1.6, 60 + t * 0.5, 2.5, 6)
    img.alpha_composite(over)
    d = ImageDraw.Draw(img)
    d.line(((160, 8), (160, 189)), fill=(70, 54, 36, 255))
    # two rusty staples in the fold
    for y in (50, 146):
        d.line(((160, y), (161, y)), fill=(120, 90, 60, 255))
        d.line(((160, y + 6), (161, y + 6)), fill=(120, 90, 60, 255))
    return img


def miner_tool():
    """The tool he was handed, drawn from memory and not well: a long handle, a pick's point on
    one side of the head, an axe's blade on the other, a shovel's blade on top."""
    rng = random.Random(61)
    img = Image.new("RGBA", (120, 60), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # the handle, two wobbly lines
    shaky_line(d, [(58, 56), (60, 24)], GRAPHITE, rng, 0.5)
    shaky_line(d, [(62, 56), (63, 24)], GRAPHITE, rng, 0.5)
    # the head across the top of the handle
    shaky_line(d, [(44, 22), (78, 22)], GRAPHITE, rng, 0.4)
    shaky_line(d, [(44, 26), (78, 26)], GRAPHITE, rng, 0.4)
    # pick: a long curved point to the left
    shaky_line(d, [(44, 22), (34, 24), (24, 30), (18, 36)], GRAPHITE, rng, 0.4)
    shaky_line(d, [(44, 26), (32, 28), (18, 36)], GRAPHITE, rng, 0.4)
    # axe: a broad blade to the right
    shaky_line(d, [(78, 22), (86, 14), (90, 22), (90, 30), (86, 38), (78, 26)], GRAPHITE, rng, 0.4)
    # shovel: a rounded blade on top
    shaky_line(d, [(58, 22), (58, 16), (52, 12), (54, 4), (61, 1), (68, 4), (70, 12), (64, 16), (64, 22)], GRAPHITE, rng, 0.4)
    # gone over again, harder, where he was unsure
    shaky_line(d, [(86, 14), (90, 22)], GRAPHITE, rng, 0.6)
    # little arrows to each part (named by the book's labels)
    arrow(d, (12, 46), (20, 37), GRAPHITE_FAINT)
    arrow(d, (104, 44), (91, 33), GRAPHITE_FAINT)
    arrow(d, (88, 6), (71, 6), GRAPHITE_FAINT)
    # orange dust where his fingers were
    o = Image.new("RGBA", img.size, (0, 0, 0, 0))
    solarium_marks(ImageDraw.Draw(o), rng, 60, 46, 4, 50)
    img.alpha_composite(o)
    return img


def miner_sphere():
    """The sphere as they dug it out: a great black ball, scribbled over hard, in the hollow they
    cleared around it, two little men beside it for size."""
    rng = random.Random(67)
    img = Image.new("RGBA", (112, 62), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy, r = 56, 30, 24
    # the hollow around it
    shaky_line(d, [(4, 58), (8, 40), (14, 20), (26, 6), (56, 2), (86, 6), (98, 20), (104, 40), (108, 58)], GRAPHITE_FAINT, rng, 0.8)
    shaky_line(d, [(2, 59), (110, 59)], GRAPHITE, rng, 0.5)
    # the ball, filled in hard, then scribbled black
    d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(52, 52, 60, 235))
    for _ in range(900):
        a, rr = rng.uniform(0, 2 * math.pi), r * math.sqrt(rng.random())
        x, y = cx + rr * math.cos(a), cy + rr * math.sin(a)
        d.point((x, y), fill=(40, 40, 46, rng.randint(150, 255)))
    d.ellipse((cx - r, cy - r, cx + r, cy + r), outline=GRAPHITE)
    for k in range(10):   # hard scribble strokes over it
        y = cy - r + 4 + k * 4.4
        half = math.sqrt(max(0, r * r - (y - cy) ** 2)) - 2
        d.line(((cx - half, y), (cx + half, y + rng.uniform(-1, 1))), fill=(30, 30, 36, 255))
    # two little men for size
    for mx in (16, 96):
        d.ellipse((mx - 2, 40, mx + 2, 44), outline=GRAPHITE)
        d.line(((mx, 44), (mx, 52)), fill=GRAPHITE)
        d.line(((mx, 52), (mx - 3, 58)), fill=GRAPHITE)
        d.line(((mx, 52), (mx + 3, 58)), fill=GRAPHITE)
        d.line(((mx - 3, 47), (mx + 3, 47)), fill=GRAPHITE)
    return img


def solarium_smudge():
    """A smear of solarium dust across the lines just written, where a dusty hand dragged over
    them: orange and glinting, thin enough that the words still read through."""
    rng = random.Random(71)
    img = Image.new("RGBA", (132, 40), (0, 0, 0, 0))
    o = ImageDraw.Draw(img)
    for t in range(110):
        solarium_marks(o, rng, 8 + t * 1.05, 26 - t * 0.12 + math.sin(t / 9) * 3, 3.5, 9)
    for (cx, cy) in ((24, 30), (40, 28)):   # the fingertips that left it
        solarium_marks(o, rng, cx, cy, 3, 40)
    return img


# Book 4, the last survivor's notes: written in soot ink on whatever paper was left.
SOOT = (46, 42, 38, 240)
SOOT_FAINT = (46, 42, 38, 110)
DULL = (122, 96, 68, 255)


def survivor_book():
    """The last survivor's notes: boards cut from a crate, sewn with cord; the pages scavenged, the
    left one greyer than the right, buckled by damp, sooty at the edges, one tear sewn shut."""
    rng = random.Random(83)
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # two weathered boards, grain along them
    d.rounded_rectangle((0, 0, 319, 199), radius=2, fill=(96, 88, 78, 255))
    for y in range(200):
        row = rng.uniform(0.78, 1.1)
        for x in range(320):
            if img.getpixel((x, y))[3]:
                k = row * rng.uniform(0.94, 1.06)
                img.putpixel((x, y), (int(96 * k), int(88 * k), int(78 * k), 255))
    for y in (66, 133):   # gaps between the slats
        d.line(((0, y), (319, y)), fill=(44, 38, 32, 255))
    for i in range(3):
        d.rectangle((8 + i, 9 + i, 311 - i, 192 - i), fill=(176 - 14 * i, 166 - 14 * i, 142 - 14 * i, 255))
    for x0, paper, speck in ((10, (214, 207, 186), (200, 192, 170)), (162, (224, 212, 182), (210, 196, 164))):
        for y in range(8, 190):
            for x in range(x0, x0 + 148):
                img.putpixel((x, y), (paper if rng.random() > 0.12 else speck) + (255,))
    # ragged outer edges
    for y in range(8, 190):
        for k in range(rng.choice((0, 0, 0, 1, 2))):
            img.putpixel((10 + k, y), (150, 138, 114, 255))
        for k in range(rng.choice((0, 0, 0, 1, 2))):
            img.putpixel((309 - k, y), (150, 138, 114, 255))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    # soot and age towards the edges, the fold
    for i in range(12):
        a = int(70 * (1 - i / 12) ** 2)
        o.rectangle((10 + i, 8 + i, 157 - i, 189 - i), outline=(50, 44, 36, a))
        o.rectangle((162 + i, 8 + i, 309 - i, 189 - i), outline=(50, 44, 36, a))
    img.alpha_composite(over)
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))   # the fold on a layer of its own, over the soot
    o = ImageDraw.Draw(over)
    for i in range(12):
        o.line(((160 - i, 8), (160 - i, 189)), fill=(50, 40, 28, int(100 * (1 - i / 12))))
        o.line(((161 + i, 8), (161 + i, 189)), fill=(50, 40, 28, int(100 * (1 - i / 12))))
    img.alpha_composite(over)
    # tide marks, where damp crept in from the corners
    for (cx, cy, r) in ((10, 189, 44), (309, 8, 36), (309, 189, 26)):
        layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
        for y in range(8, 190):
            for x in range(10, 310):
                wave = r + 3 * math.sin(math.atan2(y - cy, x - cx) * 9)
                dist = math.hypot(x - cx, y - cy)
                if dist < wave:
                    layer.putpixel((x, y), (120, 104, 66, 64 if wave - dist < 1.4 else 20))
        img.alpha_composite(layer)
    d = ImageDraw.Draw(img)
    # a tear at the foot of the right page, sewn shut
    tear = [(262, 189), (264, 186), (263, 183), (266, 180)]
    d.line(tear, fill=(110, 96, 72, 255))
    for x, y in ((263, 187), (264, 183)):
        d.line(((x - 2, y), (x + 2, y - 1)), fill=(96, 50, 40, 255))
    d.line(((160, 8), (160, 189)), fill=(60, 48, 34, 255))
    for y in range(22, 182, 26):   # cord through the fold
        d.line(((160, y), (160, y + 9)), fill=(168, 146, 104, 255))
        d.line(((161, y), (161, y + 9)), fill=(116, 96, 62, 255))
    return img


def note_sheet():
    """The note from the sword's handle: one sheet, folded many times, its lower corner torn away, and
    a hole burnt right through it where the people's name stood (beside the note's third text
    element, see V0 in make_lore_pages.py; what is behind the note shows through)."""
    rng = random.Random(107)
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    hx, hy, hw, hh = 192, 56, 27, 10   # the hole: middle and half sizes

    def edge(x, y):
        """How far inside the paper (px): below 0 there is none."""
        ragged = math.sin(x * 0.9) * 0.6 + math.sin(y * 0.7) * 0.6
        sides = min(x - 84, 236 - x, y - 4, 196 - y) + ragged
        torn = ((236 - x) + (196 - y) * 1.1 - 26) * 0.7 + math.sin((x - y) * 0.6) * 1.2
        a = math.atan2((y - hy) / hh, (x - hx) / hw)
        r = math.hypot((x - hx) / hw, (y - hy) / hh)
        hole = (r - 1 - 0.08 * math.sin(a * 5) - 0.06 * math.sin(a * 11 + 1)) * hh
        return min(sides, torn), hole

    for y in range(200):
        for x in range(320):
            out, hole = edge(x, y)
            if out < 0 or hole < 0:
                continue
            c = (228, 214, 180) if rng.random() > 0.12 else (216, 200, 164)
            k = 1 - 0.16 * max(0, 1 - out / 7)
            # the folds: three across, one down, each with a lit and a shaded side
            for f, at in ((y, 52), (y, 100), (y, 148), (x, 160)):
                k *= 0.9 if f == at else 1.05 if f == at + 1 else 1
            if (x // 76 + y // 48) % 2:
                k *= 0.97
            c = tuple(min(255, int(v * k)) for v in c)
            near = hole + rng.uniform(-0.6, 0.6)   # singed round the hole
            if near < 1.2:
                c = (52, 34, 24)
            elif near < 2.6:
                c = (116, 80, 50)
            elif near < 4.5:
                c = tuple(int(v * 0.84) for v in c)
            elif out < 1:
                c = (150, 126, 92)
            img.putpixel((x, y), c + (255,))
    return img


def note_back():
    """The note turned over: the same sheet the other way round, hole, tear and all."""
    sheet = note_sheet().crop((0, 0, 320, 200)).transpose(Image.FLIP_LEFT_RIGHT)
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    img.paste(sheet, (0, 0))
    return img


def note_sigil():
    """The spell on the note, as the mage drew it: rings, runes between them, and at the heart an eye
    reading a line."""
    img = Image.new("RGBA", (58, 58), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    c = 28.5
    for r, colour in ((27, VIOLET), (21, VIOLET), (13, GOLD_INK)):
        d.ellipse((c - r, c - r, c + r, c + r), outline=colour)
    for k in range(14):
        a = k * math.pi / 7
        x, y = c + 24 * math.cos(a), c + 24 * math.sin(a)
        d.line(((x - 1, y - 1), (x + 1, y + 1)) if k % 2 else ((x, y - 1), (x, y + 1)), fill=VIOLET)
    for k in range(6):
        a = k * math.pi / 3
        d.line(((c + 13 * math.cos(a), c + 13 * math.sin(a)), (c + 21 * math.cos(a), c + 21 * math.sin(a))), fill=VIOLET_FAINT)
    d.line([(c + x, c - 5 * math.cos(x / 9 * math.pi / 2)) for x in range(-9, 10)], fill=VIOLET)
    d.line([(c + x, c + 5 * math.cos(x / 9 * math.pi / 2)) for x in range(-9, 10)], fill=VIOLET)
    d.ellipse((c - 2, c - 2, c + 2, c + 2), fill=GOLD_INK, outline=VIOLET)
    return img


# ---------------------------------------------------------------- the library shelf, the note's button

# Where things are on textures/gui/library.png; client/lore/LibraryScreen.java has the same numbers.
CABINET = (150, 124)
SPINES = {1: (20, 70), 2: (18, 62), 3: (14, 52), 4: (22, 72)}   # each in a 24x80 cell at (24 * (n - 1), 128), feet down
NOTE_AT, NOTE_SIZE = (100, 128), (32, 48)
NOTE_PIN = (6, 4)   # the pin through the note's corner, in the note's cell; LibraryScreen draws it alone too


def pin(img, x, y):
    """A brass tack's round head, 4x4 with (x, y) its upper-left middle pixel, lit from the top left,
    with its little shadow down and right."""
    for dx, dy in ((3, 1), (3, 2), (2, 3), (1, 3), (3, 3)):
        img.alpha_composite(Image.new("RGBA", (1, 1), (20, 12, 6, 120)), (x + dx, y + dy))
    head = (".hh.", "hLMr", "MMrd", ".dd.")
    colours = {"h": (214, 172, 84), "L": (252, 230, 160), "M": (196, 150, 62), "r": (140, 98, 36),
               "d": (78, 52, 20)}
    for dy, row in enumerate(head):
        for dx, ch in enumerate(row):
            if ch in colours:
                img.putpixel((x - 1 + dx, y - 1 + dy), colours[ch] + (255,))


def wood(img, box, colour, rng, along=True):
    """Planks with their grain: along (rows) or up (columns)."""
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        for x in range(x0, x1):
            line = (y if along else x)
            k = (0.9 + 0.2 * math.sin(line * 1.7 + math.sin((x if along else y) * 0.08) * 3)) * rng.uniform(0.95, 1.05)
            img.putpixel((x, y), tuple(min(255, int(c * k)) for c in colour) + (255,))


def library_sheet():
    rng = random.Random(163)
    img = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    w, h = CABINET
    # the back, boards standing up, dark with age; then the frame round it, and the shelf
    wood(img, (0, 0, w, h), (62, 42, 26), rng, False)
    for x in range(14, w, 16):
        d.line(((x, 0), (x, h)), fill=(36, 24, 14, 255))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    for i in range(14):   # shadow in under the top and down the sides
        a = int(150 * (1 - i / 14) ** 2)
        o.line(((8, 10 + i), (w - 9, 10 + i)), fill=(10, 6, 2, a))
        o.line(((8 + i, 10), (8 + i, 104)), fill=(10, 6, 2, a // 2))
        o.line(((w - 9 - i, 10), (w - 9 - i, 104)), fill=(10, 6, 2, a // 2))
    img.alpha_composite(over)
    wood(img, (0, 0, w, 10), (132, 92, 54), rng)
    wood(img, (0, 0, 8, h), (122, 84, 48), rng, False)
    wood(img, (w - 8, 0, w, h), (122, 84, 48), rng, False)
    wood(img, (8, 104, w - 8, 112), (140, 98, 58), rng)   # the shelf the books stand on
    wood(img, (0, 112, w, h), (118, 80, 46), rng)
    d = ImageDraw.Draw(img)
    for box in ((0, 0, w - 1, 9), (0, 0, 7, h - 1), (w - 8, 0, w - 1, h - 1), (8, 104, w - 9, 111), (0, 112, w - 1, h - 1)):
        d.rectangle(box, outline=(46, 30, 16, 255))
    d.line(((9, 105), (w - 10, 105)), fill=(176, 130, 82, 255))
    d.line(((1, 1), (w - 2, 1)), fill=(170, 124, 78, 255))
    for (x, y) in ((3, 4), (w - 5, 4), (3, h - 6), (w - 5, h - 6), (3, 60), (w - 5, 60)):   # nails
        d.rectangle((x, y, x + 1, y + 1), fill=(34, 34, 38, 255))
    # cobwebs in the top corners, dust along the shelf
    for cx, sx in ((8, 1), (w - 9, -1)):
        for k in range(5):
            a = k * math.pi / 8
            d.line(((cx, 10), (cx + sx * 16 * math.cos(a), 10 + 16 * math.sin(a))), fill=(200, 200, 200, 90))
        for r in (5, 10, 15):
            d.line([(cx + sx * r * math.cos(k * math.pi / 8), 10 + r * math.sin(k * math.pi / 8)) for k in range(5)],
                   fill=(200, 200, 200, 70))
    for _ in range(140):
        img.putpixel((rng.randint(9, w - 10), rng.randint(101, 103)), (170, 150, 120, rng.randint(40, 110)))

    for n, (sw, sh) in SPINES.items():
        x0, y0 = 24 * (n - 1) + (24 - sw) // 2, 128 + 80 - sh
        spine = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
        s = ImageDraw.Draw(spine)
        if n == 1:   # cloth, leather at head and foot, a label, the pencil's end above
            wood(spine, (0, 0, sw, sh), (72, 80, 64), rng, False)
            for y0_, y1_ in ((0, 7), (sh - 7, sh)):
                s.rectangle((0, y0_, sw - 1, y1_ - 1), fill=(96, 62, 36, 255))
            s.rectangle((3, 16, sw - 4, 34), fill=(228, 220, 196, 255), outline=(150, 120, 84, 255))
            for y in (21, 25, 29):
                s.line(((5, y), (sw - 6 - (y % 3), y)), fill=(110, 96, 80, 255))
            for x in (2, sw - 3):
                s.line(((x, 7), (x, sh - 8)), fill=(58, 64, 50, 255))
        elif n == 2:   # loose leaves, edge on, stitched with red thread, a violet ribbon
            for y in range(sh):
                c = (226, 210, 168) if y % 3 else (196, 176, 132)
                inset = rng.choice((0, 0, 0, 1, 2))
                s.line(((inset, y), (sw - 1 - rng.choice((0, 0, 1, 2)), y)), fill=c + (255,))
            for y in range(3, sh - 2, 5):
                s.line(((sw // 2 - 2, y), (sw // 2 + 2, y + 2)), fill=(150, 40, 40, 255))
            s.line(((sw - 5, 0), (sw - 5, sh - 1)), fill=(110, 60, 160, 255))
        elif n == 3:   # brown card, worn pale, staples, solarium dust
            wood(spine, (0, 0, sw, sh), (96, 74, 54), rng, False)
            for y in (0, 1, sh - 2, sh - 1):
                s.line(((0, y), (sw - 1, y)), fill=(146, 128, 106, 255))
            for y in (12, sh - 14):
                s.line(((sw // 2 - 2, y), (sw // 2 + 2, y)), fill=(170, 150, 120, 255))
            for _ in range(14):
                spine.putpixel((rng.randrange(sw), rng.randrange(sh)), (236, 150, 40, 255))
        else:   # the edges of crate boards, cord round them twice
            wood(spine, (0, 0, sw, sh), (108, 98, 86), rng)
            for y in (0, 24, 48, sh - 1):
                s.line(((0, y), (sw - 1, y)), fill=(44, 36, 30, 255))
            for y in (14, 56):
                for k in range(3):
                    s.line(((0, y + k), (sw - 1, y + k)), fill=(200, 172, 116, 255) if k < 2 else (124, 100, 62, 255))
        s.rectangle((0, 0, sw - 1, sh - 1), outline=(28, 20, 14, 255))
        if n == 2:   # its ragged edges have no line round them
            for y in range(sh):
                for x in (0, sw - 1):
                    if rng.random() < 0.5:
                        spine.putpixel((x, y), (0, 0, 0, 0))
        img.alpha_composite(spine, (x0, y0))
        if n == 1:   # the pencil, sticking up behind
            d.line(((x0 + sw - 6, y0 - 4), (x0 + sw - 6, y0)), fill=(214, 170, 60, 255))
            d.point((x0 + sw - 6, y0 - 5), fill=(200, 120, 116, 255))

    # the note, pinned through its top-left corner to the cabinet's side, swung a little by its weight
    nx, ny = NOTE_AT
    px, py = nx + NOTE_PIN[0], ny + NOTE_PIN[1]
    angle = 9
    note = note_sheet().crop((84, 4, 237, 197)).resize((24, 32), Image.LANCZOS)
    turned = note.rotate(-angle, Image.BICUBIC, expand=True)
    # where the sheet's top-left corner lands once turned, a pixel and a half in from it
    a = math.radians(angle)
    lx, ly = -12 + 1.5, -16 + 1.5
    cx = turned.width / 2 + lx * math.cos(a) - ly * math.sin(a)
    cy = turned.height / 2 + lx * math.sin(a) + ly * math.cos(a)
    img.alpha_composite(turned, (round(px - cx), round(py - cy)))
    pin(img, px, py)
    return img


def note_button():
    """The note's "Turn over" button, as the lore section's banner: night sky, stars, a gold rim; lit when pointed at."""
    rng = random.Random(167)
    img = Image.new("RGBA", (90, 32), (0, 0, 0, 0))
    for state in (0, 1):
        y0 = state * 16
        for y in range(16):
            for x in range(90):
                k = 1 - abs(y - 7.5) / 20
                base = (52, 30, 84) if state else (34, 20, 58)
                img.putpixel((x, y0 + y), tuple(int(c * k) for c in base) + (255,))
        for _ in range(26 if state else 16):
            img.putpixel((rng.randint(2, 87), y0 + rng.randint(2, 13)), (255, 240, 190, rng.randint(120, 255)))
        d = ImageDraw.Draw(img)
        rim = (240, 196, 92, 255) if state else (176, 128, 40, 255)
        d.rectangle((0, y0, 89, y0 + 15), outline=rim)
        for x, y in ((1, 1), (88, 1), (1, 14), (88, 14)):
            img.putpixel((x, y0 + y), rim)
        d.line(((2, y0 + 1), (87, y0 + 1)), fill=(255, 255, 255, 40))
    return img


def big_sword(d, cx, top, tip, half, fill, rng):
    """The great sword, upright, point down: pommel at top, point at tip."""
    h = tip - top
    guard = top + h * 0.26
    d.polygon(((cx - half, guard), (cx + half, guard), (cx + half * 0.8, tip - half * 2.2), (cx, tip),
               (cx - half * 0.8, tip - half * 2.2)), fill=fill)
    shaky_line(d, [(cx - half, guard), (cx - half * 0.8, tip - half * 2.2), (cx, tip),
                   (cx + half * 0.8, tip - half * 2.2), (cx + half, guard)], SOOT, rng, 0.3)
    d.line(((cx, guard + 3), (cx, tip - half * 2.5)), fill=SOOT_FAINT)
    d.rectangle((cx - half * 0.45, top + half, cx + half * 0.45, guard), fill=(150, 116, 70, 255), outline=SOOT)
    g = half * 2.8   # the guard, its ends bent towards the blade
    d.polygon(((cx - g, guard + half), (cx - g, guard - 1), (cx + g, guard - 1), (cx + g, guard + half),
               (cx + g - half * 0.8, guard + half * 0.7), (cx - g + half * 0.8, guard + half * 0.7)), fill=fill, outline=SOOT)
    d.ellipse((cx - half * 0.8, top - 1, cx + half * 0.8, top + half * 1.4), fill=fill, outline=SOOT)


def little_man(d, x, foot):
    d.ellipse((x - 1, foot - 9, x + 1, foot - 7), outline=SOOT)
    d.line(((x, foot - 6), (x, foot - 3)), fill=SOOT)
    d.line(((x - 2, foot - 5), (x + 2, foot - 5)), fill=SOOT)
    d.line(((x, foot - 3), (x - 1, foot)), fill=SOOT)
    d.line(((x, foot - 3), (x + 1, foot)), fill=SOOT)


def survivor_sword():
    """The sword as it was built, still brown, the little man beside it for size; a dashed line shows
    where the note lies in the handle."""
    rng = random.Random(89)
    img = Image.new("RGBA", (112, 112), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    big_sword(d, 56, 2, 108, 8, DULL, rng)
    for y in range(14, 27, 4):   # the grip's wrapping
        d.line(((53, y + 1), (59, y - 1)), fill=SOOT_FAINT)
    d.rectangle((54, 17, 58, 23), fill=(236, 226, 196, 255), outline=SOOT)   # the note
    dashed(d, (61, 20), (90, 14), SOOT_FAINT)
    d.rectangle((91, 8, 101, 20), fill=(236, 226, 196, 255), outline=SOOT)
    for y in (11, 14, 17):
        d.line(((93, y), (99 - y % 3, y)), fill=SOOT_FAINT)
    little_man(d, 22, 107)
    shaky_line(d, [(8, 109), (46, 109)], SOOT_FAINT, rng, 0.5)
    for y in (3, 108):   # its height, measured off
        d.line(((28, y), (32, y)), fill=SOOT_FAINT)
    dashed(d, (30, 3), (30, 108), SOOT_FAINT)
    return img


def survivor_chains():
    """The island cut through: the hole the lake left, right to the bottom, the sword upright on chains above it."""
    rng = random.Random(97)
    img = Image.new("RGBA", (124, 66), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    left = [(2, 34), (46, 34), (49, 42), (52, 50), (53, 59), (44, 60), (30, 54), (14, 46), (2, 34)]
    right = [(124 - x, y) for x, y in left]
    for side in (left, right):
        mask = Image.new("L", img.size, 0)
        ImageDraw.Draw(mask).polygon(side, fill=255)
        lines = Image.new("RGBA", img.size, (0, 0, 0, 0))
        hatch(ImageDraw.Draw(lines), (0, 30, 123, 65), SOOT_FAINT, 4)
        img.paste(lines, (0, 0), mask)
        shaky_line(d, side, SOOT, rng, 0.4)
    d.line(((53, 60), (71, 60)), fill=SOOT)   # the bottom of the hole
    for post in (30, 94):
        d.rectangle((post - 2, 6, post + 2, 34), fill=(150, 138, 118, 255), outline=SOOT)
    for sign in (-1, 1):   # chains from the posts to the guard, in links
        x0, y0, x1, y1 = 62 + sign * 29, 9, 62 + sign * 9, 14
        for k in range(6):
            x, y = x0 + (x1 - x0) * k / 5, y0 + (y1 - y0) * k / 5 + math.sin(math.pi * k / 5) * 2
            d.ellipse((x - 2, y - 1, x + 2, y + 1), outline=SOOT)
    big_sword(d, 62, 2, 44, 3, DULL, rng)
    little_man(d, 14, 33)
    little_man(d, 108, 33)
    little_man(d, 114, 33)
    return img


def survivor_rift():
    """The island cut through again, the sword gone: the way it fell, dashed, down the hole, and the
    rift open under the bottom of the island, where its blade was pointing."""
    rng = random.Random(101)
    img = Image.new("RGBA", (120, 82), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    left = [(2, 16), (44, 16), (47, 24), (50, 32), (51, 41), (42, 42), (28, 36), (12, 28), (2, 16)]
    for side in (left, [(120 - x, y) for x, y in left]):
        mask = Image.new("L", img.size, 0)
        ImageDraw.Draw(mask).polygon(side, fill=255)
        lines = Image.new("RGBA", img.size, (0, 0, 0, 0))
        hatch(ImageDraw.Draw(lines), (0, 12, 119, 47), SOOT_FAINT, 4)
        img.paste(lines, (0, 0), mask)
        shaky_line(d, side, SOOT, rng, 0.4)
    cx, cy = 60, 58
    for k in range(11):   # cracks from the rift
        a = 2 * math.pi * k / 11 + rng.uniform(-0.2, 0.2)
        pts, r = [(cx, cy)], 6
        reach = rng.randint(34, 50)
        while r < reach:
            r += rng.randint(6, 10)
            a += rng.uniform(-0.25, 0.25)
            pts.append((cx + r * math.cos(a), max(46, cy + r * 0.42 * math.sin(a))))
        d.line(pts, fill=SOOT)
    d.polygon([(cx + (15 if k % 2 else 9) * math.cos(math.pi * k / 7), cy + (9 if k % 2 else 5) * math.sin(math.pi * k / 7))
               for k in range(14)], fill=(52, 34, 66, 255), outline=SOOT)
    for _ in range(9):
        d.point((cx + rng.randint(-8, 8), cy + rng.randint(-4, 4)), fill=(236, 220, 180, 255))
    dashed(d, (cx, 4), (cx, 46), SUN)   # the way the sword went
    d.line(((cx - 3, 43), (cx, 47), (cx + 3, 43)), fill=SUN)
    for x in (14, 24, 92, 100, 107):
        little_man(d, x, 15)
    return img


def survivor_trail():
    """The pen as the hand gave out: on from the last letter, then dragged down the page, fading."""
    rng = random.Random(103)
    img = Image.new("RGBA", (40, 72), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    x, y, steps = 0.0, 6.0, 260
    for i in range(steps):
        t = i / steps
        down = min(1, t * 7)
        x += 0.28 * (1 - down) + down * (0.05 * math.sin(t * 11) + 0.012) + rng.uniform(-0.05, 0.05)
        y += 0.05 + 0.22 * down
        a = int(240 * (1 - t) ** 0.6)
        if t > 0.6 and rng.random() < (t - 0.6) * 1.4:
            continue   # the ink running dry
        d.point((x, y), fill=SOOT[:3] + (a,))
        if t < 0.45:
            d.point((x + 1, y), fill=SOOT[:3] + (int(a * 0.7),))
    return img


# ---------------------------------------------------------------- covers, and the log's torn end

def board(box, colour, rng, grain=False, rough=0.12):
    """A cover's face (on a clear 512x256 sheet): cloth or card, or wood with its grain along it."""
    img = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    x0, y0, x1, y1 = box
    for y in range(y0, y1 + 1):
        row = rng.uniform(1 - rough * 1.6, 1 + rough * 0.8) if grain else 1
        for x in range(x0, x1 + 1):
            if (x in (x0, x1)) and (y in (y0, y1)):
                continue
            k = row * rng.uniform(0.94, 1.06) if grain else rng.uniform(1 - rough, 1 + rough * 0.8)
            edge = min(x - x0, y - y0, x1 - x, y1 - y)
            k *= 0.72 if edge == 0 else 0.88 if edge == 1 else 1
            img.putpixel((x, y), tuple(min(255, int(c * k)) for c in colour) + (255,))
    return img


COVER_BOX = (78, 2, 239, 197)   # the closed book, in the middle of the sheet


def page_edges(img, colour):
    """The pages' edges, seen past the cover at its right and foot."""
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = COVER_BOX
    for i in range(3):
        c = tuple(int(v * (0.95 - 0.12 * (i % 2))) for v in colour) + (255,)
        d.line(((x1 + 1 + i, y0 + 4), (x1 + 1 + i, y1 - 1)), fill=c)
    d.line(((x1 + 4, y0 + 4), (x1 + 4, y1 - 1)), fill=tuple(int(v * 0.45) for v in colour) + (255,))


def spine(img, colour, width):
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(over)
    x0, y0, _, y1 = COVER_BOX
    d.rectangle((x0, y0 + 1, x0 + width, y1 - 1), fill=colour)
    d.line(((x0 + width + 1, y0 + 1), (x0 + width + 1, y1 - 1)), fill=(0, 0, 0, 90))
    d.line(((x0 + width + 2, y0 + 1), (x0 + width + 2, y1 - 1)), fill=(255, 255, 255, 24))
    img.alpha_composite(over)


def log_cover():
    """The Research Log shut: grey-green cloth, leather spine and corners, a paper label, an elastic
    band and the pencil under it, as on its icon."""
    rng = random.Random(109)
    img = board(COVER_BOX, (72, 80, 64), rng)
    page_edges(img, (230, 226, 206))
    spine(img, (70, 48, 30, 230), 9)
    x0, y0, x1, y1 = COVER_BOX
    for cy in (y0, y1):
        for y in range(y0, y1 + 1):
            for x in range(x1 - 17, x1 + 1):
                if abs(x - x1) + abs(y - cy) < 17 and img.getpixel((x, y))[3]:
                    k = rng.uniform(0.85, 1.1)
                    img.putpixel((x, y), (int(104 * k), int(66 * k), int(38 * k), 255))
    d = ImageDraw.Draw(img)
    for y in range(22, 125):   # the label, its edges lifting
        for x in range(91, 227):
            edge = min(x - 91, y - 22, 226 - x, 124 - y)
            c = (196, 184, 150) if edge < 1 else (228, 220, 196) if rng.random() > 0.1 else (216, 206, 180)
            img.putpixel((x, y), c + (255,))
    for y in (27, 119):   # ruled above and below
        d.line(((96, y), (221, y)), fill=(150, 120, 84, 255))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    o.line(((91, 125), (227, 125)), fill=(0, 0, 0, 80))
    o.ellipse((186, 98, 214, 126), outline=(140, 96, 50, 80))   # a cup was put down on it
    o.ellipse((187, 99, 213, 125), outline=(140, 96, 50, 40))
    for _ in range(26):   # scuffs
        x, y = rng.randint(94, 222), rng.randint(130, 190)
        o.line(((x, y), (x + rng.randint(2, 9), y + rng.randint(-2, 2))), fill=(150, 158, 136, 70))
    img.alpha_composite(over)
    d.rectangle((231, 3, 233, 196), fill=(34, 32, 28, 255))   # the band
    for i in range(62):   # the pencil under it
        x, y = 176 + i, 168 - i // 3
        c = (60, 50, 40) if i < 3 else (226, 196, 150) if i < 8 else (200, 120, 116) if i > 57 else (214, 170, 60)
        if not 231 <= x <= 233:
            d.line(((x, y - 1), (x, y + 1)), fill=c + (255,))
            d.point((x, y + 2), fill=tuple(int(v * 0.6) for v in c) + (255,))
    return img


def miner_cover():
    """The miner's notebook shut: brown card worn pale at the corners, staples in the spine, dust."""
    rng = random.Random(113)
    img = board(COVER_BOX, (96, 74, 54), rng)
    page_edges(img, (228, 218, 186))
    spine(img, (52, 38, 28, 150), 6)
    x0, y0, x1, y1 = COVER_BOX
    for cx, cy in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                dist = abs(x - cx) + abs(y - cy)
                if dist < 12 + rng.randint(0, 4) and img.getpixel((x, y))[3]:
                    img.putpixel((x, y), (0, 0, 0, 0) if dist < 3 else (146, 128, 106, 255))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    for pts in ([(96, 150), (130, 158), (170, 154), (226, 163)], [(200, 10), (206, 40), (202, 70)]):   # creases
        o.line(pts, fill=(160, 140, 116, 120))
        o.line([(x, y + 1) for x, y in pts], fill=(40, 28, 20, 90))
    for (cx, cy) in ((214, 120), (206, 138)):   # thumbprints
        for r in range(2, 9, 2):
            o.ellipse((cx - r, cy - r * 1.3, cx + r, cy + r * 1.3), outline=(36, 28, 22, 80))
    for (cx, cy, spread, count) in ((118, 140, 9, 260), (206, 128, 8, 200), (170, 176, 10, 200), (98, 30, 5, 80)):
        solarium_marks(o, rng, cx, cy, spread, count)
    img.alpha_composite(over)
    d = ImageDraw.Draw(img)
    for y in (46, 142):
        d.line(((x0 + 3, y), (x0 + 3, y + 9)), fill=(150, 118, 86, 255))
    return img


def survivor_cover():
    """The last survivor's notes shut: slats of a crate, tied round with cord, the great sword cut into
    them, point down."""
    rng = random.Random(127)
    img = board(COVER_BOX, (108, 98, 86), rng, True)
    page_edges(img, (220, 210, 182))
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = COVER_BOX
    for y in (y0 + 64, y0 + 130):   # between the slats
        d.line(((x0, y), (x1, y)), fill=(36, 30, 26, 255))
        d.line(((x0, y + 1), (x1, y + 1)), fill=(140, 128, 112, 255))
    for x in (98, 226):   # nail holes, rust running from them
        for y in (12, 76, 142, 188):
            d.rectangle((x, y, x + 1, y + 1), fill=(34, 26, 22, 255))
            d.line(((x, y + 2), (x, y + 5)), fill=(120, 74, 48, 255))
    cut, lit = (44, 34, 28, 255), (168, 152, 130, 255)
    for dx, c in ((1, lit), (0, cut)):   # the sword, cut in with a knife
        d.line(((154 + dx, 112), (155 + dx, 176), (159 + dx, 190), (163 + dx, 176), (164 + dx, 112)), fill=c)
        d.rectangle((141 + dx, 106, 177 + dx, 111), outline=c)
        d.rectangle((157 + dx, 92, 161 + dx, 106), outline=c)
        d.ellipse((155 + dx, 84, 163 + dx, 92), outline=c)
        d.line(((159 + dx, 114), (159 + dx, 172)), fill=c)
    for y in range(y0, y1 + 1):   # the cord, twisted
        for k in range(4):
            c = (200, 172, 116) if (y + k) % 5 else (124, 100, 62)
            img.putpixel((84 + k, y), c + (255,))
        img.putpixel((88, y), (48, 40, 34, 255))
    d.ellipse((81, 70, 90, 79), fill=(186, 158, 104, 255), outline=(110, 88, 54, 255))   # its knot
    d.line(((87, 79), (92, 90)), fill=(200, 172, 116, 255))
    d.line(((84, 79), (82, 92)), fill=(200, 172, 116, 255))
    return img


def inside_cover(spread, colour, side, rng, grain=False):
    """An opening whose left (0) or right (1) side is the inside of the cover, not a page."""
    img = spread.copy()
    box = (3, 3, 159, 196) if side == 0 else (161, 3, 316, 196)
    img.alpha_composite(board(box, colour, rng, grain, 0.05))
    over = Image.new("RGBA", img.size, (0, 0, 0, 0))
    o = ImageDraw.Draw(over)
    for i in range(10):   # into the fold
        x = 160 - i if side == 0 else 161 + i
        o.line(((x, 4), (x, 195)), fill=(40, 30, 20, int(120 * (1 - i / 10))))
    img.alpha_composite(over)
    return img


def log_end():
    """The log's last opening: to the right the inside of the back cover, and along the fold what is
    left of the leaves torn out before it."""
    rng = random.Random(131)
    log = log_book()
    img = inside_cover(log, (176, 156, 122), 1, rng)
    d = ImageDraw.Draw(img)
    for layer, (wide, rough) in enumerate(((19, 5), (13, 4), (8, 3))):   # each stub shorter than the one under it
        w = wide
        paper_k = 0.86 + 0.07 * layer
        for y in range(9 + layer, 190 - layer):
            w = max(wide - rough, min(wide + rough, w + rng.choice((-2, -1, -1, 0, 0, 1, 1, 2))))
            # one bigger scrap of the lowest leaf, at the foot, and one near the top
            scrap = (max(0, 1 - ((y - 166) / 19) ** 2) * (24 + 4 * math.sin(y * 0.8) + 3 * math.sin(y * 0.31))
                     + max(0, 1 - ((y - 36) / 12) ** 2) * (13 + 3 * math.sin(y * 0.9)))
            reach = w + (scrap if layer == 0 else 0)
            for k in range(int(reach)):
                c = log.getpixel((162 + k, y))
                img.putpixel((161 + k, y), tuple(int(v * paper_k) for v in c[:3]) + (255,))
            end = 161 + int(reach)
            img.putpixel((end, y), (246, 242, 228, 255))   # torn fibres, and their shadow
            for k, dark in ((1, 0.62), (2, 0.8)):
                c = img.getpixel((end + k, y))
                img.putpixel((end + k, y), tuple(int(v * dark) for v in c[:3]) + (255,))
        # ends of lines that were written on it
        for y in range(18 + layer * 3, 184, 10):
            if rng.random() < 0.7:
                n = rng.randint(2, max(3, wide - rough - 4))
                d.line([(163 + i, y + rng.choice((-1, 0, 0, 1))) for i in range(n)], fill=MAD if rng.random() < 0.4 else INK)
    for _ in range(14):   # scratches of a pen pressed too hard
        x, y = rng.randint(196, 300), rng.randint(20, 180)
        d.line(((x, y), (x + rng.randint(-14, 14), y + rng.randint(-5, 5))), fill=(140, 112, 80, 255))
    return img


def torn_leaf(back):
    """The log's last leaf, its lower outer part torn away: its front (a right page) or its back (a left
    page, the same tear the other way round). 148x182, laid over the page under it."""
    rng = random.Random(137)
    x0 = 10 if back else 162
    page = log_book().crop((x0, 8, x0 + 148, 190))
    if back:   # nothing written: suns, pressed in until the pen broke through
        d = ImageDraw.Draw(page)
        for cx, cy, r in ((52, 40, 15), (104, 58, 10), (94, 22, 7), (112, 98, 8)):
            for k in range(4):
                pts = [(cx + (r + rng.uniform(-1.5, 1.5)) * math.cos(a / 12 * math.pi), cy + (r + rng.uniform(-1.5, 1.5))
                        * math.sin(a / 12 * math.pi)) for a in range(25)]
                d.line(pts, fill=MAD if k == 0 else INK)
            for k in range(12):
                a = k * math.pi / 6
                d.line(((cx + (r + 4) * math.cos(a), cy + (r + 4) * math.sin(a)),
                        (cx + (r + 9) * math.cos(a), cy + (r + 9) * math.sin(a))), fill=INK)
    # the tear: how far down the paper reaches, by distance from the fold (the same for both sides)
    rag, reach = 0.0, []
    tear = random.Random(139)
    for k in range(148):
        rag = max(-4.0, min(4.0, rag + tear.uniform(-1.8, 1.8)))
        reach.append(118 + 64 * max(0.0, 1 - k / 100) ** 1.6 + 3 * math.sin(k / 9) + rag + (6 if k < 8 else 0))
    out = Image.new("RGBA", (148, 182), (0, 0, 0, 0))
    for y in range(182):
        for x in range(148):
            k = 147 - x if back else x
            below = y - reach[k]
            if below < 0:
                out.putpixel((x, y), (248, 244, 232, 255) if below > -2 else page.getpixel((x, y)))
            elif below < 5:   # the shadow it casts on what is under it
                out.putpixel((x, y), (30, 22, 14, int(110 * (1 - below / 5))))
    return out


def save_covers():
    log_cover().save(os.path.join(GUI, "lore_log_cover.png"))
    miner_cover().save(os.path.join(GUI, "lore_miner_cover.png"))
    survivor_cover().save(os.path.join(GUI, "lore_survivor_cover.png"))
    inside_cover(log_book(), (176, 156, 122), 0, random.Random(149)).save(os.path.join(GUI, "lore_log_front.png"))
    inside_cover(miner_book(), (158, 136, 106), 0, random.Random(151)).save(os.path.join(GUI, "lore_miner_front.png"))
    inside_cover(survivor_book(), (158, 146, 126), 0, random.Random(157), True).save(os.path.join(GUI, "lore_survivor_front.png"))
    log_end().save(os.path.join(GUI, "lore_log_end.png"))
    torn_leaf(False).save(os.path.join(GUI, "lore", "log_leaf_front.png"))
    torn_leaf(True).save(os.path.join(GUI, "lore", "log_leaf_back.png"))


DRAWINGS = {
    "crater": crater, "graph_glow": graph_glow, "graph_smelt": graph_smelt, "pedestal": pedestal,
    "create_works": create_works, "graph_charge": graph_charge, "ratio": ratio,
    "graph_hardness": graph_hardness, "levitation": levitation, "wing_frame": wing_frame,
    "winged_pig": winged_pig, "blade_section": blade_section, "family_tree": family_tree,
    "graph_flight": graph_flight, "sun_scribble": sun_scribble,
    "mage_wing_study": mage_wing_study, "mage_drain": mage_drain, "mage_sigil": mage_sigil,
    "mage_machine": mage_machine, "ink_spill": ink_spill, "mage_rite": mage_rite,
    "miner_tool": miner_tool, "miner_sphere": miner_sphere, "solarium_smudge": solarium_smudge,
    "survivor_sword": survivor_sword, "survivor_chains": survivor_chains, "survivor_rift": survivor_rift,
    "survivor_trail": survivor_trail, "note_sigil": note_sigil,
}


def main():
    os.makedirs(os.path.join(GUI, "lore"), exist_ok=True)
    spread = book()
    spread.save(os.path.join(GUI, "lore_book.png"))
    log = log_book()
    log.save(os.path.join(GUI, "lore_log.png"))
    mage = mage_book()
    mage.save(os.path.join(GUI, "lore_mage.png"))
    mage_first = mage_book(first=True)
    mage_first.save(os.path.join(GUI, "lore_mage_first.png"))
    miner = miner_book()
    miner.save(os.path.join(GUI, "lore_miner.png"))
    survivor_book().save(os.path.join(GUI, "lore_survivor.png"))
    note_sheet().save(os.path.join(GUI, "lore_note.png"))
    note_back().save(os.path.join(GUI, "lore_note_back.png"))
    save_covers()
    library_sheet().save(os.path.join(GUI, "library.png"))
    note_button().save(os.path.join(GUI, "note_button.png"))
    drawn = {}
    for name, fn in DRAWINGS.items():
        img = fn()
        img.save(os.path.join(GUI, "lore", name + ".png"))
        drawn[name] = img
    print("wrote the book and", len(drawn), "drawings")
    if "--preview" in sys.argv:
        # every drawing on a bit of page, three times size, to look them over
        cols, cell_w, cell_h = 3, 140, 96
        rows = (len(drawn) + cols - 1) // cols
        sheet = Image.new("RGBA", (cols * cell_w, rows * cell_h), (234, 220, 188, 255))
        for i, img in enumerate(drawn.values()):
            sheet.alpha_composite(img, ((i % cols) * cell_w + 4, (i // cols) * cell_h + 4))
        sheet.resize((sheet.width * 2, sheet.height * 2), Image.NEAREST).save(sys.argv[sys.argv.index("--preview") + 1])
        spread.crop((0, 0, 320, 200)).resize((640, 400), Image.NEAREST).save(
            sys.argv[sys.argv.index("--preview") + 1].replace(".png", "_book.png"))
        log.crop((0, 0, 320, 200)).resize((640, 400), Image.NEAREST).save(
            sys.argv[sys.argv.index("--preview") + 1].replace(".png", "_log.png"))
        mage.crop((0, 0, 320, 200)).resize((640, 400), Image.NEAREST).save(
            sys.argv[sys.argv.index("--preview") + 1].replace(".png", "_mage.png"))
        mage_first.crop((0, 0, 320, 200)).resize((640, 400), Image.NEAREST).save(
            sys.argv[sys.argv.index("--preview") + 1].replace(".png", "_mage_first.png"))

if __name__ == "__main__":
    main()
