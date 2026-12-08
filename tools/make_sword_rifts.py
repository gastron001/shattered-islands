#!/usr/bin/env python3
"""Everything for the Solarium Sword's rifts (rift/SwordRifts.java) that is not code:
  - textures/entity/rift_cut.png and rift_cut_glow.png: the slash (dark inside, glowing violet lips;
    u runs across it, v along it) and the soft glow around it (client/RiftCutRenderer);
  - textures/item/rift_essence.png: the essence of magic, a bottle of the Rift Barrens' air, drawn
    over vanilla's bottle (read from the Minecraft resources ModDevGradle unpacked);
  - the sword pedestals, one per stone: block and item models (vanilla textures on one shape),
    blockstates, loot tables (the name kept if given at an anvil), recipes, the pickaxe tag;
  - the cloud's loot table: it only drops with Silk Touch.
Needs numpy and Pillow.

  python3 tools/make_sword_rifts.py
"""
import io
import json
import math
import os
import zipfile

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "shatteredislands")
DATA = os.path.join(RES, "data", "shatteredislands")
VANILLA = os.path.join(HERE, "..", "build", "moddev", "artifacts", "neoforge-21.1.268-client-extra-aka-minecraft-resources.jar")
MOD = "shatteredislands"

# id: (foot and top's rim, column (the engraving goes on it), top face, crafting block, crafting slab)
STONES = {
    "stone": ("stone_bricks", "smooth_stone", "smooth_stone", "stone_bricks", "stone_brick_slab"),
    "deepslate": ("deepslate_bricks", "polished_deepslate", "polished_deepslate", "polished_deepslate", "polished_deepslate_slab"),
    "blackstone": ("polished_blackstone_bricks", "polished_blackstone", "polished_blackstone", "polished_blackstone_bricks",
                   "polished_blackstone_brick_slab"),
    "sandstone": ("cut_sandstone", "sandstone_top", "sandstone_top", "cut_sandstone", "cut_sandstone_slab"),
    # No sunstone slab: polished sunstone where the others have one.
    "sunstone": (f"{MOD}:sunstone_bricks", f"{MOD}:polished_sunstone", f"{MOD}:polished_sunstone",
                 f"{MOD}:sunstone_bricks", f"{MOD}:polished_sunstone"),
}


def ns(name):
    """A vanilla name, or one already given with its namespace."""
    return name if ":" in name else f"minecraft:{name}"


