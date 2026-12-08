#!/usr/bin/env python3
"""The landmarks' own blocks (see landmarks/Landmarks.java): the great chain that bound the rift, and the man who
died at its pillars. Writes their textures (not the chain's: textures/block/big_chain.png is painted by hand), block and item models, blockstates and loot tables under
src/main/resources/. Needs Pillow.

  python3 tools/make_landmark_blocks.py

The chain: one link per block, built of halves (see chain_half): towards each side where the chain goes
on, a half that reaches 3 px into the next block and hooks through the next link, which is turned a
quarter round (twisted, by where it is); a link with nowhere to go on is closed inside its block. So
chains join along any axis, round corners and at branches (a heavy ring in the middle there).

The corpse is drawn with the vanilla skeleton's model (client/LandmarkRenderers); here only its block
files. The chains also get their recipes here.
"""
import json
import os
import random
import zlib

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
ASSETS = os.path.join(ROOT, "assets", "shatteredislands")
DATA = os.path.join(ROOT, "data", "shatteredislands")
NS = "shatteredislands"


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


# ---------------------------------------------------------------- textures

def chain_texture():
    """Dark, heavy iron, pitted and rust-flecked, lighter along the top-left edges."""
    rng = random.Random(7)
    img = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            base = 58 + rng.randint(-7, 7)
            if x == 0 or y == 0:
                base += 34
            elif x == 15 or y == 15:
                base -= 20
            r, g, b = base, base + 3, base + 10
            if rng.random() < 0.08:
                r, g, b = 92 + rng.randint(0, 20), 54, 34  # rust
            img.putpixel((x, y), (r, g, b, 255))
    return img


# ---------------------------------------------------------------- models

def faces(texture, size, uv=None, scatter=None):
    """All six faces of a box of the given (x, y, z) size, with UVs that fit in the texture: from its
    top-left corner, or with scatter (any value: what picks the spots) each face from a spot of its own."""
    w, h, d = (min(16, s) for s in size)
    sides = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
    out = {}
    for face, (fw, fh) in sides.items():
        if uv:
            face_uv = uv.get(face, uv.get("all"))
        elif scatter is not None:
            face_uv = scattered_uv(fw, fh, (scatter, face))
        else:
            face_uv = [0, 0, fw, fh]
        out[face] = {"texture": texture, "uv": face_uv}
    return out


def scattered_uv(fw, fh, key):
    """A fw x fh patch from a spot of its own in a 16x16 texture, picked by key (the same key, the same
    spot, every time the models are written), clear of the texture's outermost rows and columns: the lit
    top-left and dark bottom-right edges, which would show as a stripe through the face."""
    pick = zlib.crc32(json.dumps(key).encode())
    def spot(size, salt):
        room = int(15 - size)   # from 1 to 15 - size, so the patch stays within 1..15
        return 0 if room < 1 else 1 + (pick >> salt) % room
    u, v = spot(fw, 0), spot(fh, 8)
    return [u, v, u + fw, v + fh]


def box(frm, to, texture, uv=None, rotation=None, scatter=False):
    """One element. scatter: each face reads its own spot of the texture (see scattered_uv), not its top-left."""
    size = [to[i] - frm[i] for i in range(3)]
    element = {"from": frm, "to": to,
               "faces": faces(texture, size, uv, [frm, to, rotation] if scatter else None)}
    if rotation:
        element["rotation"] = rotation
    return element


DIRS = {"north": (2, -1), "south": (2, 1), "west": (0, -1), "east": (0, 1), "down": (1, -1), "up": (1, 1)}
# For each axis, the axis its link's two bars lie apart along: the first when not twisted, the second when twisted.
PLANES = {0: (1, 2), 1: (0, 2), 2: (0, 1)}


