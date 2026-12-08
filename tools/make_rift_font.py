#!/usr/bin/env python3
"""Builds the "Rift" bitmap font used by the rift event messages.

Usage: python3 tools/make_rift_font.py /usr/share/fonts/liberation/LiberationSerif-Bold.ttf

Draws printable ASCII and Cyrillic (Ukrainian, Russian) from the given TrueType font into 16x16
cells and writes the sheet and font definition to src/main/resources/assets/shatteredislands/{textures/font,font}/. Needs Pillow.
"""
import json
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'shatteredislands')
CELL = 16
COLUMNS = 16
# Printable ASCII (space comes from a "space" provider), then Cyrillic for Ukrainian and Russian.
CHARS = ([chr(c) for c in range(33, 127)]
         + [chr(c) for c in range(0x0410, 0x0450)]  # А-я
         + list('ЁёЄєІіЇїҐґ’«»—…'))


def render_glyph(font, ch):
    img = Image.new('L', (CELL, CELL), 0)
    draw = ImageDraw.Draw(img)
    left, top, right, bottom = font.getbbox(ch)
    x = (CELL - (right - left)) // 2 - left
    draw.text((x, 12), ch, fill=255, font=font, anchor='ls')
    return [[1 if img.getpixel((px, py)) > 110 else 0 for px in range(CELL)] for py in range(CELL)]


def main():
    font = ImageFont.truetype(sys.argv[1], 15)
    rows = math.ceil(len(CHARS) / COLUMNS)
    os.makedirs(os.path.join(ROOT, 'textures', 'font'), exist_ok=True)
    os.makedirs(os.path.join(ROOT, 'font'), exist_ok=True)

    sheet = Image.new('RGBA', (COLUMNS * CELL, rows * CELL), (0, 0, 0, 0))
    for i, ch in enumerate(CHARS):
        glyph = render_glyph(font, ch)
        ox, oy = (i % COLUMNS) * CELL, (i // COLUMNS) * CELL
        for y in range(CELL):
            for x in range(CELL):
                if glyph[y][x]:
                    sheet.putpixel((ox + x, oy + y), (255, 255, 255, 255))
    sheet.save(os.path.join(ROOT, 'textures', 'font', 'rift.png'))

    grid = []
    for r in range(rows):
        row = CHARS[r * COLUMNS:(r + 1) * COLUMNS]
        grid.append(''.join(row) + '\u0000' * (COLUMNS - len(row)))
    definition = {'providers': [
        {'type': 'space', 'advances': {' ': 4}},
        {'type': 'bitmap', 'file': 'shatteredislands:font/rift.png', 'height': 9, 'ascent': 7, 'chars': grid},
        # Anything not drawn above falls back to the normal font.
        {'type': 'reference', 'id': 'minecraft:default'},
    ]}
    with open(os.path.join(ROOT, 'font', 'rift.json'), 'w') as f:
        json.dump(definition, f, indent=2)
        f.write('\n')
    print('wrote rift font')


if __name__ == '__main__':
    main()
