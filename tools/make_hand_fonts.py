#!/usr/bin/env python3
"""Builds the handwriting fonts of the lore books (see client/LoreBookScreen): each writer writes in a hand of
their own. Each is a bitmap font drawn at three times the size it is shown at (so the strokes keep their
shape at the usual GUI scales), from an OFL handwriting font in tools/fonts/ (their licences beside them, and
copied into the mod):

  mage      Bad Script: a curly, flowing cursive (book 2, and the back of the note)
  miner     Neucha: plain, clumsy print, of a man who taught himself to write (book 3)
  survivor  Caveat, light and upright: a loose hand, tiring as it goes (book 4; the same people wrote the note)
  note      Caveat: a fast scrawl, written in a hurry (the front of the note)

The research log keeps the game's own font. Writes src/main/resources/assets/shatteredislands/{textures/font,font}/
hand_*.{png,json}, and tools/fonts/hand_widths.json, every glyph's advance as the game will work it out, for
tools/make_lore_pages.py's fit check. Needs Pillow.

  python3 tools/make_hand_fonts.py [--preview preview.png]
"""
import json
import math
import os
import shutil
import sys

from PIL import Image, ImageChops, ImageDraw, ImageFont

TOOLS = os.path.dirname(os.path.abspath(__file__))
FONTS = os.path.join(TOOLS, "fonts")
ROOT = os.path.join(TOOLS, "..", "src", "main", "resources", "assets", "shatteredislands")

# A glyph cell, in texels: shown 13 GUI px high (HEIGHT), its top 10 px above the baseline (ASCENT), so three
# texels to a GUI pixel and the baseline 30 texels down. Taller than a line (10 px), for the flourishes of
# capitals and long tails; the lines are still set 10 px apart.
CELL_W, CELL_H, HEIGHT, ASCENT = 48, 39, 13, 10
BASELINE = CELL_H * ASCENT // HEIGHT
COLUMNS = 16
CHARS = ([chr(c) for c in range(33, 127)]
         + [chr(c) for c in range(0x0410, 0x0450)]   # А-я
         + list("ЁёЄєІіЇїҐґ’‘“”„«»—–…№"))

# file, height of an "x" (texels: the game's own font's is 15), extra stroke (texels on each side), ink boost,
# weight (variable fonts), space (GUI px)
HANDS = {
    "mage": ("BadScript-Regular.ttf", 12, 0, 2.2, None, 3),
    "miner": ("Neucha.ttf", 13, 0, 1.8, None, 4),
    "survivor": ("Caveat.ttf", 15, 0, 1.5, 400, 3),
    "note": ("Caveat.ttf", 13, 0, 1.8, 500, 3),
}


