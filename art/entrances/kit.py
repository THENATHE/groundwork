"""Building helpers the designs share: roofs, battlements, weathering, ruins, and the finishing pass.

Jigsaw placement sets blocks exactly as the file holds them, with no neighbour updates, so fences, walls, bars and
stair corners have to be stored already joined. finish() works those states out the way the game would.
"""
import random

from canvas import CLOCKWISE, OPPOSITE, STEP, parse_state

COUNTER = {value: key for key, value in CLOCKWISE.items()}
SIDES = ("north", "east", "south", "west")
THIN = ("_stairs", "_slab", "_wall", "_fence", "_fence_gate", "_trapdoor", "_door", "_pane", "_bars", "_chain", "torch", "lantern",
        "_carpet", "_button", "_pressure_plate", "ladder", "vine", "_leaves", "cobweb", "rail", "grindstone", "campfire", "_sign",
        "_banner", "short_grass", "fern", "dead_bush", "lightning_rod", "flower_pot", "candle", "moss_carpet", "snow", "bell",
        "hay_block_x", "anvil", "cauldron", "lectern", "_head", "pointed_dripstone", "scaffolding", "composter", "air", "jigsaw",
        "dandelion", "poppy", "azure_bluet", "oxeye_daisy", "cornflower", "sweet_berry_bush", "wildflowers", "leaf_litter", "bush")


def short(text):
    return parse_state(text)[0].split(":")[-1] if text else "air"


def props(text):
    return parse_state(text)[1] if text else {}


def is_full(text):
    """True for a block that fills its cell and that fences and walls join to."""
    name = short(text)
    if name == "jigsaw":
        return True
    return not any(name.endswith(part) or name == part for part in THIN)


def state(name, **properties):
    if not properties:
        return name
    return name + "[" + ",".join(f"{key}={value}" for key, value in properties.items()) + "]"


def with_props(text, **changes):
    name, properties = parse_state(text)
    properties.update({key: str(value) for key, value in changes.items()})
    return state(name.split(":")[-1], **properties)


def finish(canvas):
    """Joins fences, walls and bars to their neighbours and turns stair corners, as the game would on placing."""
    updates = {}
    for (x, y, z), text in canvas.cells.items():
        name = short(text)
        if name.endswith("_stairs"):
            updates[(x, y, z)] = with_props(text, shape=_stair_shape(canvas, x, y, z), waterlogged="false")
        elif name.endswith("_fence") or name.endswith("_bars") or name.endswith("_pane"):
            joins = {side: str(_joins_thin(canvas, x, y, z, side, name)).lower() for side in SIDES}
            updates[(x, y, z)] = with_props(text, waterlogged="false", **joins)
        elif name.endswith("_wall"):
            updates[(x, y, z)] = _wall_state(canvas, x, y, z, text)
        elif name.endswith("_slab") and "type" not in props(text):
            updates[(x, y, z)] = with_props(text, type="bottom", waterlogged="false")
    for position, text in updates.items():
        canvas.cells[position] = text
    return canvas


def _neighbour(canvas, x, y, z, side):
    dx, dz = STEP[side]
    return canvas.get(x + dx, y, z + dz)


def _joins_thin(canvas, x, y, z, side, name):
    other = _neighbour(canvas, x, y, z, side)
    if other is None:
        return False
    other_name = short(other)
    if is_full(other) and not other_name.endswith("_leaves"):
        return True
    family = name.rsplit("_", 1)[-1]
    if other_name.endswith("_" + family):
        return True
    if family in ("bars", "pane"):
        return other_name.endswith("_bars") or other_name.endswith("_pane") or other_name.endswith("_wall")
    if other_name.endswith("_fence_gate"):
        return props(other).get("facing") in (CLOCKWISE[side], COUNTER[side])
    return False


