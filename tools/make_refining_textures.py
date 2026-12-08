#!/usr/bin/env python3
"""Draws the textures of solarium refining (see solarium/Refining.java): the Dull Solarium Ingot (the
solarium ingot with its colour burnt out), Sunstone Powder, Liquid Sunstone's still and flowing
animations (Create only), the icons of JEI's pedestal page, the rune circle behind the rite's page, and the magic circle the rite draws on the ground
(textures/misc/rite_circle_{ring,spot,runes}.png) with its strings of light (rite_string.png). Needs Pillow. Reads textures/item/solarium_ingot.png,
textures/block/sunstone.png and tools/dust_base.png (the pile the powder is recoloured from); writes textures/item/{dull_solarium_ingot,waking_solarium_ingot,sunstone_powder}.png and
textures/block/liquid_sunstone_{still,flow}.png(.mcmeta) under
src/main/resources/assets/shatteredislands/.

  python3 tools/make_refining_textures.py
"""
import json
import math
import os
import random

from PIL import Image

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                    "assets", "shatteredislands", "textures")


def dull_ingot():
    """The ingot's shape and shading, but grey-brown and dim: the sunlight has gone out of it."""
    src = Image.open(os.path.join(BASE, "item", "solarium_ingot.png")).convert("RGBA").crop((0, 0, 16, 16))
    out = Image.new("RGBA", src.size)
    for y in range(src.height):
        for x in range(src.width):
            r, g, b, a = src.getpixel((x, y))
            if a == 0:
                continue
            lum = 0.3 * r + 0.59 * g + 0.11 * b
            k = lum / 255
            out.putpixel((x, y), (int(40 + 120 * k), int(34 + 100 * k), int(30 + 78 * k), a))
    return out


def waking_ingot():
    """Part way through: the dull ingot with the woken colour running in from one end, a bright
    seam where the two meet (the sequenced assembly's transitional item)."""
    dull = dull_ingot()
    woken = Image.open(os.path.join(BASE, "item", "solarium_ingot.png")).convert("RGBA").crop((0, 0, 16, 16))
    out = Image.new("RGBA", dull.size)
    for y in range(dull.height):
        for x in range(dull.width):
            a = dull.getpixel((x, y))
            if a[3] == 0:
                continue
            t = x - y * 0.5
            if t < 4:
                out.putpixel((x, y), woken.getpixel((x, y)))
            elif t < 5.5:
                out.putpixel((x, y), (255, 236, 160, a[3]))
            else:
                out.putpixel((x, y), a)
    return out


