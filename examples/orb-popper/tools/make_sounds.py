"""Generates the Orb Popper sound effects (mono 16-bit 44.1 kHz WAV) into ../assets/sounds.

The sounds are synthesized here, so they are part of this project and fall under its license.
Run with: python make_sounds.py
"""
import math
import os
import random
import struct
import wave

RATE = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "assets", "sounds")


def write(name, samples):
    peak = max(1e-9, max(abs(s) for s in samples))
    scale = 0.9 / peak
    with wave.open(os.path.join(OUT, name), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(s * scale * 32767)) for s in samples))


def tone(freq, seconds, decay, partials=((1.0, 1.0),), attack=0.004):
    n = int(RATE * seconds)
    out = []
    for i in range(n):
        t = i / RATE
        env = min(1.0, t / attack) * math.exp(-t * decay)
        out.append(env * sum(a * math.sin(2 * math.pi * freq * m * t) for m, a in partials))
    return out


def mix(length_seconds, *parts):
    """parts: (start_seconds, samples, gain)"""
    out = [0.0] * int(RATE * length_seconds)
    for start, samples, gain in parts:
        o = int(RATE * start)
        for i, s in enumerate(samples):
            if o + i < len(out):
                out[o + i] += s * gain
    return out


def pop():
    # downward pitch sweep plus a short noise burst
    n = int(RATE * 0.14)
    rnd = random.Random(1)
    out, phase = [], 0.0
    for i in range(n):
        t = i / RATE
        freq = 260 + 900 * math.exp(-t * 40)
        phase += 2 * math.pi * freq / RATE
        env = min(1.0, t / 0.002) * math.exp(-t * 32)
        noise = rnd.uniform(-1, 1) * math.exp(-t * 120) * 0.5
        out.append(env * math.sin(phase) + noise)
    return out


def gold():
    bell = ((1.0, 1.0), (2.0, 0.35), (3.0, 0.15))
    return mix(0.6, (0.0, tone(1318.5, 0.5, 9, bell), 0.8), (0.07, tone(1975.5, 0.5, 8, bell), 0.7))


def arpeggio(freqs, step, last_decay):
    harm = ((1.0, 1.0), (2.0, 0.3), (3.0, 0.1))
    parts = []
    for i, f in enumerate(freqs):
        last = i == len(freqs) - 1
        parts.append((i * step, tone(f, 0.6 if last else step * 2, last_decay if last else 14, harm), 0.6))
    return mix(step * (len(freqs) - 1) + 0.6, *parts)


def tick():
    return tone(1500, 0.05, 90, ((1.0, 1.0), (2.0, 0.2)), attack=0.001)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    write("pop.wav", pop())
    write("gold.wav", gold())
    write("start.wav", arpeggio((523.3, 659.3, 784.0, 1046.5), 0.08, 6))
    write("end.wav", arpeggio((784.0, 659.3, 523.3, 392.0), 0.12, 4))
    write("tick.wav", tick())
    print("written to", os.path.normpath(OUT))
