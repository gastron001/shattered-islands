#!/usr/bin/env python3
"""Draws the Cloudstep Charm (world/CloudCharm.java): a little puff of cloud on a string loop, a feather
tucked under it. Needs Pillow. Writes textures/item/cloudstep_charm.png.

  python3 tools/make_cloud_charm.py
"""
import os

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "item", "cloudstep_charm.png")
PALETTE = {
    "o": (92, 104, 132),    # cloud outline
    "s": (176, 190, 214),   # cloud shade
    "w": (232, 240, 252),   # cloud
    "h": (255, 255, 255),   # highlight
    "t": (196, 170, 122),   # string
    "d": (138, 112, 72),    # string, dark
    "f": (214, 214, 206),   # feather
    "g": (150, 150, 144),   # feather shaft
}
ROWS = [
    "................",
    "......dttd......",
    ".....t....t.....",
    ".....t....t.....",
    "......t..t......",
    ".......tt.......",
    "....oooooo......",
    "...owwhhwwoo....",
    "..owwhwwwwwwo...",
    ".owwwwwwwwwwwo..",
    ".owwwwwwwwsswo..",
    "..osswwwssssso..",
    "...ooosssoooo...",
    "......oooff.....",
    ".........fgf....",
    "..........ff....",
]


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(ROWS):
        assert len(row) == 16, (y, row)
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), PALETTE[c] + (255,))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    img.save(OUT)
    print("wrote cloudstep_charm.png")


if __name__ == "__main__":
    main()