def _wall_state(canvas, x, y, z, text):
    above = canvas.get(x, y + 1, z)
    above_name = short(above)
    joins = {}
    for side in SIDES:
        other = _neighbour(canvas, x, y, z, side)
        other_name = short(other)
        joined = other is not None and (other_name.endswith("_wall") or other_name.endswith("_bars") or other_name.endswith("_pane")
                                        or (is_full(other) and not other_name.endswith("_leaves"))
                                        or (other_name.endswith("_fence_gate") and props(other).get("facing") in (CLOCKWISE[side], COUNTER[side])))
        if not joined:
            joins[side] = "none"
        else:
            covered = above is not None and (is_full(above) or (above_name.endswith("_wall") and _wall_joins(canvas, x, y + 1, z, side)))
            joins[side] = "tall" if covered else "low"
    joined_sides = [side for side in SIDES if joins[side] != "none"]
    straight = len(joined_sides) == 2 and OPPOSITE[joined_sides[0]] == joined_sides[1]
    post_above = above is not None and above_name != "air" and not (above_name.endswith("_wall") and straight) and not is_full(above)
    up = not straight or post_above
    return with_props(text, up=str(up).lower(), waterlogged="false", **joins)


def _wall_joins(canvas, x, y, z, side):
    other = _neighbour(canvas, x, y, z, side)
    return other is not None and (short(other).endswith("_wall") or is_full(other))


def _stair_shape(canvas, x, y, z):
    text = canvas.get(x, y, z)
    mine = props(text)
    facing = mine.get("facing", "north")
    half = mine.get("half", "bottom")

    def stairs_at(side):
        other = _neighbour(canvas, x, y, z, side)
        if other is None or not short(other).endswith("_stairs"):
            return None
        other_props = props(other)
        return other_props if other_props.get("half", "bottom") == half else None

    def can_take(side):
        other = stairs_at(side)
        return other is None or other.get("facing", "north") != facing

    def crosses(a, b):
        return (a in ("north", "south")) != (b in ("north", "south"))

    behind = stairs_at(facing)
    if behind is not None:
        other_facing = behind.get("facing", "north")
        if crosses(other_facing, facing) and can_take(OPPOSITE[other_facing]):
            return "outer_left" if other_facing == COUNTER[facing] else "outer_right"
    front = stairs_at(OPPOSITE[facing])
    if front is not None:
        other_facing = front.get("facing", "north")
        if crosses(other_facing, facing) and can_take(other_facing):
            return "inner_left" if other_facing == COUNTER[facing] else "inner_right"
    return "straight"


