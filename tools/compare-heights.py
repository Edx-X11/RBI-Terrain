#!/usr/bin/env python3
# RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
"""Checks laser heights sit in the right place: tools/compare-heights.py laser.rbiterrain ordinary.rbiterrain

Slides one over the other and finds where they agree best. That should be at, or within a few cells of, no shift at all.
"""
import json, sys, zipfile
import numpy as np


def land(path):
    with zipfile.ZipFile(path) as z:
        t = json.loads(z.read("terrain.json"))
        names = z.namelist()
        name = next(n for n in names if n.startswith("height"))
        raw = z.read(name)
    print(path, names, {k: v for k, v in t.items() if not isinstance(v, (list, dict))})
    w, h = t["width"], t["height"]
    size = len(raw) // (w * h)
    a = np.frombuffer(raw, "<f4" if size == 4 else "<u2")[: w * h].reshape(h, w).astype(float)
    return a if size == 4 else t["minHeight"] + a / 65535 * (t["maxHeight"] - t["minHeight"]), t


def smooth(a, n):
    for axis in (0, 1):
        c = np.cumsum(np.insert(a, 0, 0, axis), axis)
        a = (np.take(c, range(n, c.shape[axis]), axis) - np.take(c, range(c.shape[axis] - n), axis)) / n
    return a


(a, t), (b, _) = land(sys.argv[1]), land(sys.argv[2])
d = a - b
print("difference: middle %.1f m, half within %.1f m, biggest %.1f m" % (np.median(d), np.median(abs(d - np.median(d))), abs(d).max()))
a, b = smooth(a, 9), smooth(b, 9)
m, best = 20, (1e9, 0, 0)
for y in range(-m, m + 1, 2):
    for x in range(-m, m + 1, 2):
        q = a[m:-m, m:-m] - b[m + y : b.shape[0] - m + y, m + x : b.shape[1] - m + x]
        best = min(best, (q.std(), x, y))
print("they agree best %d cells across and %d down from each other (%.2f m apart there)" % (best[1], best[2], best[0]))
sys.exit(0 if max(abs(best[1]), abs(best[2])) <= 8 and abs(np.median(d)) < 6 else 1)
