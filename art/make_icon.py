"""Draws the Groundwork icon: a small cottage on a mound of layered ground, as 32x32 pixel art scaled to 128."""
import math, random, sys
from PIL import Image

size = 32
img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
px = img.load()
rng = random.Random(7)

def shade(color, amount):
    return tuple(max(0, min(255, int(c * amount))) for c in color) + (255,)

sky_top, sky_bottom = (118, 178, 236), (182, 220, 248)
for y in range(size):
    t = y / (size - 1)
    color = tuple(int(sky_top[i] + (sky_bottom[i] - sky_top[i]) * t) for i in range(3))
    for x in range(size):
        px[x, y] = color + (255,)

# Mound profile: flat pad under the house, smooth slopes to both edges.
def ground_top(x):
    pad_left, pad_right, pad_y, edge_y = 10, 21, 17, 24
    if pad_left <= x <= pad_right:
        return pad_y
    d = (pad_left - x) if x < pad_left else (x - pad_right)
    t = min(1.0, d / 10.0)
    s = t * t * (3 - 2 * t)
    return round(pad_y + (edge_y - pad_y) * s)

grass, dirt, stone = (96, 168, 58), (134, 96, 62), (128, 128, 132)
for x in range(size):
    top = ground_top(x)
    for y in range(top, size):
        depth = y - top
        if depth == 0:
            base = grass
        elif depth < 4:
            base = dirt
        else:
            base = stone
        px[x, y] = shade(base, 0.86 + rng.random() * 0.22)
    if top > 0:
        px[x, top - 1] = shade(grass, 1.08) if rng.random() < 0.35 else px[x, top - 1]

# Cottage on the pad.
wall, roof, door, window, frame = (222, 196, 150), (168, 62, 48), (112, 74, 44), (250, 226, 120), (92, 62, 40)
for x in range(12, 20):
    for y in range(11, 17):
        px[x, y] = shade(wall, 0.92 + rng.random() * 0.1)
for x in range(11, 21):
    px[x, 16] = shade(frame, 1.0)
for row in range(5):
    y = 10 - row
    for x in range(11 + row, 21 - row):
        px[x, y] = shade(roof, 0.9 + rng.random() * 0.15 - row * 0.03)
for y in range(13, 16):
    for x in (15, 16):
        px[x, y] = shade(door, 1.0)
px[13, 13] = px[18, 13] = shade(window, 1.0)
px[13, 12] = px[18, 12] = shade(window, 0.9)

# Soft outline so the icon reads on dark and light backgrounds.
out = img.resize((128, 128), Image.NEAREST)
mask = Image.new("L", (128, 128), 0)
radius = 18
for y in range(128):
    for x in range(128):
        dx = max(0, max(radius - x, x - (127 - radius)))
        dy = max(0, max(radius - y, y - (127 - radius)))
        if dx * dx + dy * dy <= radius * radius:
            mask.putpixel((x, y), 255)
out.putalpha(mask)
out.save(sys.argv[1])
