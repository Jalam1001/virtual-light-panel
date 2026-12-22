"""Writes the PNG app icons (no third-party libraries): a dark tile with a
warm radial glow, matching icons/icon.svg."""
import math, struct, sys, zlib

def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))

STOPS = [(0.0, (255, 246, 220)), (0.36, (255, 181, 71)), (0.72, (138, 59, 18)), (1.0, (42, 19, 8))]

def grad(t):
    for (t0, c0), (t1, c1) in zip(STOPS, STOPS[1:]):
        if t <= t1:
            return lerp(c0, c1, (t - t0) / (t1 - t0))
    return STOPS[-1][1]

def png(size, path):
    rows = []
    bg = (13, 15, 18)
    m, r = size * 0.125, size * 0.125
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            inside = m <= x < size - m and m <= y < size - m
            if inside:
                # rounded corners of the inner tile
                cx = min(max(x, m + r), size - m - r)
                cy = min(max(y, m + r), size - m - r)
                inside = (x - cx) ** 2 + (y - cy) ** 2 <= r * r
            if inside:
                d = math.hypot(x - size / 2, y - size * 0.55) / (size / 2)
                row += bytes(grad(min(1.0, d)))
            else:
                row += bytes(bg)
        rows.append(bytes(row))
    raw = zlib.compress(b"".join(rows), 9)
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)) + chunk(b"IDAT", raw) + chunk(b"IEND", b"")
    open(path, "wb").write(data)

out = sys.argv[1]
png(192, f"{out}/icon-192.png")
png(512, f"{out}/icon-512.png")
