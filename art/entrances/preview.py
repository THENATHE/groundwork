"""Draws a design as four isometric pictures, for looking at shapes and block choices without starting the game.

Colours are the average of each block's texture in the game's own client jar; stairs, slabs, walls, fences and other
thin blocks are drawn at roughly their shape. It is a sketch for judging a silhouette, not a substitute for a look
in the game.
"""
import functools
import io
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

from canvas import parse_state

CLIENT_JAR = Path.home() / ".gradle/caches/fabric-loom/26.4/minecraft-client-only.jar"
SCALE = 14
SUFFIXES = ("_stairs", "_slab", "_wall", "_fence_gate", "_fence", "_trapdoor", "_door", "_pane", "_button", "_pressure_plate",
            "_wall_torch", "_wall_banner", "_banner", "_carpet", "_bars", "_chain", "_lantern", "_wall_sign", "_sign")
FULL = [(0, 0, 0, 1, 1, 1)]
TURNS = {"north": 0, "east": 1, "south": 2, "west": 3}


@functools.cache
def _archive():
    return zipfile.ZipFile(CLIENT_JAR)


@functools.cache
def colour(name):
    short = name.split(":")[-1].removeprefix("waxed_")
    if short.endswith("iron_bars") or short.endswith("iron_chain"):
        return (110, 112, 114)
    stem = short
    for suffix in SUFFIXES:
        if short.endswith(suffix):
            stem = short[: -len(suffix)]
            break
    if stem in ("wall", "torch", "copper", "soul", "redstone", ""):
        stem = "torch" if "torch" in short else short
    names = [short, stem, stem + "s", stem + "_planks", stem + "_block", short + "_top", stem + "_top", short + "_side", stem + "_side",
             stem + "_bottom", short + "_front"]
    if short in ("grass_block",):
        return (112, 160, 72)
    if "leaves" in short or short in ("vine", "moss_block", "moss_carpet", "short_grass", "fern"):
        return (72, 128, 52)
    for candidate in names:
        try:
            data = _archive().read(f"assets/minecraft/textures/block/{candidate}.png")
        except KeyError:
            continue
        image = Image.open(io.BytesIO(data)).convert("RGBA")
        image = image.crop((0, 0, image.width, min(image.height, image.width)))
        pixels = [pixel for pixel in image.getdata() if pixel[3] > 40]
        if pixels:
            return tuple(sum(pixel[i] for pixel in pixels) // len(pixels) for i in range(3))
    return (200, 0, 200)


def _turned(box, turns):
    """A box inside the unit cube turned clockwise (seen from above) in quarter turns."""
    x0, y0, z0, x1, y1, z1 = box
    for _ in range(turns % 4):
        x0, z0, x1, z1 = 1 - z1, x0, 1 - z0, x1
    return (x0, y0, z0, x1, y1, z1)


def shape(name, properties):
    """The boxes a block is drawn as, in its own unit cube, for a block facing north unless turned."""
    short = name.split(":")[-1]
    facing = TURNS.get(properties.get("facing", "north"), 0)
    top = properties.get("half") == "top" or properties.get("type") == "top"
    if short.endswith("_stairs"):
        base = (0, 0.5, 0, 1, 1, 1) if top else (0, 0, 0, 1, 0.5, 1)
        step = (0, 0, 0, 1, 0.5, 0.5) if top else (0, 0.5, 0, 1, 1, 0.5)
        return [base, _turned(step, facing)]
    if short.endswith("_slab"):
        if properties.get("type") == "double":
            return FULL
        return [(0, 0.5, 0, 1, 1, 1)] if top else [(0, 0, 0, 1, 0.5, 1)]
    if short.endswith("_wall") and "torch" not in short and "banner" not in short and "sign" not in short:
        boxes = [(0.25, 0, 0.25, 0.75, 1, 0.75)]
        for side, box in (("north", (0.3, 0, 0, 0.7, 0.85, 0.5)), ("south", (0.3, 0, 0.5, 0.7, 0.85, 1)),
                          ("west", (0, 0, 0.3, 0.5, 0.85, 0.7)), ("east", (0.5, 0, 0.3, 1, 0.85, 0.7))):
            if properties.get(side, "none") != "none":
                boxes.append(box)
        return boxes
    if short.endswith("_fence") or short.endswith("_bars") or short.endswith("_pane"):
        boxes = [(0.4, 0, 0.4, 0.6, 1, 0.6)]
        for side, box in (("north", (0.44, 0.3, 0, 0.56, 0.95, 0.5)), ("south", (0.44, 0.3, 0.5, 0.56, 0.95, 1)),
                          ("west", (0, 0.3, 0.44, 0.5, 0.95, 0.56)), ("east", (0.5, 0.3, 0.44, 1, 0.95, 0.56))):
            if properties.get(side) == "true":
                boxes.append(box)
        return boxes
    if short.endswith("_fence_gate"):
        return [_turned((0, 0.3, 0.44, 1, 0.95, 0.56), facing)]
    if short.endswith("_trapdoor"):
        if properties.get("open") == "true":
            return [_turned((0, 0, 0.82, 1, 1, 1), facing)]
        return [(0, 0.82, 0, 1, 1, 1)] if top else [(0, 0, 0, 1, 0.18, 1)]
    if short.endswith("_door"):
        return [_turned((0, 0, 0.82, 1, 1, 1), facing)]
    if short.endswith("wall_torch"):
        return [_turned((0.42, 0.2, 0.7, 0.58, 0.8, 0.95), facing)]
    if short.endswith("torch"):
        return [(0.42, 0, 0.42, 0.58, 0.65, 0.58)]
    if short.endswith("lantern"):
        return [(0.32, 0.4, 0.32, 0.68, 0.9, 0.68)] if properties.get("hanging") == "true" else [(0.32, 0, 0.32, 0.68, 0.5, 0.68)]
    if short.endswith("chain"):
        return [(0.44, 0, 0.44, 0.56, 1, 0.56)]
    if short == "ladder":
        return [_turned((0, 0, 0.85, 1, 1, 1), facing)]
    if short.endswith("_carpet") or short == "snow":
        return [(0, 0, 0, 1, 0.1, 1)]
    if short in ("vine", "short_grass", "fern", "dead_bush", "cobweb"):
        return [(0.2, 0, 0.2, 0.8, 0.7, 0.8)]
    if short.endswith("_button") or short.endswith("pressure_plate"):
        return [(0.3, 0, 0.3, 0.7, 0.1, 0.7)]
    if short == "campfire":
        return [(0, 0, 0, 1, 0.45, 1)]
    if short.endswith("_wall_banner") or short.endswith("_banner"):
        return [_turned((0.1, -0.8, 0.9, 0.9, 0.9, 1), facing)]
    return FULL


def _project(x, y, z):
    return ((x - z) * SCALE, (x + z) * SCALE / 2 - y * SCALE)


def render(canvas, view=0):
    """One picture, looking from the south-east corner turned by quarter turns."""
    size_x, size_y, size_z = canvas.size
    span = size_x if view % 2 == 0 else size_z
    depth = size_z if view % 2 == 0 else size_x
    boxes = []
    for (x, y, z), text in canvas.cells.items():
        name, properties = parse_state(text)
        short = name.split(":")[-1]
        if short in ("air", "cave_air", "structure_void"):
            continue
        if short == "jigsaw":
            name, properties = parse_state(canvas.jigsaws[(x, y, z)][1])
            if name.endswith(":air"):
                continue
        tint = colour(name)
        for box in shape(name, properties):
            x0, y0, z0, x1, y1, z1 = box
            wx0, wz0, wx1, wz1 = x + x0, z + z0, x + x1, z + z1
            turned_x, turned_z = size_x, size_z
            for _ in range(view % 4):
                wx0, wz0, wx1, wz1 = turned_z - wz1, wx0, turned_z - wz0, wx1
                turned_x, turned_z = turned_z, turned_x
            boxes.append((wx0, y + y0, wz0, wx1, y + y1, wz1, tint))
    boxes.sort(key=lambda box: (box[0] + box[3]) / 2 + (box[2] + box[5]) / 2 + (box[1] + box[4]) / 2 * 1.0001)
    width = (span + depth) * SCALE + 40
    height = (span + depth) * SCALE // 2 + size_y * SCALE + 40
    image = Image.new("RGB", (width, height), (168, 200, 236))
    draw = ImageDraw.Draw(image)
    origin_x = depth * SCALE + 20
    origin_y = size_y * SCALE + 20

    def point(x, y, z):
        px, py = _project(x, y, z)
        return (origin_x + px, origin_y + py)

    for x0, y0, z0, x1, y1, z1, tint in boxes:
        top = tuple(min(255, int(channel * 1.08)) for channel in tint)
        right = tuple(int(channel * 0.82) for channel in tint)
        left = tuple(int(channel * 0.62) for channel in tint)
        edge = tuple(int(channel * 0.5) for channel in tint)
        draw.polygon([point(x0, y1, z0), point(x1, y1, z0), point(x1, y1, z1), point(x0, y1, z1)], fill=top, outline=edge)
        draw.polygon([point(x1, y1, z0), point(x1, y1, z1), point(x1, y0, z1), point(x1, y0, z0)], fill=right, outline=edge)
        draw.polygon([point(x0, y1, z1), point(x1, y1, z1), point(x1, y0, z1), point(x0, y0, z1)], fill=left, outline=edge)
    return image


def sheet(canvas, path):
    """All four corners side by side."""
    views = [render(canvas, view) for view in range(4)]
    width = sum(view.width for view in views)
    height = max(view.height for view in views)
    page = Image.new("RGB", (width, height), (168, 200, 236))
    offset = 0
    for view in views:
        page.paste(view, (offset, 0))
        offset += view.width
    page.save(path)
