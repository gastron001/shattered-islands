#!/usr/bin/env python3
"""Builds the six faces of the rift sky box.

Usage: python3 tools/make_rift_sky.py

Every pixel is coloured from its direction in 3D, so the faces join without seams: a dark violet
sky, drifting magenta nebula and stars. The wrap-around picture (seen through the central rift)
also has glowing cracks running across it; the sky box faces do not.
Writes src/main/resources/assets/shatteredislands/textures/environment/rift_sky_<face>.png, and the
same sky as one wrap-around picture, rift_space.png (longitude across, from straight up at the top
to straight down at the bottom; client/rift/CentralRift.java looks through its glass into it).
Needs Pillow and numpy.

Face orientation (the same as client/rift/RiftSky.java draws them), seen from inside the box:
north/east/south/west: top of the image is up. up: top of the image is north, looking up.
down: top of the image is north, looking down. You can replace the PNGs with your own art.
"""
import os

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources',
                   'assets', 'shatteredislands', 'textures', 'environment')
SIZE = 512
SPACE_WIDTH, SPACE_HEIGHT = 1536, 768
SEED = 1337

# name: (centre, right, down). Must match FACES in client/rift/RiftSky.java.
FACES = {
    'north': ((0, 0, -1), (1, 0, 0), (0, -1, 0)),
    'south': ((0, 0, 1), (-1, 0, 0), (0, -1, 0)),
    'east': ((1, 0, 0), (0, 0, 1), (0, -1, 0)),
    'west': ((-1, 0, 0), (0, 0, -1), (0, -1, 0)),
    'up': ((0, 1, 0), (-1, 0, 0), (0, 0, 1)),
    'down': ((0, -1, 0), (1, 0, 0), (0, 0, 1)),
}

rng = np.random.default_rng(SEED)
PERM = rng.permutation(256)
PERM = np.concatenate([PERM, PERM])
GRAD = rng.random(256)


def value_noise(p):
    """3D value noise in [0, 1], p has shape (..., 3)."""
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


def fbm(p, octaves=5):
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
    u, v = np.meshgrid(s, s)  # u across, v down
    d = (np.array(centre)[None, None, :] + u[..., None] * np.array(right)[None, None, :]
         + v[..., None] * np.array(down)[None, None, :])
    return d / np.linalg.norm(d, axis=-1, keepdims=True)


# Crack network: edges between cells around random points on the sphere.
CRACK_POINTS = rng.normal(size=(34, 3))
CRACK_POINTS /= np.linalg.norm(CRACK_POINTS, axis=1, keepdims=True)
# Stars: random directions with sizes and brightness.
STARS = rng.normal(size=(2600, 3))
STARS /= np.linalg.norm(STARS, axis=1, keepdims=True)
STAR_BRIGHT = rng.random(2600) ** 3


def colour(d, cracks=True):
    # Jitter the direction so crack lines wander.
    warp = np.stack([fbm(d * 4 + k * 5.1, 3) for k in range(3)], axis=-1) - 0.5
    dw = d + warp * 0.12
    dw /= np.linalg.norm(dw, axis=-1, keepdims=True)

    # Base: very dark violet, a little lighter towards the horizon.
    height = d[..., 1]
    base = np.array([0.05, 0.015, 0.09])[None, None, :] * (1 - 0.4 * np.abs(height))[..., None]
    base += np.array([0.10, 0.02, 0.12])[None, None, :] * (1 - np.abs(height))[..., None] ** 4

    # Nebula clouds.
    n = fbm(d * 2.2 + 3.0, 6)
    neb = np.clip((n - 0.45) * 2.6, 0, 1) ** 1.6
    n2 = fbm(d * 3.7 + 11.0, 5)
    neb2 = np.clip((n2 - 0.5) * 3.0, 0, 1) ** 2
    rgb = base + neb[..., None] * np.array([0.45, 0.08, 0.50]) + neb2[..., None] * np.array([0.10, 0.12, 0.45])

    # Stars.
    flat = d.reshape(-1, 3)
    star = np.zeros(flat.shape[0])
    for chunk in np.array_split(np.arange(len(STARS)), 13):
        dots = flat @ STARS[chunk].T
        ang = np.arccos(np.clip(dots, -1, 1)) * SIZE / 2  # roughly pixels on a face
        star = np.maximum(star, (np.exp(-(ang / 0.9) ** 2) * (0.35 + STAR_BRIGHT[chunk])).max(axis=1))
    rgb += star.reshape(d.shape[:-1])[..., None] * np.array([0.95, 0.85, 1.0])

    if not cracks:
        return np.clip(rgb, 0, 1)

    # Cracks: where the nearest two crack points are almost equally close.
    dots = dw.reshape(-1, 3) @ CRACK_POINTS.T
    ang = np.arccos(np.clip(dots, -1, 1))
    ang.sort(axis=1)
    edge = (ang[:, 1] - ang[:, 0]).reshape(d.shape[:-1])
    strength = fbm(d * 1.5 + 40.0, 3)  # some cracks bright, some faint
    width = 0.004 + 0.006 * strength
    core = np.exp(-(edge / width) ** 2)
    glow = np.exp(-(edge / (width * 6)) ** 2)
    fade = np.clip((strength - 0.3) * 2.5, 0, 1)
    rgb += (core * fade)[..., None] * np.array([1.0, 0.85, 1.0])
    rgb += (glow * fade)[..., None] * np.array([0.55, 0.10, 0.75])

    return np.clip(rgb, 0, 1)


def space_directions(rows):
    """Directions for some rows of the wrap-around picture. Must match CentralRift.spaceUv."""
    lon = ((np.arange(SPACE_WIDTH) + 0.5) / SPACE_WIDTH - 0.5) * 2 * np.pi
    theta = (rows + 0.5) / SPACE_HEIGHT * np.pi
    lon, theta = np.meshgrid(lon, theta)
    return np.stack([np.sin(lon) * np.sin(theta), np.cos(theta), -np.cos(lon) * np.sin(theta)], axis=-1)


def main():
    os.makedirs(OUT, exist_ok=True)
    blocks = [colour(space_directions(rows)) for rows in np.array_split(np.arange(SPACE_HEIGHT), 24)]
    rgb = np.concatenate(blocks, axis=0)
    Image.fromarray((rgb * 255).astype(np.uint8), 'RGB').save(os.path.join(OUT, 'rift_space.png'))
    print('wrote space')
    for name, (centre, right, down) in FACES.items():
        rgb = colour(directions(centre, right, down), cracks=False)
        Image.fromarray((rgb * 255).astype(np.uint8), 'RGB').save(os.path.join(OUT, f'rift_sky_{name}.png'))
        print('wrote', name)


if __name__ == '__main__':
    main()
