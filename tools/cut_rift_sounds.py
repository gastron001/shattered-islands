#!/usr/bin/env python3
"""Cuts the rift sounds out of longer source recordings.

Usage: python3 tools/cut_rift_sounds.py sound_sources/

The source files (from Pixabay, by SoundReality and Universfield) are kept in sound_sources/,
outside the mod. Every clip is made mono (Minecraft only places mono sounds in the world), given
short fades so it starts and ends cleanly, and brought to a common loudness. Writes
src/main/resources/assets/shatteredislands/sounds/rift/<name>.ogg. Needs ffmpeg (with libvorbis) and numpy.
"""
import os
import subprocess
import sys

import numpy as np

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources',
                   'assets', 'shatteredislands', 'sounds', 'rift')

CRACKLING = 'soundreality-crackling-292696.ogg'
BASS = 'soundreality-crackle-bass-188711.ogg'
STATIC = 'soundreality-static-electicity-193505.ogg'
SIGNAL = 'soundreality-radio-signal-264961.ogg'
DRONE = 'soundreality-radioactive-zone-525013.ogg'
SHATTER = 'universfield-glass-shatter-291049.ogg'

# name: (source, start s, end s, fade in s, fade out s, target loudness dBFS RMS or None = peak normalise)
CLIPS = {
    # Fine crackling, from different stretches so each sounds a little different.
    'crackle_1': (CRACKLING, 3.0, 5.0, 0.05, 0.3, -20),
    'crackle_2': (CRACKLING, 9.5, 11.5, 0.05, 0.3, -20),
    'crackle_3': (CRACKLING, 17.0, 19.2, 0.05, 0.3, -20),
    'crackle_4': (CRACKLING, 25.5, 27.3, 0.05, 0.3, -20),
    # Heavier crackling with a low rumble.
    'crackle_bass_1': (BASS, 1.4, 3.8, 0.08, 0.4, -22),
    'crackle_bass_2': (BASS, 7.0, 9.4, 0.08, 0.4, -22),
    'crackle_bass_3': (BASS, 12.0, 14.6, 0.08, 0.4, -22),
    # Single electric bursts, cut between the quiet gaps.
    'static_1': (STATIC, 1.7, 2.7, 0.02, 0.15, -21),
    'static_2': (STATIC, 4.7, 5.85, 0.02, 0.15, -21),
    'static_3': (STATIC, 9.8, 10.9, 0.02, 0.15, -21),
    'static_4': (STATIC, 16.15, 17.9, 0.02, 0.2, -21),
    'static_5': (STATIC, 21.85, 23.4, 0.02, 0.2, -21),
    # Warbling signal, for when the cracks spread.
    'signal_1': (SIGNAL, 2.0, 5.5, 0.3, 0.8, -24),
    'signal_2': (SIGNAL, 12.0, 15.5, 0.3, 0.8, -24),
    # Low drone for the central rift, from the louder part of the recording.
    'hum_1': (DRONE, 10.0, 18.5, 1.0, 1.5, -22),
    'hum_2': (DRONE, 31.0, 39.5, 1.0, 1.5, -22),
    # The rift breaking open.
    'shatter': (SHATTER, 0.0, 3.1, 0.0, 0.4, None),
}


def decode(path, start, end):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-ss', str(start), '-to', str(end), '-i', path,
                          '-ac', '1', '-f', 'f32le', '-'], check=True, capture_output=True).stdout
    return np.frombuffer(raw, dtype=np.float32)


def main():
    source_dir = sys.argv[1]
    os.makedirs(OUT, exist_ok=True)
    for name, (source, start, end, fade_in, fade_out, target) in CLIPS.items():
        path = os.path.join(source_dir, source)
        samples = decode(path, start, end)
        peak = 20 * np.log10(np.abs(samples).max() + 1e-9)
        if target is None:
            gain = -1.0 - peak
        else:
            rms = 20 * np.log10(np.sqrt(np.mean(samples ** 2)) + 1e-9)
            gain = min(target - rms, -1.0 - peak)  # never clip
        length = end - start
        filters = [f'afade=t=in:d={fade_in}' if fade_in > 0 else None,
                   f'afade=t=out:st={length - fade_out:.3f}:d={fade_out}',
                   f'volume={gain:.2f}dB']
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ss', str(start), '-to', str(end), '-i', path,
                        '-ac', '1', '-ar', '44100', '-af', ','.join(f for f in filters if f),
                        '-c:a', 'libvorbis', '-q:a', '5', os.path.join(OUT, name + '.ogg')], check=True)
        print(f'{name}: {length:.1f}s, gain {gain:+.1f} dB')


if __name__ == '__main__':
    main()
