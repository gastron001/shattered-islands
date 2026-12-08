#!/usr/bin/env python3
"""The Shattered Islands are made of vanilla blocks; where the world broke (at the islands' edges,
and all about the rift) the rock and soil are blocks of the mod's own, which drop the vanilla ones
(see CrackedBlock). They look just like the vanilla blocks: their models draw the vanilla texture
(referenced, not copied). They used to have cracks drawn over them, with the rift glowing in them in
the Rift Barrens; those are gone, and this removes their files.

Writes, under src/main/resources/assets/shatteredislands/:
  models/block/...  and  blockstates/...   for every Shattered block
  models/item/...   for the warped grass (the islands' own plant, with a texture of its own,
                    made from short grass and warped roots)

The warped grass is made from the vanilla textures, read from the Minecraft client jar (found in
the Gradle cache, or given with --jar). Needs Pillow.

  python3 tools/make_cracked_blocks.py [--jar minecraft_client.jar]
"""
import glob
import io
import json
import os
import sys
import zipfile

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets",
                    "shatteredislands")
NS = "shatteredislands"
CRACKED = {"shattered_stone": "stone", "shattered_cobblestone": "cobblestone", "shattered_andesite": "andesite",
           "shattered_dirt": "dirt"}
# Blocks the islands no longer have (they are made of vanilla blocks now): their files are removed.
GONE = ["shattered_grass_block", "shattered_grass", "shattered_oak_log", "shattered_birch_log", "shattered_spruce_log",
        "shattered_oak_leaves", "shattered_birch_leaves", "shattered_spruce_leaves"]


def vanilla_jar():
    if "--jar" in sys.argv:
        return sys.argv[sys.argv.index("--jar") + 1]
    found = glob.glob(os.path.expanduser("~/.gradle/caches/neoformruntime/artifacts/minecraft_*_client.jar"))
    if not found:
        sys.exit("Minecraft client jar not found; give it with --jar")
    return found[0]


def vanilla_texture(jar, name):
    with zipfile.ZipFile(jar) as z:
        return Image.open(io.BytesIO(z.read(f"assets/minecraft/textures/block/{name}.png"))).convert("RGBA")


def write(path, obj):
    path = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def cube_block(block, vanilla):
    """A cracked block: the vanilla block's look (a whole one is the vanilla block, see CrackedBlock)."""
    write(f"models/block/{block}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"minecraft:block/{vanilla}"}})
    write(f"blockstates/{block}.json", {"variants": {"": {"model": f"{NS}:block/{block}"}}})


def warped_grass(jar):
    """The islands' own plant: the shape of short grass in the colours of warped roots, a few root
    strands showing through. Not tinted."""
    grass = vanilla_texture(jar, "short_grass")
    roots = vanilla_texture(jar, "warped_roots")
    colours = sorted((p for p in roots.get_flattened_data() if p[3] > 0), key=lambda p: p[0] + p[1] + p[2])
    out = Image.new("RGBA", grass.size, (0, 0, 0, 0))
    for x in range(grass.width):
        for y in range(grass.height):
            g = grass.getpixel((x, y))
            r = roots.getpixel((x, y))
            if g[3] == 0 and r[3] == 0:
                continue
            if g[3] == 0:
                if x % 5 == 2 and grass.height // 4 < y < grass.height * 2 // 3:
                    out.putpixel((x, y), r)  # now and then a root strand between the blades
                continue
            shade = (g[0] + g[1] + g[2]) / (3 * 255)
            c = colours[min(len(colours) - 1, int(shade * len(colours)))]
            if r[3] > 0:
                c = tuple((a + b) // 2 for a, b in zip(c[:3], r[:3])) + (255,)
            out.putpixel((x, y), c[:3] + (255,))
    os.makedirs(os.path.join(ROOT, "textures", "block"), exist_ok=True)
    out.save(os.path.join(ROOT, "textures", "block", "shattered_warped_grass.png"))
    write("models/block/shattered_warped_grass.json", {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout",
                                                       "textures": {"cross": f"{NS}:block/shattered_warped_grass"}})
    write("models/item/shattered_warped_grass.json", {"parent": "minecraft:item/generated",
                                                      "textures": {"layer0": f"{NS}:block/shattered_warped_grass"}})


def remove_gone():
    for block in GONE:
        for path in glob.glob(os.path.join(ROOT, "models", "block", block + "*.json")) + [
                os.path.join(ROOT, "blockstates", block + ".json"), os.path.join(ROOT, "models", "item", block + ".json")]:
            if os.path.exists(path):
                os.remove(path)
    # The cracks drawn over the cracked blocks, and the rift in them, are gone.
    for path in glob.glob(os.path.join(ROOT, "models", "block", "shattered_*_cracked_*.json")) + [
            os.path.join(ROOT, "models", "block", name + ".json")
            for name in ("cracked_cube", "cracked_column", "cracked_column_horizontal")]:
        if os.path.exists(path):
            os.remove(path)
    cracks = os.path.join(ROOT, "textures", "block", "cracks")
    for path in glob.glob(os.path.join(cracks, "*.png")):
        os.remove(path)
    if os.path.isdir(cracks) and not os.listdir(cracks):
        os.rmdir(cracks)
    for item in ("shattered_stone", "shattered_cobblestone", "shattered_andesite", "shattered_dirt"):
        path = os.path.join(ROOT, "models", "item", item + ".json")  # no items of their own any more
        if os.path.exists(path):
            os.remove(path)


def main():
    jar = vanilla_jar()
    for block, vanilla in CRACKED.items():
        cube_block(block, vanilla)
    warped_grass(jar)
    remove_gone()
    print("wrote", len(CRACKED), "cracked block models and blockstates, and the warped grass")


if __name__ == "__main__":
    main()