def sunstone_powder(rim=True):
    """A pile of orange sunstone dust: the grey dust of tools/dust_base.png, its shading recoloured with
    sunstone's own colours (darkest grey to darkest amber, lightest to the brightest glint), with a
    dark rim so it reads in the inventory."""
    stone = Image.open(os.path.join(BASE, "block", "sunstone.png")).convert("RGBA")
    colours = sorted({stone.getpixel((x, y))[:3] for x in range(16) for y in range(16)}, key=sum)
    dust = Image.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "dust_base.png")).convert("RGBA")
    def lum(c):
        return 0.3 * c[0] + 0.59 * c[1] + 0.11 * c[2]
    solid = [dust.getpixel((x, y)) for y in range(dust.height) for x in range(dust.width) if dust.getpixel((x, y))[3]]
    low, high = min(map(lum, solid)), max(map(lum, solid))
    img = Image.new("RGBA", dust.size, (0, 0, 0, 0))
    for y in range(dust.height):
        for x in range(dust.width):
            c = dust.getpixel((x, y))
            if c[3] == 0:
                continue
            k = (lum(c) - low) / max(1, high - low)
            # The darkest shade is kept for the rim.
            img.putpixel((x, y), colours[1 + min(len(colours) - 2, int(k * (len(colours) - 1)))] + (c[3],))
    if not rim:
        return img
    out = img.copy()
    for y in range(img.height):
        for x in range(img.width):
            if img.getpixel((x, y))[3] == 0 and any(
                    0 <= x + dx < img.width and 0 <= y + dy < img.height and img.getpixel((x + dx, y + dy))[3]
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out.putpixel((x, y), colours[0] + (255,))
    return out

GOLDS = [(122, 52, 14), (196, 96, 26), (238, 150, 40), (255, 196, 80), (255, 232, 150), (255, 250, 214)]


def liquid(size, frames, flow):
    """Molten-looking golden liquid: slow swirling bands, brighter crests; seamless in x, y and time."""
    sheet = Image.new("RGBA", (size, size * frames))
    for f in range(frames):
        t = f / frames * 2 * math.pi
        for y in range(size):
            for x in range(size):
                u, v = x / size * 2 * math.pi, y / size * 2 * math.pi
                if flow:
                    v += t   # flowing texture: the pattern runs down
                    n = math.sin(u * 2 + math.sin(v) * 1.5) + math.sin(v * 3 + u) * 0.6
                else:
                    n = (math.sin(u * 2 + t) + math.sin(v * 2 - t + math.sin(u)) +
                         math.sin((u + v) * 1 + t * 2) * 0.5)
                k = (n + 2.5) / 5
                c = GOLDS[min(len(GOLDS) - 1, max(0, int(k * len(GOLDS))))]
                sheet.putpixel((x, y + f * size), c + (255,))
    return sheet


def jei_icons():
    """For JEI's pedestal page (compat/JeiPedestalCategory), 64x32: a sun at 0,0 (20x20) and an
    info mark at 20,0 (10x10), like the one on Farmer's Delight's decomposition page."""
    from PIL import ImageDraw
    img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for k in range(8):
        a = k * math.pi / 4
        d.line(((10 + 6 * math.cos(a), 10 + 6 * math.sin(a)), (10 + 9 * math.cos(a), 10 + 9 * math.sin(a))),
               fill=(255, 196, 80, 255))
    d.ellipse((5, 5, 15, 15), fill=(255, 220, 110, 255), outline=(214, 128, 36, 255))
    d.point((8, 8), fill=(255, 250, 214, 255))
    d.rectangle((20, 0, 29, 9), fill=(198, 198, 198, 255), outline=(85, 85, 85, 255))
    d.line(((21, 9), (29, 9)), fill=(255, 255, 255, 255))
    d.line(((29, 1), (29, 9)), fill=(255, 255, 255, 255))
    d.point((24, 2), fill=(40, 70, 160, 255))
    d.point((25, 2), fill=(40, 70, 160, 255))
    d.line(((24, 4), (24, 7)), fill=(40, 70, 160, 255))
    d.line(((25, 4), (25, 7)), fill=(40, 70, 160, 255))
    return img


def rite_circle():
    """Behind the Soaring rite's page in JEI and EMI (compat/JeiRiteCategory, EmiRite), 128x128 with
    the drawing at 0,0, 100x100: a ring of runes, gold and violet, with a node at each of the four
    places the offerings sit (north, east, south, west, 36 from the middle) and light running in
    from them to the table in the middle."""
    from PIL import ImageDraw
    img = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy, r = 50, 50, 36
    gold, violet = (214, 160, 60, 255), (110, 76, 160, 255)
    gold_faint, violet_faint = (214, 160, 60, 170), (110, 76, 160, 70)
    for rr, c in ((r + 3, violet), (r - 3, gold)):
        d.ellipse((cx - rr, cy - rr, cx + rr, cy + rr), outline=c)
    for k in range(32):   # runes between the two rings
        if k % 8 == 0:
            continue      # leave room for the nodes
        a = k / 32 * 2 * math.pi
        x, y = cx + r * math.cos(a), cy + r * math.sin(a)
        if k % 2:
            d.line(((x - 1, y - 1), (x + 1, y + 1)), fill=violet)
        else:
            d.point((x, y), fill=gold)
    # an inner star, faint, joining the four places
    nodes = [(cx, cy - r), (cx + r, cy), (cx, cy + r), (cx - r, cy)]
    for i in range(4):
        d.line((nodes[i], nodes[(i + 1) % 4]), fill=violet_faint)
    # light running in from each node to the middle
    for (nx, ny) in nodes:
        length = math.hypot(cx - nx, cy - ny)
        t = 12 / length
        while t < 1 - 17 / length:
            x0, y0 = nx + (cx - nx) * t, ny + (cy - ny) * t
            x1, y1 = nx + (cx - nx) * (t + 0.06), ny + (cy - ny) * (t + 0.06)
            d.line(((x0, y0), (x1, y1)), fill=gold_faint)
            t += 0.12
        # a diamond under each offering's slot
        d.polygon(((nx, ny - 11), (nx + 11, ny), (nx, ny + 11), (nx - 11, ny)), outline=gold)
    # a soft glow ring in the middle, where the table stands
    d.ellipse((cx - 20, cy - 20, cx + 20, cy + 20), outline=gold_faint)
    return img


def rite_floor():
    """The magic circle the Soaring rite draws on the ground (client/RiteTableRenderer), laid flat:
    rite_circle_ring (128x128), stretched so its ring (48 from the middle) runs under the pedestals
    however far they are: a double ring and a faint square joining the four places; rite_circle_spot
    (32x32), drawn the same size under each pedestal; rite_circle_runes (128x128), the same size
    around the table, turning: rings of runes and a star inside."""
    from PIL import ImageDraw
    gold, pale, glow = (255, 206, 110), (255, 244, 200), (255, 180, 70)
    ring = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    d = ImageDraw.Draw(ring)
    c = 64
    for r, col, a in ((51, glow, 120), (49, gold, 230), (47, gold, 230), (45, glow, 100)):
        d.ellipse((c - r, c - r, c + r, c + r), outline=col + (a,))
    nodes = [(c, c - 48), (c + 48, c), (c, c + 48), (c - 48, c)]
    for i in range(4):
        d.line((nodes[i], nodes[(i + 1) % 4]), fill=gold + (90,))
    spot = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(spot)
    for r, col, a in ((15, glow, 110), (14, pale, 255), (11, gold, 220), (4, glow, 150)):
        d.ellipse((16 - r, 16 - r, 15 + r, 15 + r), outline=col + (a,))
    for k in range(8):   # little marks around the spot
        ang = k / 8 * 2 * math.pi
        d.point((15.5 + 12.5 * math.cos(ang), 15.5 + 12.5 * math.sin(ang)), fill=pale + (255,))
    runes = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    d = ImageDraw.Draw(runes)
    for r, a in ((36, 230), (28, 230), (12, 200)):
        d.ellipse((c - r, c - r, c + r, c + r), outline=gold + (a,))
    rng = random.Random(53)
    for k in range(24):   # runes between the rings
        ang = k / 24 * 2 * math.pi
        x, y = c + 32 * math.cos(ang), c + 32 * math.sin(ang)
        shape = rng.randint(0, 2)
        if shape == 0:
            d.line(((x - 1.5, y - 1.5), (x + 1.5, y + 1.5)), fill=pale + (255,))
        elif shape == 1:
            d.line(((x, y - 2), (x, y + 2)), fill=pale + (255,))
            d.point((x + 1, y - 1), fill=pale + (255,))
        else:
            d.ellipse((x - 1.5, y - 1.5, x + 1.5, y + 1.5), outline=pale + (255,))
    star = [(c + 28 * math.cos(-math.pi / 2 + k * 4 * math.pi / 5), c + 28 * math.sin(-math.pi / 2 + k * 4 * math.pi / 5))
            for k in range(6)]
    d.line(star, fill=gold + (170,))
    return ring, spot, runes


def rite_string():
    """A string of light (client/RiteTableRenderer), 16x16: across it a soft edge, a white-gold
    core and a soft edge; along it, brighter knots that run towards the book as it scrolls."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        knot = 0.75 + 0.25 * math.sin(y / 16 * 2 * math.pi * 2)
        for x in range(16):
            d = abs(x - 7.5) / 7.5           # 0 in the middle, 1 at the edges
            core = max(0.0, 1 - d * 2.2)
            glow = max(0.0, 1 - d) ** 1.6
            a = min(1.0, (glow * 0.6 + core) * knot)
            c = tuple(int(v) for v in (255, 200 + 55 * core, 110 + 145 * core))
            img.putpixel((x, y), c + (int(255 * a),))
    return img


def main():
    out = {
        os.path.join(BASE, "item", "dull_solarium_ingot.png"): dull_ingot(),
        os.path.join(BASE, "item", "sunstone_powder.png"): sunstone_powder(),
        os.path.join(BASE, "item", "waking_solarium_ingot.png"): waking_ingot(),
        os.path.join(BASE, "gui", "jei_waking.png"): jei_icons(),
        os.path.join(BASE, "gui", "rite_circle.png"): rite_circle(),
        os.path.join(BASE, "block", "liquid_sunstone_still.png"): liquid(16, 32, False),
        os.path.join(BASE, "block", "liquid_sunstone_flow.png"): liquid(32, 32, True),
    }
    ring, spot, runes = rite_floor()
    misc = os.path.join(BASE, "misc")
    os.makedirs(misc, exist_ok=True)
    out[os.path.join(misc, "rite_circle_ring.png")] = ring
    out[os.path.join(misc, "rite_circle_spot.png")] = spot
    out[os.path.join(misc, "rite_circle_runes.png")] = runes
    out[os.path.join(misc, "rite_string.png")] = rite_string()
    for path, img in out.items():
        img.save(path)
    for name in ("still", "flow"):
        with open(os.path.join(BASE, "block", f"liquid_sunstone_{name}.png.mcmeta"), "w") as f:
            json.dump({"animation": {"frametime": 2, "interpolate": True}}, f, indent=2)
            f.write("\n")
    print("wrote", len(out), "textures")


if __name__ == "__main__":
    main()