def block_texture(name):
    space, path = ns(name).split(":")
    return f"{space}:block/{path}"


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def save(arr, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGBA").save(path)


def rift_cut():
    """32 across, 64 along: bright lips at both edges, a dark violet void between, a few stars in it."""
    w, h = 32, 64
    img = np.zeros((h, w, 4))
    rng = np.random.default_rng(7)
    for y in range(h):
        along = math.sin(math.pi * (y + 0.5) / h)  # brighter towards the middle of its length
        for x in range(w):
            u = abs((x + 0.5) / w * 2 - 1)  # 0 at the middle, 1 at the edge
            if u > 0.86:     # the lip: white-violet light
                c = np.array([235, 210, 255]) * (0.85 + 0.15 * along)
            elif u > 0.66:   # the light falling into the cut
                k = (u - 0.66) / 0.2
                c = np.array([60, 18, 110]) * (1 - k) + np.array([175, 95, 255]) * k
            else:            # the void
                k = u / 0.66
                c = np.array([6, 2, 16]) * (1 - k) + np.array([40, 10, 75]) * k
            img[y, x, :3] = c
            img[y, x, 3] = 255
    for _ in range(14):  # stars inside
        x, y = int(w / 2 + rng.normal() * 3), rng.integers(4, h - 4)
        if abs((x + 0.5) / w * 2 - 1) < 0.5:
            img[y, x, :3] = [220, 200, 255] if rng.random() < 0.5 else [150, 110, 230]
    return img


def rift_glow():
    """A soft violet haze, strongest along the middle, fading out across and towards the ends."""
    w, h = 32, 64
    img = np.zeros((h, w, 4))
    for y in range(h):
        along = math.sin(math.pi * (y + 0.5) / h) ** 0.6
        for x in range(w):
            u = abs((x + 0.5) / w * 2 - 1)
            a = max(0.0, 1 - u) ** 2.2 * along
            img[y, x] = [170, 90, 255, 255 * 0.75 * a]
    return img


def essence():
    """Vanilla's glass bottle, filled with swirling violet light, a spark or two in it."""
    with zipfile.ZipFile(VANILLA) as jar:
        bottle = Image.open(io.BytesIO(jar.read("assets/minecraft/textures/item/glass_bottle.png"))).convert("RGBA")
        liquid = Image.open(io.BytesIO(jar.read("assets/minecraft/textures/item/potion_overlay.png"))).convert("RGBA")
    out = np.array(bottle).astype(float)
    mask = np.array(liquid)[..., 3] > 0
    shade = np.array(liquid)[..., :3].mean(axis=2) / 255  # vanilla's overlay is grey: keep its shading
    ys, xs = np.nonzero(mask)
    top, bottom = ys.min(), ys.max()
    deep, light = np.array([70, 20, 140]), np.array([200, 140, 255])
    for y, x in zip(ys, xs):
        swirl = 0.5 + 0.5 * math.sin(x * 1.3 + y * 0.9)
        k = 0.35 * (1 - (y - top) / max(1, bottom - top)) + 0.45 * swirl
        c = (deep * (1 - k) + light * k) * (0.6 + 0.5 * shade[y, x])
        out[y, x, :3] = c
        out[y, x, 3] = 255
    for x, y in ((7, 10), (9, 12)):  # sparks
        if mask[y, x]:
            out[y, x] = [245, 230, 255, 255]
    return out


# The pedestal: half a block, four tiers stepping in (a trapezoid from any side), the front a framed plaque
# leaning back at 22.5 degrees along the steps, carrying the name. client/rift/SwordPedestalRenderer.java and
# rift/SwordPedestalBlock.java (its shape) use the same numbers.
PEDESTAL_HEIGHT = 8
PEDESTAL_TIERS = 4
PEDESTAL_INSET = (1, 3.5)          # how far in from the block's edge the bottom and the top tier are
PLAQUE = (3.5, 12.5)               # its sides (x)
PLAQUE_FRONT = 15                  # its front face, at the bottom (z)
PLAQUE_THICK, FRAME, FRAME_RAISE = 0.5, 1, 0.5
LEAN = 22.5


def pedestal_template():
    """One shape for every stone: tiers stepping in, a framed plaque on the front, a slot on top for the blade."""
    tan = math.tan(math.radians(LEAN))
    length = round(PEDESTAL_HEIGHT / math.cos(math.radians(LEAN)), 3)   # the plaque, along its slope
    step = PEDESTAL_HEIGHT / PEDESTAL_TIERS
    elements = []
    for i in range(PEDESTAL_TIERS):
        inset = round(PEDESTAL_INSET[0] + (PEDESTAL_INSET[1] - PEDESTAL_INSET[0]) * i / (PEDESTAL_TIERS - 1), 3)
        y0, y1 = step * i, step * (i + 1)
        # Its front behind the plaque, at the plaque's back at the tier's middle height.
        front = round(PLAQUE_FRONT - PLAQUE_THICK - tan * (y0 + y1) / 2, 3)
        faces = {d: {"texture": "#base"} for d in ("north", "south", "east", "west")}
        faces["up"] = {"texture": "#top"}
        if i == 0:
            faces["down"] = {"texture": "#base"}
        elements.append({"from": [inset, y0, inset], "to": [16 - inset, y1, front], "faces": faces})
    lean = {"origin": [8, 0, PLAQUE_FRONT], "axis": "x", "angle": -LEAN}
    x0, x1 = PLAQUE
    z0, z1 = PLAQUE_FRONT - PLAQUE_THICK, PLAQUE_FRONT
    plaque_faces = {d: {"texture": "#base"} for d in ("north", "east", "west", "up", "down")}
    plaque_faces["south"] = {"texture": "#side"}
    elements.append({"from": [x0, 0, z0], "to": [x1, length, z1], "rotation": lean, "faces": plaque_faces})
    raised = {d: {"texture": "#base"} for d in ("south", "east", "west", "up", "down")}
    top = round(length - FRAME, 3)
    for frm, to in (([x0, 0, z1], [x1, FRAME, z1 + FRAME_RAISE]), ([x0, top, z1], [x1, length, z1 + FRAME_RAISE]),
                    ([x0, FRAME, z1], [x0 + FRAME, top, z1 + FRAME_RAISE]),
                    ([x1 - FRAME, FRAME, z1], [x1, top, z1 + FRAME_RAISE])):
        elements.append({"from": frm, "to": to, "rotation": lean, "faces": raised})
    elements.append({"from": [4.5, PEDESTAL_HEIGHT, 7.5], "to": [11.5, PEDESTAL_HEIGHT + 0.05, 8.5],
                     "faces": {"up": {"texture": "#slot"}}})
    return {"parent": "minecraft:block/block", "textures": {"particle": "#side"}, "elements": elements}


def pedestals():
    """The sword pedestals' shared model, and per stone: models, blockstate, loot table, recipe, pickaxe tag."""
    write_json(os.path.join(ASSETS, "models", "block", "sword_pedestal.json"), pedestal_template())
    pickaxe_path = os.path.join(RES, "data", "minecraft", "tags", "block", "mineable", "pickaxe.json")
    with open(pickaxe_path, encoding="utf-8") as f:
        pickaxe = json.load(f)
    for stone, (base, side, top, block, slab) in STONES.items():
        name = f"{stone}_sword_pedestal"
        write_json(os.path.join(ASSETS, "models", "block", name + ".json"), {
            "parent": f"{MOD}:block/sword_pedestal",
            "textures": {"base": block_texture(base), "side": block_texture(side),
                         "top": block_texture(top), "slot": "minecraft:block/black_concrete"}})
        write_json(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": f"{MOD}:block/{name}"})
        # The front (where the name is) faces south in the model; turned to face the block's way.
        write_json(os.path.join(ASSETS, "blockstates", name + ".json"), {"variants": {
            f"facing={d}": ({"model": f"{MOD}:block/{name}", "y": y} if y else {"model": f"{MOD}:block/{name}"})
            for d, y in (("south", 0), ("west", 90), ("north", 180), ("east", 270))}})
        write_json(os.path.join(DATA, "loot_table", "blocks", name + ".json"), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "bonus_rolls": 0,
                       "entries": [{"type": "minecraft:item", "name": f"{MOD}:{name}",
                                    "functions": [{"function": "minecraft:copy_name", "source": "block_entity"}]}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
        write_json(os.path.join(DATA, "recipe", name + ".json"), {
            "type": "minecraft:crafting_shaped", "category": "misc",
            "pattern": ["SNS", " B ", "BBB"],
            "key": {"S": {"item": ns(slab)}, "N": {"item": f"{MOD}:solarium_nugget"},
                    "B": {"item": ns(block)}},
            "result": {"count": 1, "id": f"{MOD}:{name}"}})
        if f"{MOD}:{name}" not in pickaxe["values"]:
            pickaxe["values"].append(f"{MOD}:{name}")
    write_json(pickaxe_path, pickaxe)


def main():
    save(rift_cut(), os.path.join(ASSETS, "textures", "entity", "rift_cut.png"))
    save(rift_glow(), os.path.join(ASSETS, "textures", "entity", "rift_cut_glow.png"))
    save(essence(), os.path.join(ASSETS, "textures", "item", "rift_essence.png"))
    write_json(os.path.join(ASSETS, "models", "item", "rift_essence.json"),
               {"parent": "minecraft:item/generated", "textures": {"layer0": f"{MOD}:item/rift_essence"}})

    pedestals()

    write_json(os.path.join(DATA, "loot_table", "blocks", "cloud.json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1,
                   "entries": [{"type": "minecraft:item", "name": f"{MOD}:cloud"}],
                   "conditions": [{"condition": "minecraft:match_tool", "predicate": {"predicates": {
                       "minecraft:enchantments": [{"enchantments": "minecraft:silk_touch", "levels": {"min": 1}}]}}}]}]})
    print("wrote the rift textures, the essence, the sword pedestals and the cloud's loot table")


if __name__ == "__main__":
    main()
