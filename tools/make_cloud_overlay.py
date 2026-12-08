#!/usr/bin/env python3
"""Draws the frame of mist shown around the screen inside a cloud (client/world/CloudOverlay.java):
thick soft white wisps at the edges, clear in the middle. Needs numpy and Pillow.
Writes src/main/resources/assets/shatteredislands/textures/misc/cloud_outline.png.

  python3 tools/make_cloud_overlay.py [--preview preview.png]
"""
import os
import sys

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "misc", "cloud_outline.png")
W, H = 512, 288
rng = np.random.default_rng(77)


def smooth_noise(scale, octaves=5):
    total = np.zeros((H, W))
    norm = 0.0
    amp = 1.0
    for o in range(octaves):
        cells = (int(W / scale * 2 ** o) + 2, int(H / scale * 2 ** o) + 2)
        grid = rng.random((cells[1], cells[0]))
        img = Image.fromarray((grid * 255).astype(np.uint8)).resize((W, H), Image.BICUBIC)
        total += np.asarray(img, dtype=float) / 255 * amp
        norm += amp
        amp *= 0.5
    return total / norm


ys, xs = np.mgrid[0:H, 0:W]
# Distance from the middle, as an ellipse that fits the screen.
d = np.sqrt(((xs + 0.5) / W - 0.5) ** 2 * 4 + ((ys + 0.5) / H - 0.5) ** 2 * 4)
wisps = smooth_noise(90)
edge = np.clip((d - 0.45 + (wisps - 0.5) * 0.5) / 0.55, 0, 1)
alpha = edge ** 1.4 * (0.75 + 0.25 * smooth_noise(40, 3))
alpha = np.clip(alpha, 0, 1)
shade = 0.9 + 0.1 * smooth_noise(30, 3)
rgb = np.stack([shade * 0.95, shade * 0.97, shade], axis=-1)
img = np.concatenate([rgb, alpha[..., None]], axis=-1)
os.makedirs(os.path.dirname(OUT), exist_ok=True)
Image.fromarray((img * 255).astype(np.uint8), "RGBA").save(OUT)
print("wrote", OUT)
if "--preview" in sys.argv:
    bg = Image.new("RGBA", (W, H), (60, 90, 140, 255))
    bg.alpha_composite(Image.open(OUT))
    bg.save(sys.argv[sys.argv.index("--preview") + 1])