def gable_roof(canvas, x1, z1, x2, z2, y, ridge_along, stairs, ridge, fill=None, top_slab=None):
    """A pitched roof over a rectangle, eaves included in the rectangle. The gable ends are filled with `fill`."""
    span = (z2 - z1 + 1) if ridge_along == "x" else (x2 - x1 + 1)
    for step in range((span + 1) // 2):
        low, high = step, span - 1 - step
        row = y + step
        for along in range(x1, x2 + 1) if ridge_along == "x" else range(z1, z2 + 1):
            for offset, facing in ((low, "south" if ridge_along == "x" else "east"), (high, "north" if ridge_along == "x" else "west")):
                px, pz = (along, z1 + offset) if ridge_along == "x" else (x1 + offset, along)
                if low == high:
                    canvas.set(px, row, pz, top_slab or ridge)
                else:
                    canvas.set(px, row, pz, state(stairs, facing=facing, half="bottom"))
        if fill and low < high:
            for offset in range(low + 1, high):
                for end in ((x1 + 1, x2 - 1) if ridge_along == "x" else (z1 + 1, z2 - 1)):
                    px, pz = (end, z1 + offset) if ridge_along == "x" else (x1 + offset, end)
                    canvas.set(px, row, pz, fill)
    return y + (span + 1) // 2 - 1


def pyramid_roof(canvas, x1, z1, x2, z2, y, stairs, cap, cut_corners=False):
    """A hipped roof stepping in by one each row. Returns the row above its top."""
    row = y
    while x1 <= x2 and z1 <= z2:
        if x1 == x2 and z1 == z2:
            canvas.set(x1, row, z1, cap)
            return row + 1
        if x1 == x2 or z1 == z2:
            for x in range(x1, x2 + 1):
                for z in range(z1, z2 + 1):
                    canvas.set(x, row, z, cap)
            return row + 1
        for x in range(x1, x2 + 1):
            canvas.set(x, row, z1, state(stairs, facing="south", half="bottom"))
            canvas.set(x, row, z2, state(stairs, facing="north", half="bottom"))
        for z in range(z1 + 1, z2):
            canvas.set(x1, row, z, state(stairs, facing="east", half="bottom"))
            canvas.set(x2, row, z, state(stairs, facing="west", half="bottom"))
        if cut_corners:
            for x, z in ((x1, z1), (x1, z2), (x2, z1), (x2, z2)):
                canvas.set(x, row, z, None)
        x1, z1, x2, z2, row = x1 + 1, z1 + 1, x2 - 1, z2 - 1, row + 1
    return row


def crenellate(canvas, x1, z1, x2, z2, y, merlon, phase=0):
    """Battlements along the edge of a rectangle: a merlon on every other block, corners always."""
    for x in range(x1, x2 + 1):
        for z in range(z1, z2 + 1):
            if x in (x1, x2) or z in (z1, z2):
                corner = x in (x1, x2) and z in (z1, z2)
                along = (x - x1) if z in (z1, z2) else (z - z1)
                if corner or (along + phase) % 2 == 0:
                    canvas.set(x, y, z, merlon)


def weather(canvas, rules, seed, low_bias=0.0):
    """Swaps a share of some blocks for worn ones. `rules` maps a block to [(worn block, share), ...].

    With low_bias, the share grows towards the ground, where damp gathers.
    """
    rng = random.Random(seed)
    height = canvas.size[1]
    for position in sorted(canvas.cells):
        text = canvas.cells[position]
        name, properties = parse_state(text)
        options = rules.get(name.split(":")[-1])
        if not options or position in canvas.jigsaws:
            continue
        roll = rng.random()
        boost = 1.0 + low_bias * (1.0 - position[1] / max(1, height - 1))
        for worn, share in options:
            if roll < share * boost:
                canvas.cells[position] = state(worn, **properties)
                break
            roll -= share * boost


def value_noise(seed, scale):
    """Smooth 2D noise in 0..1, for the uneven top of a broken wall."""
    rng = random.Random(seed)
    table = {}

    def corner(ix, iz):
        if (ix, iz) not in table:
            table[(ix, iz)] = random.Random(hash((seed, ix, iz))).random()
        return table[(ix, iz)]

    def sample(x, z):
        fx, fz = x / scale, z / scale
        ix, iz = int(fx // 1), int(fz // 1)
        tx, tz = fx - ix, fz - iz
        tx, tz = tx * tx * (3 - 2 * tx), tz * tz * (3 - 2 * tz)
        top = corner(ix, iz) * (1 - tx) + corner(ix + 1, iz) * tx
        bottom = corner(ix, iz + 1) * (1 - tx) + corner(ix + 1, iz + 1) * tx
        return top * (1 - tz) + bottom * tz

    del rng
    return sample


def ruin(canvas, seed, keep_low, keep_high, scale=5.0, protect=lambda x, y, z: False):
    """Breaks a building down: each column keeps its blocks up to a height that wanders between keep_low and keep_high.

    Air set inside the building stays, so the ground is still cleared. Returns the blocks that fell, as a count per
    block name, for scattering rubble.
    """
    noise = value_noise(seed, scale)
    fallen = {}
    for (x, y, z) in sorted(canvas.cells):
        if y == 0 or protect(x, y, z) or (x, y, z) in canvas.jigsaws:
            continue
        text = canvas.cells[(x, y, z)]
        if short(text) == "air":
            continue
        cut = keep_low + (keep_high - keep_low) * noise(x, z)
        if y > cut:
            fallen[short(text)] = fallen.get(short(text), 0) + 1
            canvas.cells[(x, y, z)] = "air"
    return fallen


def drop_unsupported(canvas):
    """Removes thin blocks left hanging after a ruin pass: torches without a wall, lanterns without a ceiling."""
    for (x, y, z) in sorted(canvas.cells):
        text = canvas.cells[(x, y, z)]
        name = short(text)
        if name.endswith("wall_torch"):
            dx, dz = STEP[OPPOSITE[props(text).get("facing", "north")]]
            if not is_full(canvas.get(x + dx, y, z + dz)):
                canvas.cells[(x, y, z)] = "air"
        elif name.endswith("lantern") and props(text).get("hanging") == "true":
            if short(canvas.get(x, y + 1, z)) == "air":
                canvas.cells[(x, y, z)] = "air"
        elif name in ("ladder",) or name.endswith("_door") or name.endswith("_trapdoor"):
            dx, dz = STEP[OPPOSITE[props(text).get("facing", "north")]]
            if name == "ladder" and not is_full(canvas.get(x + dx, y, z + dz)):
                canvas.cells[(x, y, z)] = "air"


def scatter(canvas, cells, blocks, share, seed):
    """Puts loose blocks on a share of the given ground cells, where the cell above the ground is open."""
    rng = random.Random(seed)
    for x, y, z in cells:
        if rng.random() < share and short(canvas.get(x, y, z)) == "air" and canvas.get(x, y - 1, z) is not None \
                and is_full(canvas.get(x, y - 1, z)):
            canvas.set(x, y, z, rng.choice(blocks))


STUMPS = {
    "stone_bricks": ("stone_brick_stairs", "stone_brick_slab", "stone_brick_wall", "cracked_stone_bricks"),
    "mossy_stone_bricks": ("mossy_stone_brick_stairs", "mossy_stone_brick_slab", "mossy_stone_brick_wall"),
    "cracked_stone_bricks": ("stone_brick_stairs", "stone_brick_slab"),
    "cobblestone": ("cobblestone_stairs", "cobblestone_slab", "cobblestone_wall", "mossy_cobblestone"),
    "mossy_cobblestone": ("mossy_cobblestone_stairs", "mossy_cobblestone_slab", "mossy_cobblestone_wall"),
    "andesite": ("andesite_stairs", "andesite_slab", "andesite_wall"),
    "tuff": ("tuff_stairs", "tuff_slab", "tuff_wall"),
    "tuff_bricks": ("tuff_brick_stairs", "tuff_brick_slab", "tuff_brick_wall"),
    "polished_tuff": ("polished_tuff_stairs", "polished_tuff_slab", "polished_tuff_wall"),
    "chiseled_tuff_bricks": ("tuff_brick_stairs", "tuff_brick_slab"),
    "oak_planks": ("oak_stairs", "oak_slab", "oak_fence"),
    "spruce_planks": ("spruce_stairs", "spruce_slab"),
}


def cut_down(canvas, height_of, protect=lambda x, y, z: False):
    """Takes a building down to a height per column: `height_of(x, z)` is the last row that stays.

    Row 0 and the jigsaws always stay. Returns the blocks that fell as a count per block name.
    """
    fallen = {}
    for (x, y, z) in sorted(canvas.cells):
        if y == 0 or (x, y, z) in canvas.jigsaws or protect(x, y, z):
            continue
        text = canvas.cells[(x, y, z)]
        if short(text) != "air" and y > height_of(x, z):
            fallen[short(text)] = fallen.get(short(text), 0) + 1
            canvas.cells[(x, y, z)] = "air"
    return fallen


def crumble(canvas, seed, share=0.55, from_row=2, protect=lambda x, y, z: False):
    """Breaks the top edge of what a cut left standing: the topmost block of a column turns into a stair, slab or wall stump."""
    rng = random.Random(seed)
    for (x, y, z) in sorted(canvas.cells):
        text = canvas.cells[(x, y, z)]
        options = STUMPS.get(short(text))
        if not options or y < from_row or (x, y, z) in canvas.jigsaws or protect(x, y, z):
            continue
        if short(canvas.get(x, y + 1, z)) != "air" and canvas.get(x, y + 1, z) is not None:
            continue
        # Only a broken edge crumbles: a block with a lower neighbour or open air beside it.
        exposed = sum(1 for dx, dz in STEP.values() if short(canvas.get(x + dx, y, z + dz)) == "air" or canvas.get(x + dx, y, z + dz) is None)
        if exposed == 0 or rng.random() >= share:
            continue
        stump = rng.choice(options)
        if stump.endswith("_stairs"):
            # The stair's back stands against the higher neighbour, so the break steps down from it.
            backs = [side for side, (dx, dz) in STEP.items() if is_full(canvas.get(x + dx, y, z + dz)) and canvas.get(x + dx, y, z + dz) is not None]
            stump = state(stump, facing=rng.choice(backs) if backs else rng.choice(SIDES), half="bottom")
        canvas.cells[(x, y, z)] = stump


def stonework(canvas, seed, base_rows=2, base=("cobblestone", "tuff", "andesite", "cobblestone"), patches=(("andesite", 0.80), ("cobblestone", 0.90)),
              cracked=0.06, mossy=0.05):
    """Breaks up a face of stone brick: a rougher footing, patches of other stone higher up, and scattered worn bricks.

    The patches follow smooth noise, so a repair reads as a repair and not as speckle.
    """
    rng = random.Random(seed)
    noise = value_noise(seed, 3.5)
    height = canvas.size[1]
    for (x, y, z) in sorted(canvas.cells):
        text = canvas.cells[(x, y, z)]
        if short(text) not in ("stone_bricks", "cobblestone") or (x, y, z) in canvas.jigsaws or y == 0:
            continue
        roll = rng.random()
        damp = 1.0 - y / max(1, height - 1)
        if y <= base_rows:
            keep_brick = 0.15 if y == 1 else 0.5
            block = "stone_bricks" if roll < keep_brick else rng.choice(base)
            if rng.random() < 0.18 and block == "cobblestone":
                block = "mossy_cobblestone"
            canvas.cells[(x, y, z)] = block
            continue
        if short(text) != "stone_bricks":
            continue
        field = noise(x + y * 0.7, z + y * 0.7)
        block = "stone_bricks"
        for patch, above in patches:
            if field > above:
                block = patch
        if block == "stone_bricks":
            if roll < cracked:
                block = "cracked_stone_bricks"
            elif roll < cracked + mossy * (0.4 + 1.6 * damp):
                block = "mossy_stone_bricks"
        canvas.cells[(x, y, z)] = block


def hang_vines(canvas, seed, share=0.12, longest=3, rows=(2, 99)):
    """Vines on the outer faces of what stands: each hangs from a full block down a few rows through open cells."""
    rng = random.Random(seed)
    for (x, y, z) in sorted(canvas.cells):
        text = canvas.cells[(x, y, z)]
        if not is_full(text) or short(text) in ("air",) or short(text).endswith("_leaves") or not rows[0] <= y <= rows[1]:
            continue
        for side, (dx, dz) in STEP.items():
            nx, nz = x + dx, z + dz
            if not canvas.inside(nx, y, nz) or rng.random() >= share:
                continue
            for drop in range(rng.randint(1, longest)):
                ny = y - drop
                there = canvas.get(nx, ny, nz)
                if ny < 1 or (there is not None and short(there) != "air") or (nx, ny, nz) in canvas.jigsaws:
                    break
                faces = {name: "false" for name in ("north", "east", "south", "west", "up")}
                faces[OPPOSITE[side]] = "true"
                canvas.cells[(nx, ny, nz)] = state("vine", **faces)
