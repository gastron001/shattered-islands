#!/usr/bin/env python3
"""Makes the Shattered Islands' wind loop (client/world/WindSound.java): 24 seconds of soft rushing
wind with a low rumble, a faint whistle and slow gusts, built in the frequency domain so it loops
without a seam. Needs numpy and ffmpeg (to encode Ogg Vorbis).
Writes src/main/resources/assets/shatteredislands/sounds/ambient/wind.ogg.

  python3 tools/make_wind_sound.py
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources",
                   "assets", "shatteredislands", "sounds", "ambient", "wind.ogg")
RATE = 44100
SECONDS = 24
N = RATE * SECONDS
rng = np.random.default_rng(31)


def shaped_noise(shape):
    """Noise with the given amplitude per frequency (Hz -> gain); periodic over the loop."""
    freqs = np.fft.rfftfreq(N, 1 / RATE)
    spectrum = shape(freqs) * np.exp(2j * np.pi * rng.random(freqs.size))
    spectrum[0] = 0
    out = np.fft.irfft(spectrum, N)
    return out / np.max(np.abs(out))


def band(f, lo, hi, slope=1.0):
    """Smooth band-pass gain, falling off like 1/f^slope above lo."""
    with np.errstate(divide="ignore", invalid="ignore"):
        g = np.where(f > 0, (lo / np.maximum(f, 1)) ** slope, 0)
    g = np.minimum(g, 1) * (1 / (1 + (lo / np.maximum(f, 1)) ** 4))
    return g * (1 / (1 + (f / hi) ** 4))


t = np.arange(N) / RATE


def loop_sine(cycles, phase=0.0):
    """A sine that fits a whole number of times into the loop, so the loop stays seamless."""
    return np.sin(2 * np.pi * cycles * t / SECONDS + phase)


# Gusts: slow swells (whole cycles per loop).
gust = 0.55 + 0.25 * loop_sine(2, 0.4) + 0.12 * loop_sine(5, 2.1) + 0.08 * loop_sine(9, 4.0)
gust = np.clip(gust, 0.2, 1.0)

rush = shaped_noise(lambda f: band(f, 120, 2400, 0.9))
rumble = shaped_noise(lambda f: band(f, 25, 140, 1.5))
# A faint whistle: a narrow band whose pitch rises with the gusts (two layers crossfaded).
whistle_a = shaped_noise(lambda f: np.exp(-((f - 620) / 45) ** 2))
whistle_b = shaped_noise(lambda f: np.exp(-((f - 880) / 55) ** 2))
whistle = whistle_a * (1 - gust) + whistle_b * gust

mix = rush * (0.35 + 0.65 * gust) * 0.55 + rumble * (0.5 + 0.5 * gust) * 0.45 + whistle * gust ** 2 * 0.12
mix /= np.max(np.abs(mix))
mix *= 0.8

pcm = (mix * 32767).astype(np.int16)
os.makedirs(os.path.dirname(OUT), exist_ok=True)
with tempfile.TemporaryDirectory() as tmp:
    wav = os.path.join(tmp, "wind.wav")
    with wave.open(wav, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(pcm.tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "3", OUT], check=True)
print("wrote", os.path.relpath(OUT))
