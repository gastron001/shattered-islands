#!/usr/bin/env python3
"""Builds the six faces of the Shattered Islands' night sky (client/world/StarSky.java).

A deep navy sky with a band of glowing blue nebula clouds across it (brightest in a few
cyan-white knots, broken up by darker dust lanes), crowded with small white stars and a few
larger blue ones. Every pixel is coloured from its direction in 3D, so the faces join without
seams. The band lies on the great circle around BAND_NORMAL, which must match BAND_NORMAL in
client/world/StarSky.java.

Writes src/main/resources/assets/shatteredislands/textures/environment/star_sky_<face>.png.
Needs numpy and Pillow.

  python3 tools/make_star_sky.py [--preview preview.png]
"""
import os
import sys

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "textures", "environment")
SIZE = 512
SEED = 4242

# name: (centre, right, down). Must match FACES in client/world/StarSky.java (the same as the rift sky's).
FACES = {
    'north': ((0, 0, -1), (1, 0, 0), (0, -1, 0)),
    'south': ((0, 0, 1), (-1, 0, 0), (0, -1, 0)),
    'east': ((1, 0, 0), (0, 0, 1), (0, -1, 0)),
    'west': ((-1, 0, 0), (0, 0, -1), (0, -1, 0)),
    'up': ((0, 1, 0), (-1, 0, 0), (0, 0, 1)),
    'down': ((0, -1, 0), (1, 0, 0), (0, 0, 1)),
}
BAND_NORMAL = np.array([0.35, 0.55, 0.76])
BAND_NORMAL /= np.linalg.norm(BAND_NORMAL)

rng = np.random.default_rng(SEED)
PERM = rng.permutation(256)
PERM = np.concatenate([PERM, PERM])
GRAD = rng.random(256)


def value_noise(p):
    i = np.floor(p).astype(np.int64)
    f = p - i
    f = f * f * (3 - 2 * f)
    i &= 255

    def h(dx, dy, dz):
        return GRAD[PERM[PERM[PERM[(i[..., 0] + dx) & 255] + ((i[..., 1] + dy) & 255)] + ((i[..., 2] + dz) & 255)]]

    x0 = h(0, 0, 0) * (1 - f[..., 0]) + h(1, 0, 0) * f[..., 0]
    x1 = h(0, 1, 0) * (1 - f[..., 0]) + h(1, 1, 0) * f[..., 0]
    x2 = h(0, 0, 1) * (1 - f[..., 0]) + h(1, 0, 1) * f[..., 0]
    x3 = h(0, 1, 1) * (1 - f[..., 0]) + h(1, 1, 1) * f[..., 0]
    y0 = x0 * (1 - f[..., 1]) + x1 * f[..., 1]
    y1 = x2 * (1 - f[..., 1]) + x3 * f[..., 1]
    return y0 * (1 - f[..., 2]) + y1 * f[..., 2]


def fbm(p, octaves=6):
    total = np.zeros(p.shape[:-1])
    amp, freq, norm = 1.0, 1.0, 0.0
    for o in range(octaves):
        total += value_noise(p * freq + o * 17.3) * amp
        norm += amp
        amp *= 0.5
        freq *= 2.0
    return total / norm


def directions(centre, right, down):
    s = (np.arange(SIZE) + 0.5) / SIZE * 2 - 1
    u, v = np.meshgrid(s, s)
    d = (np.array(centre)[None, None, :] + u[..., None] * np.array(right)[None, None, :]
         + v[..., None] * np.array(down)[None, None, :])
    return d / np.linalg.norm(d, axis=-1, keepdims=True)


# Stars: mostly tiny and white, some bigger, a few glowing blue.
N_STARS = 11000
STARS = rng.normal(size=(N_STARS, 3))
STARS /= np.linalg.norm(STARS, axis=1, keepdims=True)
BRIGHT = rng.random(N_STARS) ** 6
BLUE = rng.random(N_STARS) < 0.004


def sky(d):
    # Bend the directions a little so the clouds look torn, not round.
    warp = np.stack([fbm(d * 3 + k * 7.7, 4) for k in range(3)], axis=-1) - 0.5
    dw = d + warp * 0.35
    dw /= np.linalg.norm(dw, axis=-1, keepdims=True)

    off = np.arcsin(np.clip(dw @ BAND_NORMAL, -1, 1))
    band = np.exp(-(off / 0.42) ** 2)

    clouds = fbm(dw * 2.6 + 4.0)
    clouds = np.clip((clouds - 0.36) * 2.6, 0, 1) * (0.2 + 0.8 * band)
    dust = fbm(dw * 5.5 + 21.0, 5)
    clouds *= 1 - 0.65 * np.clip((dust - 0.54) * 4, 0, 1)
    knots = np.clip((fbm(dw * 3.4 + 9.0, 5) - 0.5) * 3.2, 0, 1) ** 1.6 * band * clouds

    base = np.array([0.01, 0.04, 0.10])
    rgb = base + clouds[..., None] * np.array([0.05, 0.30, 0.72]) * (0.55 + 0.45 * band[..., None])
    rgb += knots[..., None] * np.array([0.12, 0.62, 0.85])
    # A faint sheen of countless far stars along the band.
    rgb += (band * 0.03)[..., None] * np.array([0.5, 0.7, 1.0])
    return rgb


def splat(img, cx, cy, radius, colour, strength):
    r = int(np.ceil(radius * 3))
    x0, x1 = max(0, int(cx) - r), min(SIZE, int(cx) + r + 1)
    y0, y1 = max(0, int(cy) - r), min(SIZE, int(cy) + r + 1)
    if x0 >= x1 or y0 >= y1:
        return
    ys, xs = np.mgrid[y0:y1, x0:x1]
    w = np.exp(-((xs + 0.5 - cx) ** 2 + (ys + 0.5 - cy) ** 2) / (2 * radius ** 2)) * strength
    img[y0:y1, x0:x1] += w[..., None] * np.array(colour)


def face(name):
    centre, right, down = (np.array(v, dtype=float) for v in FACES[name])
    img = sky(directions(centre, right, down))
    # Stars that fall on this face.
    for i in range(N_STARS):
        s = STARS[i]
        depth = s @ centre
        if depth <= 0:
            continue
        p = s / depth
        u, v = p @ right, p @ down
        if abs(u) > 1.02 or abs(v) > 1.02:
            continue
        cx, cy = (u + 1) / 2 * SIZE, (v + 1) / 2 * SIZE
        b = BRIGHT[i]
        if BLUE[i]:
            splat(img, cx, cy, 4 + 4 * b, (0.12, 0.35, 0.95), 0.45)
            splat(img, cx, cy, 0.9, (0.8, 0.9, 1.0), 1.2)
        else:
            splat(img, cx, cy, 0.4 + 0.6 * b, (0.9, 0.95, 1.0), 0.45 + 1.1 * b)
    return Image.fromarray((np.clip(img, 0, 1) ** (1 / 1.1) * 255).astype(np.uint8), "RGB")


def main():
    os.makedirs(OUT, exist_ok=True)
    faces = {}
    for name in FACES:
        faces[name] = face(name)
        faces[name].save(os.path.join(OUT, "star_sky_" + name + ".png"), optimize=True)
        print("wrote star_sky_" + name)
    if "--preview" in sys.argv:
        order = ['west', 'north', 'east', 'south']
        sheet = Image.new("RGB", (SIZE * 4, SIZE))
        for i, n in enumerate(order):
            sheet.paste(faces[n], (i * SIZE, 0))
        sheet.resize((SIZE * 2, SIZE // 2)).save(sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()