def chain_half(direction, end, twisted):
    """Half a link, from the middle of the block out towards one face: two bars and the bar across
    their end. A long half reaches 3 px into the next block, where the next link (turned the other way)
    hooks through it; a short one ends inside the block, closing the link there."""
    a, sign = DIRS[direction]
    o = PLANES[a][1 if twisted else 0]
    t = 3 - a - o
    reach = 19 if end == "long" else 15

    def seg(a0, a1, o0, o1):
        lo, hi = (a0, a1) if sign > 0 else (16 - a1, 16 - a0)
        frm, to = [0, 0, 0], [0, 0, 0]
        frm[a], to[a] = lo, hi
        frm[o], to[o] = o0, o1
        frm[t], to[t] = 6.5, 9.5
        return box(frm, to, "#chain", scatter=True)

    return [seg(8, reach, 3, 6), seg(8, reach, 10, 13), seg(reach - 3, reach, 6, 10)]


def broken_half(direction, twisted):
    """Half a link snapped through: one bar a stub, the other bent outwards, no end across them."""
    a, sign = DIRS[direction]
    o = PLANES[a][1 if twisted else 0]
    t = 3 - a - o

    def seg(a0, a1, o0, o1, rotation=None):
        lo, hi = (a0, a1) if sign > 0 else (16 - a1, 16 - a0)
        frm, to = [0, 0, 0], [0, 0, 0]
        frm[a], to[a] = lo, hi
        frm[o], to[o] = o0, o1
        frm[t], to[t] = 6.5, 9.5
        return box(frm, to, "#chain", rotation=rotation, scatter=True)

    origin = [8, 8, 8]
    origin[a] = 12 if sign > 0 else 4
    origin[o] = 13
    axis_name = "xyz"[t]
    return [seg(8, 10.5, 3, 6), seg(8, 12, 10, 13), seg(12, 14.5, 10, 13, {"origin": origin, "axis": axis_name, "angle": 22.5 * sign})]


