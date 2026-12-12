#!/usr/bin/env python3
"""
Sample sounds for the App Store captures, made from scratch so nothing in a screenshot is someone
else's recording. Writes plain 24-bit stereo WAV files at 44.1 kHz, so the built-in 48 kHz presets
really convert them. The app reads them with its own reader and runs its own core on them, as the
hub's DESIGN.md asks ("Demo data goes through the real code path").

This is not the audio path, so `math.sin` and `random` are fine here.

    python3 appstore/make_samples.py OUT_DIR
"""

from __future__ import annotations

import math
import random
import struct
import sys
from pathlib import Path

RATE = 44100


def write_wav(path: Path, left: list[float], right: list[float], peak: float = 0.6) -> None:
    """24-bit PCM stereo, scaled so the loudest sample is `peak` (about -4.4 dBFS), so the
    app's normalize has something to do."""
    top = max(max(abs(v) for v in left), max(abs(v) for v in right)) or 1.0
    left = [v * peak / top for v in left]
    right = [v * peak / top for v in right]
    frames = bytearray()
    for l, r in zip(left, right):
        for v in (l, r):
            i = max(-8388608, min(8388607, int(round(v * 8388607))))
            frames += struct.pack("<i", i)[:3]
    fmt = struct.pack("<HHIIHH", 1, 2, RATE, RATE * 6, 6, 24)
    data = b"fmt " + struct.pack("<I", len(fmt)) + fmt + b"data" + struct.pack("<I", len(frames)) + bytes(frames)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"RIFF" + struct.pack("<I", 4 + len(data)) + b"WAVE" + data)


class Track:
    def __init__(self, seconds: float):
        self.n = int(seconds * RATE)
        self.l = [0.0] * self.n
        self.r = [0.0] * self.n

    def add(self, at: float, sound: list[float], pan: float = 0.0, gain: float = 1.0) -> None:
        start = int(at * RATE)
        gl, gr = gain * (1 - max(pan, 0)), gain * (1 + min(pan, 0))
        for k, v in enumerate(sound):
            i = start + k
            if i >= self.n:
                break
            self.l[i] += v * gl
            self.r[i] += v * gr


def kick(rnd: random.Random) -> list[float]:
    out, phase = [], 0.0
    for k in range(int(0.45 * RATE)):
        t = k / RATE
        f = 48 + 110 * math.exp(-t * 28)
        phase += 2 * math.pi * f / RATE
        out.append(math.sin(phase) * math.exp(-t * 7.5) + rnd.uniform(-1, 1) * 0.08 * math.exp(-t * 90))
    return out


def snare(rnd: random.Random) -> list[float]:
    out = []
    for k in range(int(0.3 * RATE)):
        t = k / RATE
        tone = math.sin(2 * math.pi * 190 * t) * math.exp(-t * 22) * 0.45
        noise = rnd.uniform(-1, 1) * math.exp(-t * 14) * 0.7
        out.append(tone + noise)
    return out


def hat(rnd: random.Random, length: float = 0.06) -> list[float]:
    out, prev = [], 0.0
    for k in range(int(length * RATE)):
        t = k / RATE
        x = rnd.uniform(-1, 1)
        out.append((x - prev) * 0.5 * math.exp(-t * (60 / length * 0.06)))
        prev = x
    return out


def clap(rnd: random.Random) -> list[float]:
    out = []
    for k in range(int(0.35 * RATE)):
        t = k / RATE
        env = sum(math.exp(-(t - d) * 70) for d in (0, 0.011, 0.022) if t >= d) * 0.4 + math.exp(-t * 9) * 0.3
        out.append(rnd.uniform(-1, 1) * env)
    return out


def tone(freq: float, seconds: float, decay: float, rnd: random.Random, noise: float = 0.0) -> list[float]:
    out = []
    for k in range(int(seconds * RATE)):
        t = k / RATE
        v = (math.sin(2 * math.pi * freq * t) + 0.35 * math.sin(2 * math.pi * freq * 2.01 * t)) * math.exp(-t * decay)
        out.append(v * 0.5 + rnd.uniform(-1, 1) * noise * math.exp(-t * decay))
    return out


def street_loop(rnd: random.Random) -> Track:
    """Two bars at 96 BPM with a short quiet lead-in and a tail, so trimming has a purpose."""
    beat = 60 / 96
    lead = 0.35
    tr = Track(lead + 8 * beat + 0.9)
    for k in range(int(tr.n)):  # room tone under everything
        v = rnd.uniform(-1, 1) * 0.006
        tr.l[k] += v
        tr.r[k] += v * 0.9
    for b in range(8):
        t = lead + b * beat
        if b % 4 in (0, 2) or b == 7:
            tr.add(t, kick(rnd), gain=0.62)
        if b % 4 in (1, 3):
            tr.add(t, snare(rnd), pan=0.1, gain=0.45)
        tr.add(t, hat(rnd), pan=-0.35, gain=0.28)
        tr.add(t + beat / 2, hat(rnd), pan=-0.35, gain=0.2)
    tr.add(lead + 6.5 * beat, hat(rnd, 0.3), pan=0.4, gain=0.22)
    return tr


def one_shot(sound: list[float], seconds: float, gain: float) -> Track:
    tr = Track(seconds)
    tr.add(0.0, sound, gain=gain)
    return tr


def main() -> None:
    out = Path(sys.argv[1])
    rnd = random.Random(1206)
    loop = street_loop(rnd)
    write_wav(out / "Street loop.wav", loop.l, loop.r)

    shots = {
        "Kick": one_shot(kick(rnd), 0.5, 0.8),
        "Snare": one_shot(snare(rnd), 0.35, 0.7),
        "Hat": one_shot(hat(rnd, 0.12), 0.15, 0.7),
        "Clap": one_shot(clap(rnd), 0.4, 0.8),
        "Open hat": one_shot(hat(rnd, 0.4), 0.45, 0.7),
        "Rim": one_shot(tone(820, 0.12, 40, rnd, 0.3), 0.15, 0.8),
        "Tom": one_shot(tone(140, 0.5, 9, rnd, 0.05), 0.55, 0.8),
        "Shaker": one_shot(hat(rnd, 0.18), 0.22, 0.7),
    }
    for name, tr in shots.items():
        write_wav(out / "Drums" / f"{name}.wav", tr.l, tr.r)

    field = {
        "Kitchen/Pan lid.wav": one_shot(tone(523, 1.6, 2.2, rnd, 0.05), 1.7, 0.6),
        "Kitchen/Glass.wav": one_shot(tone(1318, 1.2, 3.0, rnd, 0.02), 1.3, 0.5),
        "Kitchen/Kettle click.wav": one_shot(hat(rnd, 0.08), 0.2, 0.8),
        "Street/Bus stop.wav": one_shot(tone(98, 2.4, 0.8, rnd, 0.25), 2.5, 0.5),
        "Street/Door.wav": one_shot(kick(rnd), 0.6, 0.7),
        "Street/Bike bell.wav": one_shot(tone(2093, 1.0, 3.5, rnd), 1.1, 0.5),
        "Park/Stick.wav": one_shot(snare(rnd), 0.4, 0.6),
        "Park/Gate.wav": one_shot(tone(220, 1.4, 2.0, rnd, 0.15), 1.5, 0.6),
    }
    for rel, tr in field.items():
        write_wav(out / "Field recordings" / rel, tr.l, tr.r)


if __name__ == "__main__":
    main()