def glyph(font, ch, stroke, boost):
    """The character, its left edge against the cell's, sitting on the baseline: alpha only, white."""
    big = Image.new("L", (CELL_W * 2, CELL_H), 0)
    d = ImageDraw.Draw(big)
    d.text((CELL_W // 2, BASELINE), ch, fill=255, font=font, anchor="ls", stroke_width=stroke, stroke_fill=255)
    # One texel fuller to the right and down, so no stroke is thinner than the game can show at GUI scale 2.
    right, down = Image.new("L", big.size, 0), Image.new("L", big.size, 0)
    right.paste(big.crop((0, 0, big.width - 1, big.height)), (1, 0))
    down.paste(big.crop((0, 0, big.width, big.height - 1)), (0, 1))
    big = ImageChops.lighter(big, ImageChops.lighter(right, down))
    box = big.getbbox()
    out = Image.new("RGBA", (CELL_W, CELL_H), (0, 0, 0, 0))
    if box is None:
        return out
    # Set from where the letter starts, not from the tip of a tail swept back under the one before (p, y, f):
    # that would open a gap before it. Up to a GUI pixel of such a tail is kept; the rest is clipped.
    left = max(box[0], CELL_W // 2 - 3)
    # Likewise a stroke running on to join the next letter: the game spaces letters by their ink, so it would
    # push the next one away. Up to a GUI pixel past where the next letter starts is kept.
    right = min(box[2], CELL_W // 2 + math.ceil(font.getlength(ch)) + 3, left + CELL_W)
    for y in range(CELL_H):
        for x in range(left, right):
            a = big.getpixel((x, y))
            a = min(255, int(a * boost))
            if a >= 60:
                out.putpixel((x - left, y), (255, 255, 255, a))
    return out


def advance(img):
    """What the game makes of the glyph: its rightmost inked column, scaled to GUI pixels, and one more."""
    right = 0
    for x in range(CELL_W):
        if any(img.getpixel((x, y))[3] for y in range(CELL_H)):
            right = x + 1
    return int(0.5 + right * HEIGHT / CELL_H) + 1


def build(name, spec):
    file, x_height, stroke, boost, weight, space = spec

    def sized(size):
        font = ImageFont.truetype(os.path.join(FONTS, file), size)
        if weight:
            font.set_variation_by_axes([weight])
        return font
    size = 10
    while -sized(size + 1).getbbox("x", anchor="ls")[1] <= x_height:
        size += 1
    font = sized(size)
    rows = (len(CHARS) + COLUMNS - 1) // COLUMNS
    sheet = Image.new("RGBA", (COLUMNS * CELL_W, rows * CELL_H), (0, 0, 0, 0))
    widths = {" ": space}
    glyphs = {}
    for i, ch in enumerate(CHARS):
        img = glyph(font, ch, stroke, boost)
        sheet.alpha_composite(img, ((i % COLUMNS) * CELL_W, (i // COLUMNS) * CELL_H))
        widths[ch] = advance(img)
        glyphs[ch] = img
    sheet.save(os.path.join(ROOT, "textures", "font", f"hand_{name}.png"))
    grid = []
    for r in range(rows):
        row = CHARS[r * COLUMNS:(r + 1) * COLUMNS]
        grid.append("".join(row) + "\u0000" * (COLUMNS - len(row)))
    definition = {"providers": [
        {"type": "space", "advances": {" ": space}},
        {"type": "bitmap", "file": f"shatteredislands:font/hand_{name}.png", "height": HEIGHT, "ascent": ASCENT,
         "chars": grid},
        # Anything not drawn above (and the runes, see LoreBookScreen) comes from the game's own font.
        {"type": "reference", "id": "minecraft:default"},
    ]}
    with open(os.path.join(ROOT, "font", f"hand_{name}.json"), "w", encoding="utf-8") as f:
        json.dump(definition, f, indent=2, ensure_ascii=False)
        f.write("\n")
    return widths, glyphs


# How much closer the screen sets each hand's letters than the game would (GUI px; LoreBookScreen's "tight").
TIGHT = {"mage": 1.34, "miner": 0.34, "survivor": 0.67, "note": 1.0}
SAMPLE = ["The light that fell last night came down",
          "Світло, що впало минулої ночі, їжа ґанок",
          "Свет, упавший прошлой ночью, сошёл в холмы"]


def preview(path, built):
    """Each hand as the game would draw it, at GUI scales 2 and 3 (nearest-neighbour, as the game does)."""
    blocks = []
    for name, (widths, glyphs) in built.items():
        for scale in (2, 3):
            w, h = 150 * scale, (len(SAMPLE) * 10 + 4) * scale
            img = Image.new("RGBA", (w, h), (226, 210, 168, 255))
            for row, text in enumerate(SAMPLE):
                pen = 2.0
                for ch in text:
                    if ch in glyphs:
                        g = glyphs[ch].resize((CELL_W * scale // 3, CELL_H * scale // 3), Image.NEAREST)
                        ink = Image.new("RGBA", g.size, (46, 31, 74, 255))
                        ink.putalpha(g.getchannel("A"))
                        img.alpha_composite(ink, (int(pen * scale), int((row * 10 + 2 + 7 - ASCENT) * scale)))
                    pen += widths.get(ch, 4) - (TIGHT.get(name, 0) if ch != " " else 0)
            blocks.append(img)
    total = Image.new("RGBA", (max(b.width for b in blocks), sum(b.height + 4 for b in blocks)), (40, 40, 40, 255))
    y = 0
    for b in blocks:
        total.alpha_composite(b, (0, y))
        y += b.height + 4
    total.save(path)


def main():
    os.makedirs(os.path.join(ROOT, "textures", "font"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "font"), exist_ok=True)
    built = {name: build(name, spec) for name, spec in HANDS.items()}
    with open(os.path.join(FONTS, "hand_widths.json"), "w", encoding="utf-8") as f:
        json.dump({name: widths for name, (widths, _) in built.items()}, f, ensure_ascii=False, indent=1)
        f.write("\n")
    # The fonts' licences go with what is drawn from them.
    for licence in sorted(os.listdir(FONTS)):
        if licence.startswith("OFL-"):
            shutil.copy(os.path.join(FONTS, licence), os.path.join(ROOT, "font", licence))
    print("wrote", len(built), "hands")
    if "--preview" in sys.argv:
        preview(sys.argv[sys.argv.index("--preview") + 1], built)


if __name__ == "__main__":
    main()