def chain_models():
    """Multipart: a half link towards each side the chain goes on to (see BigChainBlock), turned by
    where the block is so neighbours always alternate, and a heavy ring in the middle where the
    chain turns a corner or branches."""
    textures = {"chain": f"{NS}:block/big_chain", "particle": f"{NS}:block/big_chain"}
    for old in ("big_chain.json", "big_chain_twisted.json"):
        path = os.path.join(ASSETS, "models", "block", old)
        if os.path.exists(path):
            os.remove(path)
    parts = []
    for direction in DIRS:
        for end in ("short", "long"):
            for twisted in (False, True):
                name = f"big_chain/{direction}_{end}_{int(twisted)}"
                write(os.path.join(ASSETS, "models", "block", name + ".json"),
                      {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": textures, "elements": chain_half(direction, end, twisted)})
                parts.append({"when": {direction: end, "twisted": str(twisted).lower()}, "apply": {"model": f"{NS}:block/{name}"}})
    write(os.path.join(ASSETS, "models", "block", "big_chain/knot.json"), {
        "parent": "minecraft:block/block", "ambientocclusion": False, "textures": textures,
        # One block, a little over 3 to 13 every way: every half's bars start inside it and come out through
        # its faces (none lies on a face of it), and a neighbour's hook (from 13 on) only meets a face, so
        # nothing pokes through anything at a corner.
        "elements": [box([2.75, 2.75, 2.75], [13.25, 13.25, 13.25], "#chain", scatter=True)]})
    names = list(DIRS)
    corners = []
    for i, d1 in enumerate(names):
        for d2 in names[i + 1:]:
            if DIRS[d1][0] != DIRS[d2][0]:
                corners.append({d1: "short|long", d2: "short|long"})
    parts.append({"when": {"OR": corners}, "apply": {"model": f"{NS}:block/big_chain/knot"}})
    write(os.path.join(ASSETS, "blockstates", "big_chain.json"), {"multipart": parts})
    write(os.path.join(ASSETS, "models", "block", "big_chain_item.json"), {
        "parent": "minecraft:block/block", "ambientocclusion": False, "textures": textures,
        "elements": chain_half("up", "short", False) + chain_half("down", "short", False)})
    write(os.path.join(ASSETS, "models", "item", "big_chain.json"), {"parent": f"{NS}:block/big_chain_item"})
    # The broken link: snapped through on the side it faces, whole halves where it is joined; joined to
    # nothing, closed across from the break (see BrokenBigChainBlock).
    opposite = {d: next(e for e in names if DIRS[e] == (DIRS[d][0], -DIRS[d][1])) for d in names}
    broken_parts = []
    for d in names:
        for tw in (False, True):
            twisted = {"twisted": str(tw).lower()}
            name = f"big_chain/{d}_broken_{int(tw)}"
            write(os.path.join(ASSETS, "models", "block", name + ".json"),
                  {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": textures, "elements": broken_half(d, tw)})
            broken_parts.append({"when": {"facing": d, **twisted}, "apply": {"model": f"{NS}:block/{name}"}})
            broken_parts.append({"when": {d: "true", **twisted}, "apply": {"model": f"{NS}:block/big_chain/{d}_long_{int(tw)}"}})
            broken_parts.append({"when": {"facing": opposite[d], **{e: "false" for e in names}, **twisted},
                                 "apply": {"model": f"{NS}:block/big_chain/{d}_short_{int(tw)}"}})
    corners = []
    for i, d1 in enumerate(names):
        for d2 in names:
            if DIRS[d1][0] != DIRS[d2][0]:
                corners.append({"facing": d1, d2: "true"})
                if names.index(d2) > i:
                    corners.append({d1: "true", d2: "true"})
    broken_parts.append({"when": {"OR": corners}, "apply": {"model": f"{NS}:block/big_chain/knot"}})
    write(os.path.join(ASSETS, "blockstates", "broken_big_chain.json"), {"multipart": broken_parts})
    write(os.path.join(ASSETS, "models", "block", "broken_big_chain_item.json"), {
        "parent": "minecraft:block/block", "ambientocclusion": False, "textures": textures,
        "elements": broken_half("up", False) + chain_half("down", "short", False)})
    write(os.path.join(ASSETS, "models", "item", "broken_big_chain.json"), {"parent": f"{NS}:block/broken_big_chain_item"})


def telescope_models():
    """A brass telescope on a wooden stand. The stand is the block's model; the tube is drawn turned
    to where it is aimed (client/TelescopeRenderer), about (8, 13, 8)."""
    legs = "minecraft:block/dark_oak_log"
    stand = [
        box([7.25, 0, 7.25], [8.75, 13, 8.75], "#leg", rotation={"origin": [8, 13, 8], "axis": "x", "angle": 22.5}),
        box([7.25, 0, 7.25], [8.75, 13, 8.75], "#leg", rotation={"origin": [8, 13, 8], "axis": "x", "angle": -22.5}),
        box([7.25, 0, 7.25], [8.75, 13, 8.75], "#leg", rotation={"origin": [8, 13, 8], "axis": "z", "angle": 22.5}),
        box([7.25, 0, 7.25], [8.75, 13, 8.75], "#leg", rotation={"origin": [8, 13, 8], "axis": "z", "angle": -22.5}),
        box([6.5, 11.5, 6.5], [9.5, 13, 9.5], "#brass"),
    ]
    tube = [
        box([6, 11, -3], [10, 15, 14], "#brass"),
        box([5.25, 10.25, 13], [10.75, 15.75, 19], "#dark_brass", {"south": [5, 5, 11, 11], "all": [0, 0, 6, 6]}),
        box([5.75, 10.75, 4], [10.25, 15.25, 5.5], "#dark_brass"),
        box([6.75, 11.75, -7], [9.25, 14.25, -3], "#leg"),
        box([7.5, 10, 7], [8.5, 11.5, 9], "#dark_brass"),
    ]
    tube[1]["faces"]["south"]["texture"] = "#lens"
    textures = {"leg": legs, "brass": "minecraft:block/cut_copper", "dark_brass": "minecraft:block/exposed_copper",
                "lens": "minecraft:block/tinted_glass", "particle": "minecraft:block/cut_copper"}
    write(os.path.join(ASSETS, "models", "block", "telescope.json"), {"parent": "minecraft:block/block", "textures": textures, "elements": stand})
    write(os.path.join(ASSETS, "models", "block", "telescope_tube.json"), {"parent": "minecraft:block/block", "textures": textures, "elements": tube})
    write(os.path.join(ASSETS, "models", "block", "telescope_item.json"), {"parent": "minecraft:block/block", "textures": textures,
                                                                            "elements": stand + tube})
    write(os.path.join(ASSETS, "models", "item", "telescope.json"), {"parent": f"{NS}:block/telescope_item"})
    write(os.path.join(ASSETS, "blockstates", "telescope.json"), {"variants": {
        f"facing={f}": {"model": f"{NS}:block/telescope"} for f in ("north", "south", "east", "west")}})
    write(os.path.join(DATA, "loot_table", "blocks", "telescope.json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:telescope"}],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    write(os.path.join(DATA, "recipe", "telescope.json"), {
        "type": "minecraft:crafting_shaped", "category": "decorations",
        "pattern": ["CYC", " S ", "S S"],
        "key": {"C": {"item": "minecraft:copper_ingot"}, "Y": {"item": "minecraft:spyglass"}, "S": {"item": "minecraft:stick"}},
        "result": {"count": 1, "id": f"{NS}:telescope"}})


def fallen_book_texture():
    """Violet leather, the back board (top left); page edges (top right); the inside of the pages, written on
    (bottom left); the outside of the first leaf left, bare now the front board is gone, the writing on its other
    side showing through (bottom right)."""
    rng = random.Random(5)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for x in range(16):
        for y in range(16):
            if y < 8 and x < 8:
                c = (74 + rng.randint(-8, 8), 40 + rng.randint(-6, 6), 108 + rng.randint(-8, 8))
                if rng.random() < 0.12:
                    c = (48, 24, 72)  # scuffs
                if x == 1 or y == 1 or x == 6 or y == 6:
                    c = (122, 84, 160)  # the tooled line round it
            elif y < 8:
                c = (222, 210, 180) if y % 2 == 0 else (190, 176, 146)
            else:
                c = (230 + rng.randint(-8, 4), 220 + rng.randint(-8, 4), 192 + rng.randint(-8, 4))
                if x < 8 and y % 2 == 1 and 1 <= x <= 6 and rng.random() < 0.7:
                    c = (110, 100, 90)  # lines of writing
                elif x >= 8 and y % 2 == 1 and 9 <= x <= 14 and rng.random() < 0.5:
                    c = (206, 192, 178)  # violet writing, faint through the leaf
                elif x >= 8 and rng.random() < 0.08:
                    c = (206, 188, 150)  # age
            img.putpixel((x, y), c + (255,))
    return img


def fallen_book_model():
    """The Mage's Notes, fallen open and face down: the two halves of the pages sloping away from the
    spine like a roof. Its front board was torn away with the pages before them, so the left half is bare
    paper; the right half still has its back board over it, violet leather, and the spine. A torn-out leaf
    lies apart. Built facing north (towards the lectern it slid off); client/PropRenderer turns it and
    tilts it so its north end rests on the lectern's foot."""
    cover = {"all": [0, 0, 8, 8]}
    edges = {"all": [8, 0, 16, 2], "down": [0, 8, 8, 16]}
    bare = dict(edges, up=[8, 8, 16, 16])
    leaf = {"all": [8, 8, 16, 16]}
    left = {"origin": [8, 3.5, 2], "axis": "z", "angle": 22.5}
    right = {"origin": [8, 3.5, 2], "axis": "z", "angle": -22.5}
    elements = [
        box([3, 2, -3], [8, 3.5, 7], "#book", bare, left),
        box([8, 2, -3], [13, 3.5, 7], "#book", edges, right),
        box([8, 3.5, -3.5], [13.5, 4, 7.5], "#book", cover, right),
        box([7.5, 3.4, -3.5], [8.5, 4.1, 7.5], "#book", cover),
        box([10.5, 0, 9.5], [14, 0.2, 13], "#book", leaf, {"origin": [12, 0, 11], "axis": "y", "angle": 22.5}),
    ]
    write(os.path.join(ASSETS, "models", "block", "fallen_book.json"), {
        "parent": "minecraft:block/block",
        "textures": {"book": f"{NS}:block/fallen_book", "particle": f"{NS}:block/fallen_book"},
        "elements": elements})


def prop_models():
    """The block an item lies about as (see PropBlock): the item itself is drawn by its renderer; the
    model is only the cobweb over it, whole or pulled aside against the wall (towards its facing)."""
    write(os.path.join(ASSETS, "models", "block", "prop.json"), {"textures": {"particle": "minecraft:item/paper"}})
    write(os.path.join(ASSETS, "models", "block", "prop_web.json"), {
        "parent": "minecraft:block/cross", "render_type": "minecraft:cutout", "textures": {"cross": "minecraft:block/cobweb"}})
    web = {"texture": "#web", "uv": [0, 0, 16, 16]}
    write(os.path.join(ASSETS, "models", "block", "prop_web_aside.json"), {
        "render_type": "minecraft:cutout", "ambientocclusion": False,
        "textures": {"web": "minecraft:block/cobweb", "particle": "minecraft:block/cobweb"},
        "elements": [
            {"from": [0.5, 0, 0.6], "to": [15.5, 15, 0.6], "shade": False, "faces": {"north": web, "south": web}},
            {"from": [0, 0, 1], "to": [8, 12, 1], "shade": False,
             "rotation": {"origin": [0, 0, 1], "axis": "y", "angle": -45},
             "faces": {"north": dict(web, uv=[8, 4, 16, 16]), "south": dict(web, uv=[0, 4, 8, 16])}},
        ]})
    parts = [{"apply": {"model": f"{NS}:block/prop"}},
             {"when": {"web": "covered"}, "apply": {"model": f"{NS}:block/prop_web"}}]
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        apply = {"model": f"{NS}:block/prop_web_aside"}
        if y:
            apply["y"] = y
        parts.append({"when": {"web": "aside", "facing": facing}, "apply": apply})
    write(os.path.join(ASSETS, "blockstates", "prop.json"), {"multipart": parts})


def corpse_model():
    """The skeleton is the vanilla skeleton's model, drawn sitting or fallen apart by
    client/LandmarkRenderers: the block's own model is empty but for its particles (bone)."""
    write(os.path.join(ASSETS, "models", "block", "corpse.json"), {"textures": {"particle": "minecraft:block/bone_block_side"}})
    for old in (os.path.join(ASSETS, "models", "block", "corpse_collapsed.json"), os.path.join(ASSETS, "textures", "block", "corpse.png")):
        if os.path.exists(old):
            os.remove(old)
    variants = {}
    for f in ("south", "west", "north", "east"):
        for collapsed in (False, True):
            variants[f"collapsed={str(collapsed).lower()},facing={f}"] = {"model": f"{NS}:block/corpse"}
    write(os.path.join(ASSETS, "blockstates", "corpse.json"), {"variants": variants})
    write(os.path.join(ASSETS, "models", "item", "corpse.json"), {"parent": "minecraft:item/generated",
                                                                    "textures": {"layer0": "minecraft:item/bone"}})


def chain_recipes():
    """Heavier than vanilla chain: a chain with four iron ingots round it; the broken link, three."""
    for name, pattern in (("big_chain", [" I ", "ICI", " I "]), ("broken_big_chain", [" I ", "IC ", " I "])):
        write(os.path.join(DATA, "recipe", name + ".json"), {
            "type": "minecraft:crafting_shaped", "category": "decorations", "pattern": pattern,
            "key": {"I": {"item": "minecraft:iron_ingot"}, "C": {"item": "minecraft:chain"}},
            "result": {"count": 1, "id": f"{NS}:{name}"}})


def loot_tables():
    for name in ("big_chain", "broken_big_chain"):
        write(os.path.join(DATA, "loot_table", "blocks", name + ".json"), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    # What is left of him: a few bones.
    write(os.path.join(DATA, "loot_table", "blocks", "corpse.json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:bone",
                                            "functions": [{"function": "minecraft:set_count",
                                                           "count": {"type": "minecraft:uniform", "min": 1, "max": 3}}]}]}]})


def main():
    tex = os.path.join(ASSETS, "textures", "block")
    os.makedirs(tex, exist_ok=True)
    # Not big_chain.png: that one is painted by hand now (chain_texture() is the generated first version, kept for reference).
    fallen_book_texture().save(os.path.join(tex, "fallen_book.png"))
    chain_models()
    telescope_models()
    fallen_book_model()
    prop_models()
    corpse_model()
    loot_tables()
    chain_recipes()
    print("wrote the big chain, the corpse, the telescope, the fallen book and the props")


if __name__ == "__main__":
    main()
