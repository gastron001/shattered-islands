#!/usr/bin/env python3
"""Makes the woken solarium metal itself (ingot, nugget, block; not the things made from it) pulse
with light: the metal stays still for a while, then swells brighter and fades back. Turns each 16x16
texture into a strip of frames and writes the .png.mcmeta next to it. Outlines and other dull pixels
barely change; only the hot gold glows. Needs Pillow.

Run it after make_solarium_textures.py, which writes single frames again. Running it twice is
safe: it starts from the strip's first frame.

  python3 tools/animate_solarium.py [--preview preview.png]
"""
import colorsys
import json
import os
import sys

from PIL import Image

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                    "assets", "shatteredislands", "textures")
TEXTURES = ["item/solarium_ingot", "item/solarium_nugget", "block/solarium_block"]
GLOW = (255, 251, 222)
LEVELS = [0.15, 0.3, 0.42, 0.48]  # how far each frame moves the gold towards GLOW, up to the peak
REST = 90   # ticks the metal sits unlit between pulses (4.5 s)
STEP = 2    # ticks per frame of the pulse itself


def weight(r, g, b):
    """How strongly a pixel takes part: 1 for hot gold and bright highlights, 0 for dull pixels."""
    _, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
    if v > 0.9 and s < 0.3:
        return 1.0
    return max(0.0, min(1.0, (s * v - 0.4) / 0.4))


def frame(base, level):
    img = base.copy()
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            k = level * weight(r, g, b)
            px[x, y] = tuple(round(c + (t - c) * k) for c, t in zip((r, g, b), GLOW)) + (a,)
    return img


def main():
    strips = []
    for name in TEXTURES:
        path = os.path.join(BASE, name + ".png")
        src = Image.open(path).convert("RGBA")
        base = src.crop((0, 0, src.width, src.width))  # already a strip: keep its unlit frame
        frames = [base] + [frame(base, level) for level in LEVELS]
        strip = Image.new("RGBA", (base.width, base.height * len(frames)))
        for i, f in enumerate(frames):
            strip.paste(f, (0, i * base.height))
        strip.save(path)
        up = list(range(1, len(frames)))
        order = [{"index": 0, "time": REST}] + up + up[-2::-1]
        with open(path + ".mcmeta", "w") as out:
            json.dump({"animation": {"frametime": STEP, "frames": order}}, out, indent=2)
            out.write("\n")
        strips.append(strip)
    print("animated", len(TEXTURES), "solarium textures")
    if "--preview" in sys.argv:
        scale = 8
        sheet = Image.new("RGBA", (16 * len(strips) * scale, strips[0].height * scale), (40, 40, 48, 255))
        for i, s in enumerate(strips):
            sheet.paste(s.resize((16 * scale, s.height * scale), Image.NEAREST), (i * 16 * scale, 0), s.resize((16 * scale, s.height * scale), Image.NEAREST))
        sheet.save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
