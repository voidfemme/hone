#!/usr/bin/env python3
"""Makes the apparatus's sounds (hone/src/main/assets/sounds). Python 3 only, nothing to install.

    python3 tools/make_sounds.py

Every sound is a small mono WAV worked out here from scratch. To use a recording instead, put a
.wav with the same name in the app's files/sounds folder (or in assets/sounds, and build).
stop, wrong, not-yet, here and failed are for what can't be done (Refusals in the app).
The note, tick and hum files come in three: -low, -high and -top are the lead's note times 1/2, 2
and 4. The app speeds each up or slows it down by at most an octave to reach any other pitch.
"""
import math, os, random, struct, wave

RATE = 44100
LEAD = 392.0  # G4, a pivot at speed 1
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "hone", "src", "main", "assets", "sounds")
rnd = random.Random(12)


def silence(ms):
    return [0.0] * int(RATE * ms / 1000)


def add(buf, at_ms, sound, gain=1.0):
    at = int(RATE * at_ms / 1000)
    buf.extend([0.0] * (at + len(sound) - len(buf)))
    for i, v in enumerate(sound):
        buf[at + i] += v * gain
    return buf


def struck(freq, ms, decay, partials=((1, 1.0),), attack=1.5):
    """A struck bar: each partial (multiple, level) rings and dies away, the higher ones sooner."""
    n = int(RATE * ms / 1000)
    a = RATE * attack / 1000
    out = []
    for i in range(n):
        t = i / RATE
        v = sum(g * math.sin(2 * math.pi * freq * m * t) * math.exp(-t * decay * math.sqrt(m)) for m, g in partials)
        out.append(v * min(1.0, i / a) * min(1.0, (n - i) / (RATE * 0.008)))
    return out


def tap(ms, decay, dull):
    """A short knock of noise. [dull] 0..1: how much of the hiss is taken off."""
    n = int(RATE * ms / 1000)
    out, low = [], 0.0
    for i in range(n):
        low += (1 - dull) * (rnd.uniform(-1, 1) - low)
        out.append(low * math.exp(-i / RATE * decay) * min(1.0, i / 20) * min(1.0, (n - i) / 200))
    return out


def pluck(freq, ms, damp):
    """A plucked string (Karplus-Strong)."""
    n = int(RATE * ms / 1000)
    size = int(RATE / freq)
    ring = [rnd.uniform(-1, 1) for _ in range(size)]
    for _ in range(3):
        ring = [(ring[i] + ring[i - 1]) / 2 for i in range(size)]
    out = []
    for i in range(n):
        k = i % size
        out.append(ring[k] * min(1.0, (n - i) / 400))
        ring[k] = damp * (ring[k] + ring[(k + 1) % size]) / 2
    return out


WOOD = ((1, 1.0), (2.76, 0.35), (5.4, 0.12))
BAR = ((1, 1.0), (4, 0.22), (10, 0.04))


def click(freq, gain):
    return add([v * gain for v in struck(freq, 45, 110, WOOD, 0.4)], 0, tap(9, 700, 0.35), 0.5 * gain)


def save(name, buf, peak):
    top = max(abs(v) for v in buf)
    data = b"".join(struct.pack("<h", int(32767 * peak * v / top)) for v in buf)
    with wave.open(os.path.join(OUT, name + ".wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE); w.writeframes(data)


def main():
    os.makedirs(OUT, exist_ok=True)
    save("connect", add(click(1050, 0.7), 38, click(1560, 1.0)), 0.75)
    save("part", add(click(1560, 0.8), 38, click(1050, 0.6)), 0.5)
    save("wall-on", add(struck(150, 130, 38, WOOD, 0.8), 0, tap(25, 260, 0.85), 0.9), 0.9)
    save("wall-off", add(struck(420, 60, 90, WOOD, 0.5), 0, tap(10, 600, 0.6), 0.4), 0.5)
    save("fold", struck(620, 60, 80, WOOD, 0.5), 0.55)
    save("unfold", struck(780, 60, 80, WOOD, 0.5), 0.55)
    save("lift", add(tap(30, 160, 0.75), 6, struck(900, 45, 100, WOOD), 0.5), 0.4)
    save("set-down", add(tap(30, 160, 0.85), 4, struck(330, 70, 70, WOOD), 0.9), 0.5)
    folding = silence(1)
    for k in range(4):
        add(folding, k * 34, click(900 + 170 * k, 0.5 + 0.12 * k))
    save("cursor", folding, 0.45)
    save("taut", pluck(294, 420, 0.985), 0.7)
    save("loose", pluck(220, 160, 0.9), 0.55)
    for name, times in (("low", 0.5), ("high", 2), ("top", 4)):
        f = LEAD * times
        # high notes sound louder to the ear, so they are saved quieter
        level = {"low": 0.8, "high": 0.5, "top": 0.32}[name]
        save("note-" + name, struck(f, 520, 7.5, BAR, 3), level)
        save("tick-" + name, struck(f, 90, 45, BAR, 1), level)
        # half a second is a whole number of waves, so it loops with no seam
        n = RATE // 2
        save("hum-" + name, [math.sin(2 * math.pi * f * i / RATE) + 0.18 * math.sin(4 * math.pi * f * i / RATE) for i in range(n)], level * 0.4)

    # what can't be done, softer than all the rest. Down for what is wrong, up for the way on.
    save("stop", add(struck(180, 90, 60, WOOD, 1.2), 0, tap(18, 300, 0.9), 0.7), 0.5)
    save("wrong", add(struck(LEAD, 110, 38, WOOD, 2), 95, struck(LEAD * 3 / 4, 170, 26, WOOD, 2)), 0.42)
    save("not-yet", struck(LEAD, 150, 28, WOOD, 2), 0.4)
    save("here", struck(LEAD * 3 / 2, 260, 16, BAR, 2), 0.4)
    save("failed", struck(LEAD / 2, 420, 9, BAR, 4), 0.55)


if __name__ == "__main__":
    main()
