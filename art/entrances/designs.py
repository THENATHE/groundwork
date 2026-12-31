"""The nine entrance designs: three for each kind of underground structure, one of the three a ruin.

Each function returns a Canvas. Row 0 of a design is the row of the ground's top block; people walk on row 1.
South is the front. The stair down is entered from its south side.
"""
import random

from canvas import Canvas
from kit import (crenellate, crumble, cut_down, drop_unsupported, finish, gable_roof, hang_vines, pyramid_roof, scatter, short, state,
                 stonework, value_noise, weather)

SIDES = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
OPPOSITE_SIDE = {"north": "south", "south": "north", "east": "west", "west": "east"}


def ring(x1, z1, x2, z2):
    """The cells on the edge of a rectangle, each with the side it looks out to; corners count to north and south."""
    for x in range(x1, x2 + 1):
        yield x, z1, "north"
        yield x, z2, "south"
    for z in range(z1 + 1, z2):
        yield x1, z, "west"
        yield x2, z, "east"


def pave(canvas, x1, z1, x2, z2, mix, seed, y=0):
    """Ground of mixed blocks; `mix` is a list of (block, weight)."""
    rng = random.Random(seed)
    blocks = [block for block, _ in mix]
    weights = [weight for _, weight in mix]
    for x in range(x1, x2 + 1):
        for z in range(z1, z2 + 1):
            canvas.set(x, y, z, rng.choices(blocks, weights)[0])


def curb(canvas, x, z, block, y=1):
    """A low wall around the stair's opening, open in the middle of its south side."""
    for cx, cz, _ in ring(x - 2, z - 2, x + 2, z + 2):
        if not (cx == x and cz == z + 2):
            canvas.set(cx, y, cz, block)


def torch(canvas, x, y, z, facing, kind="wall_torch"):
    canvas.set(x, y, z, state(kind, facing=facing))


def corbel_ring(canvas, x1, z1, x2, z2, y, stairs):
    """Upside-down stairs under an overhang, leaning in to the wall they hang from."""
    lean = {"north": "south", "south": "north", "east": "west", "west": "east"}
    for x, z, side in ring(x1, z1, x2, z2):
        canvas.set(x, y, z, state(stairs, facing=lean[side], half="top"))


# Blocks that share a face or an edge hold on to each other: a roof's stairs climb edge to edge.
TOUCHING = [(dx, dy, dz) for dx in (-1, 0, 1) for dy in (-1, 0, 1) for dz in (-1, 0, 1) if 1 <= abs(dx) + abs(dy) + abs(dz) <= 2]


def remove_floating(canvas):
    """Clears whatever a ruin pass left hanging in the air with nothing under or beside it down to the ground."""
    solid = {position for position, text in canvas.cells.items() if short(text) != "air"}
    reached = {position for position in solid if position[1] == 0}
    frontier = list(reached)
    while frontier:
        x, y, z = frontier.pop()
        for dx, dy, dz in TOUCHING:
            beside = (x + dx, y + dy, z + dz)
            if beside in solid and beside not in reached:
                reached.add(beside)
                frontier.append(beside)
    for position in solid - reached:
        canvas.cells[position] = "air"


# --- Trial chambers: tuff and copper, like the chambers below -------------------------------------------------------

TUFF_WEAR = {
    "tuff_bricks": [("tuff", 0.05), ("polished_tuff", 0.04)],
    "waxed_oxidized_cut_copper_stairs": [("waxed_weathered_cut_copper_stairs", 0.3)],
    "waxed_oxidized_cut_copper": [("waxed_weathered_cut_copper", 0.3)],
}
BULB = "waxed_copper_bulb[lit=true,powered=false]"


def tuff_floor(canvas, x1, z1, x2, z2):
    for x in range(x1, x2 + 1):
        for z in range(z1, z2 + 1):
            edge = x in (x1, x2) or z in (z1, z2)
            canvas.set(x, 0, z, "polished_tuff" if edge else "tuff_bricks")


def stairhead_shell(bars="waxed_copper_bars"):
    """The stair tower as built, without its door fittings: tuff brick under a steep copper roof."""
    canvas = Canvas(9, 13, 9)
    tuff_floor(canvas, 1, 1, 7, 7)
    canvas.fill(1, 1, 1, 7, 6, 7, "air")
    canvas.walls(1, 1, 1, 7, 5, 7, "tuff_bricks")
    canvas.walls(1, 1, 1, 7, 1, 7, "polished_tuff")
    canvas.walls(1, 5, 1, 7, 5, 7, "chiseled_tuff_bricks")
    for x, z in ((1, 1), (7, 1), (1, 7), (7, 7)):
        canvas.fill(x, 1, z, x, 5, z, "polished_tuff")
        canvas.set(x, 3, z, "chiseled_tuff")
    # Buttresses against each corner, on both of its faces.
    for x, z, facing in ((0, 1, "east"), (0, 7, "east"), (8, 1, "west"), (8, 7, "west"),
                         (1, 0, "south"), (7, 0, "south"), (1, 8, "north"), (7, 8, "north")):
        canvas.set(x, 0, z, "polished_tuff")
        canvas.set(x, 1, z, "tuff_bricks")
        canvas.set(x, 2, z, state("tuff_brick_stairs", facing=facing))
    # Slit windows with copper bars, and a lamp over each.
    for x, z in ((4, 1), (1, 4), (7, 4)):
        canvas.fill(x, 2, z, x, 3, z, bars)
        canvas.set(x, 4, z, BULB)
    # The door: an arch one wide, a lamp for a keystone.
    canvas.fill(4, 1, 7, 4, 2, 7, "air")
    canvas.set(3, 3, 7, "tuff_bricks")
    canvas.set(4, 3, 7, "chiseled_tuff")
    canvas.set(4, 4, 7, BULB)
    for x in (3, 5):
        canvas.fill(x, 1, 7, x, 2, 7, "polished_tuff")
    canvas.set(4, 0, 8, "polished_tuff")
    top = pyramid_roof(canvas, 0, 0, 8, 8, 6, "waxed_oxidized_cut_copper_stairs", "waxed_oxidized_cut_copper")
    canvas.set(4, top, 4, "lightning_rod[facing=up]")
    return canvas


def trial_stairhead():
    """A square stair tower of tuff brick under a steep copper roof."""
    canvas = stairhead_shell()
    canvas.door(4, 1, 7, "south")
    canvas.well(4, 0, 4, "south", "polished_tuff")
    weather(canvas, TUFF_WEAR, 11)
    return finish(canvas)


def trial_pavilion():
    """An open pavilion: four tuff columns carrying a copper roof over the stair."""
    canvas = Canvas(9, 12, 9)
    tuff_floor(canvas, 0, 0, 8, 8)
    for x in range(1, 8):
        for z in range(1, 8):
            canvas.set(x, 0, z, "polished_tuff" if (x in (1, 7) or z in (1, 7)) else "tuff_bricks")
    canvas.fill(0, 1, 0, 8, 5, 8, "air")
    for x, z in ((1, 1), (7, 1), (1, 7), (7, 7)):
        canvas.set(x, 1, z, "chiseled_tuff_bricks")
        canvas.fill(x, 2, z, x, 3, z, "polished_tuff_wall")
        canvas.set(x, 4, z, "chiseled_tuff")
    # The beam the roof rests on, with a lantern hanging in the middle of each side.
    for x, z, _ in ring(1, 1, 7, 7):
        canvas.set(x, 5, z, "tuff_bricks")
    for x, z in ((1, 1), (7, 1), (1, 7), (7, 7)):
        canvas.set(x, 5, z, "waxed_chiseled_copper")
    for x, z in ((4, 1), (4, 7), (1, 4), (7, 4)):
        canvas.set(x, 4, z, "waxed_copper_lantern[hanging=true]")
    top = pyramid_roof(canvas, 0, 0, 8, 8, 6, "waxed_oxidized_cut_copper_stairs", "waxed_oxidized_cut_copper")
    canvas.set(4, top - 2, 4, BULB)
    canvas.set(4, top, 4, "lightning_rod[facing=up]")
    curb(canvas, 4, 4, "tuff_brick_wall")
    for x, z in ((2, 2), (6, 2), (2, 6), (6, 6)):
        canvas.set(x, 1, z, "chiseled_tuff_bricks")
    canvas.door(4, 1, 8, "south")
    canvas.well(4, 0, 4, "south", "polished_tuff")
    weather(canvas, TUFF_WEAR, 12)
    return finish(canvas)


def trial_ruin():
    """The stair tower fallen in: the north-west corner stands to the eaves under a scrap of copper roof, the rest is stumps."""
    canvas = stairhead_shell(bars="waxed_oxidized_copper_bars")
    heights = wall_heights([
        "999992000",
        "955553222",
        "950000022",
        "950000021",
        "940000021",
        "930000012",
        "920000023",
        "232240344",
        "020000040",
    ])
    cut_down(canvas, lambda x, z: heights.get((x, z), 99), protect=lambda x, y, z: y >= 6)
    # The roof that is left hangs on over the standing corner and breaks off raggedly towards the middle.
    for (x, y, z) in sorted(canvas.cells):
        if y >= 6 and short(canvas.cells[(x, y, z)]) != "air" and (y >= 10 or x + z > 4 + (y - 6)):
            canvas.cells[(x, y, z)] = "air"
    for x, y, z in ((0, 6, 4), (1, 7, 4)):
        canvas.set(x, y, z, "air")
    remove_floating(canvas)
    # The walls that still carry roof keep their top course whole.
    crumble(canvas, 33, share=0.6, from_row=1, protect=lambda x, y, z: x + z <= 6)
    # The door: both jambs stand, the arch is gone.
    canvas.fill(4, 1, 7, 4, 4, 7, "air")
    canvas.door(4, 1, 7, "south")
    canvas.well(4, 0, 4, "south", "polished_tuff")
    # Roof copper and wall stone where they fell: inside along the east wall, and outside to the south-east.
    for x, y, z, block in (
            (6, 1, 2, "waxed_oxidized_cut_copper_stairs[facing=east,half=bottom]"), (6, 1, 3, "waxed_oxidized_cut_copper"),
            (6, 2, 3, "waxed_oxidized_cut_copper_slab"), (6, 1, 5, "tuff_bricks"), (6, 1, 6, "waxed_oxidized_cut_copper_slab"),
            (5, 1, 2, "tuff_brick_slab"), (2, 1, 6, "tuff_brick_stairs[facing=west,half=bottom]"), (2, 1, 5, "moss_carpet"),
            (3, 1, 2, "moss_carpet"), (2, 1, 2, "tuff_brick_slab"),
            (8, 1, 3, "waxed_oxidized_cut_copper_stairs[facing=west,half=bottom]"), (8, 1, 4, "tuff_bricks"), (8, 1, 5, "tuff_brick_slab"),
            (8, 1, 2, "tuff_slab"), (6, 1, 8, "waxed_oxidized_cut_copper_slab"), (5, 1, 8, "chiseled_tuff"), (2, 1, 8, "tuff_brick_slab"),
            (3, 1, 8, "polished_tuff_slab"), (5, 1, 0, "tuff_brick_slab"), (6, 1, 0, "tuff_bricks"), (3, 1, 0, "moss_carpet")):
        if canvas.get(x, 0, z) is None:
            canvas.set(x, 0, z, "tuff")
        canvas.set(x, y, z, block)
    outside = [(x, z) for x, z, _ in ring(0, 0, 8, 8) if (x, z) != (4, 8) and canvas.get(x, 1, z) is None and canvas.get(x, 0, z) is None]
    grow_over(canvas, outside, 34, ground=(("grass_block", 4), ("moss_block", 3), ("tuff", 2), ("coarse_dirt", 1)))
    weather(canvas, {"tuff_bricks": [("tuff", 0.2), ("moss_block", 0.07)], "polished_tuff": [("tuff", 0.15)],
                     "waxed_oxidized_cut_copper_stairs": [("waxed_weathered_cut_copper_stairs", 0.2)]}, 13, low_bias=1.0)
    hang_vines(canvas, 35, share=0.07, longest=3, rows=(3, 8))
    drop_unsupported(canvas)
    return finish(canvas)


# --- Mineshafts: timber and cobble ----------------------------------------------------------------------------------

YARD_STONE = [("cobblestone", 5), ("stone", 2), ("andesite", 2), ("mossy_cobblestone", 1)]
COBBLE_WEAR = {"cobblestone": [("mossy_cobblestone", 0.1), ("andesite", 0.06)]}


def mine_pit_head():
    """An open timber shed over the pit, low stone walls on three sides, a winch under the ridge."""
    canvas = Canvas(9, 11, 9)
    pave(canvas, 1, 1, 7, 7, YARD_STONE, 21)
    canvas.fill(0, 1, 0, 8, 5, 8, "air")
    # Low wall with a rail on top, front left open.
    for x, z, side in ring(1, 1, 7, 7):
        if side == "south" and 1 < x < 7:
            continue
        canvas.set(x, 1, z, "cobblestone")
        canvas.set(x, 2, z, "oak_fence")
    canvas.set(2, 1, 7, "cobblestone")
    canvas.set(6, 1, 7, "cobblestone")
    for x, z in ((1, 1), (7, 1), (1, 7), (7, 7), (4, 1)):
        canvas.fill(x, 1, z, x, 4, z, "oak_log")
    for x, z in ((1, 4), (7, 4)):
        canvas.fill(x, 1, z, x, 4, z, "oak_log")
    # Plates along the eaves and tie beams across.
    for x in range(1, 8):
        canvas.set(x, 5, 1, "oak_log[axis=x]")
        canvas.set(x, 5, 7, "oak_log[axis=x]")
    for z in range(2, 7):
        canvas.set(1, 5, z, "oak_log[axis=z]")
        canvas.set(7, 5, z, "oak_log[axis=z]")
        canvas.set(4, 5, z, "oak_log[axis=z]")
    gable_roof(canvas, 0, 0, 8, 8, 5, "x", "spruce_stairs", "spruce_planks", fill="oak_planks", top_slab="spruce_slab")
    for x in (1, 7):
        canvas.set(x, 8, 4, "oak_fence")
    # The winch over the stair, and light.
    canvas.set(4, 4, 4, "grindstone[face=ceiling,facing=east]")
    canvas.set(4, 4, 7, "lantern[hanging=true]")
    canvas.set(4, 4, 2, "lantern[hanging=true]")
    canvas.door(4, 1, 7, "south")
    canvas.well(4, 0, 4, "south", "oak_log")
    # Spoil heap and timber outside.
    for x, y, z, block in ((0, 0, 3, "cobblestone"), (0, 1, 3, "cobblestone"), (0, 0, 4, "coarse_dirt"), (0, 1, 4, "cobblestone_slab"),
                           (0, 0, 5, "cobblestone"), (8, 0, 2, "coarse_dirt"), (8, 1, 2, "oak_log[axis=z]"), (8, 0, 3, "coarse_dirt"),
                           (8, 1, 3, "oak_log[axis=z]"), (8, 2, 3, "oak_log[axis=z]"), (8, 0, 4, "coarse_dirt"), (8, 1, 4, "oak_log[axis=z]")):
        canvas.set(x, y, z, block)
    canvas.set(3, 0, 8, "cobblestone")
    canvas.set(4, 0, 8, "cobblestone")
    canvas.set(5, 0, 8, "cobblestone")
    weather(canvas, COBBLE_WEAR, 22, low_bias=0.5)
    return finish(canvas)


def winch_house_shell():
    """The miners' hut as built: stone below, timber frame above, a steep roof and a chimney."""
    canvas = Canvas(9, 12, 9)
    pave(canvas, 1, 1, 7, 7, YARD_STONE, 23)
    canvas.fill(1, 1, 1, 7, 5, 7, "air")
    canvas.walls(1, 1, 1, 7, 2, 7, "cobblestone")
    canvas.walls(1, 3, 1, 7, 4, 7, "oak_planks")
    for x, z in ((1, 1), (7, 1), (1, 7), (7, 7)):
        canvas.fill(x, 1, z, x, 4, z, "oak_log")
    for x, z, side in ring(1, 1, 7, 7):
        canvas.set(x, 5, z, "oak_log[axis=x]" if side in ("north", "south") else "oak_log[axis=z]")
    for x, z in ((4, 1), (1, 4), (7, 4)):
        canvas.set(x, 3, z, "glass_pane")
    for z in (3, 5):
        for x in (1, 7):
            canvas.fill(x, 3, z, x, 4, z, "stripped_oak_log")
    # The roof runs front to back; the door is in the front gable.
    gable_roof(canvas, 0, 0, 8, 8, 5, "z", "spruce_stairs", "spruce_planks", fill="oak_planks", top_slab="spruce_slab")
    for z in (1, 7):
        canvas.set(4, 7, z, "glass_pane")
        canvas.set(4, 8, z, "stripped_oak_log")
    canvas.fill(4, 1, 7, 4, 2, 7, "air")
    for x in (3, 5):
        canvas.fill(x, 1, 7, x, 4, 7, "stripped_oak_log")
    canvas.set(4, 3, 7, "stripped_oak_log[axis=x]")
    # Chimney on the back corner.
    canvas.fill(7, 1, 1, 7, 9, 1, "cobblestone")
    canvas.set(7, 10, 1, "cobblestone_wall")
    canvas.set(8, 0, 1, "cobblestone")
    canvas.set(8, 1, 1, "cobblestone")
    canvas.set(8, 2, 1, "cobblestone_stairs[facing=west]")
    # A beam over the stair for the winch.
    for x in range(2, 7):
        canvas.set(x, 5, 4, "oak_log[axis=x]")
    return canvas


def mine_winch_house():
    """A miners' hut: stone below, timber frame above, a steep roof and a chimney."""
    canvas = winch_house_shell()
    canvas.set(4, 2, 7, "oak_door[facing=north,half=upper,hinge=left,open=false,powered=false]")
    canvas.door(4, 1, 7, "south", "oak_door[facing=north,half=lower,hinge=left,open=false,powered=false]")
    canvas.set(4, 0, 8, "cobblestone")
    canvas.set(3, 3, 8, "wall_torch[facing=south]")
    canvas.set(5, 3, 8, "wall_torch[facing=south]")
    canvas.set(4, 4, 4, "grindstone[face=ceiling,facing=east]")
    canvas.set(2, 4, 4, "lantern[hanging=true]")
    canvas.set(6, 4, 4, "lantern[hanging=true]")
    canvas.well(4, 0, 4, "south", "oak_log")
    # A wood store under the west eave.
    for z in (2, 3):
        canvas.set(0, 0, z, "coarse_dirt")
        canvas.set(0, 1, z, "oak_log[axis=z]")
    canvas.set(0, 2, 3, "oak_log[axis=z]")
    canvas.set(0, 0, 5, "coarse_dirt")
    canvas.set(0, 1, 5, "composter")
    weather(canvas, COBBLE_WEAR, 24, low_bias=0.5)
    return finish(canvas)


def wall_heights(rows):
    """Reads a plan of digits, one per column and north at the top, as the row each column is cut down to; a dot is 'leave alone'."""
    heights = {}
    for z, row in enumerate(rows):
        for x, mark in enumerate(row):
            if mark != ".":
                heights[(x, z)] = int(mark, 16)
    return heights


def grow_over(canvas, cells, seed, ground=(("grass_block", 5), ("moss_block", 2), ("coarse_dirt", 2), ("podzol", 1)),
              plants=("short_grass", "short_grass", "fern", "moss_carpet", "short_grass")):
    """Lets the land back in on the given ground cells: earth instead of paving, and something growing on part of it."""
    rng = random.Random(seed)
    blocks = [block for block, _ in ground]
    weights = [weight for _, weight in ground]
    for x, z in cells:
        if (x, 0, z) in canvas.jigsaws:
            continue
        canvas.set(x, 0, z, rng.choices(blocks, weights)[0])
        above = canvas.get(x, 1, z)
        if (above is None or short(above) == "air") and (x, 1, z) not in canvas.jigsaws and rng.random() < 0.4:
            plant = rng.choice(plants)
            if not (plant in ("short_grass", "fern") and short(canvas.get(x, 0, z)) not in ("grass_block", "moss_block", "podzol", "coarse_dirt")):
                canvas.set(x, 1, z, plant)


def mine_ruin():
    """The miners' hut after the mine was given up: the chimney corner still stands with a scrap of roof, the rest is down."""
    canvas = winch_house_shell()
    # Row each column is cut down to. The north-east corner, by the chimney, stands; the walls fall away from it.
    heights = wall_heights([
        "000000999",
        "0233455b9",
        "020000069",
        "010000058",
        "000000058",
        "010000030",
        "010000020",
        "021202130",
        "000000000",
    ])
    cut_down(canvas, lambda x, z: heights.get((x, z), 99))
    # What is left of the roof: the east slope over the back two bays, ragged at its edge.
    for x, y, z in ((6, 7, 2), (5, 8, 1), (5, 8, 0), (6, 7, 0), (8, 5, 3), (7, 6, 3), (4, 9, 0), (4, 9, 1)):
        canvas.set(x, y, z, "air")
    canvas.set(6, 7, 1, "spruce_stairs[facing=west,half=bottom]")
    # The tie beam over the stair broke off short of the far wall; a lantern still hangs from it.
    for x in range(2, 5):
        canvas.set(x, 5, 4, "air")
    canvas.set(5, 5, 4, "oak_log[axis=x]")
    canvas.set(6, 5, 4, "oak_log[axis=x]")
    canvas.set(5, 4, 4, "lantern[hanging=true]")
    remove_floating(canvas)
    crumble(canvas, 43, share=0.5, from_row=1, protect=lambda x, y, z: (x, z) == (7, 1))
    # The door frame: one post whole, the other broken, the lintel on the ground in front.
    canvas.fill(4, 1, 7, 4, 4, 7, "air")
    canvas.fill(5, 1, 7, 5, 3, 7, "stripped_oak_log")
    canvas.fill(3, 1, 7, 3, 2, 7, "stripped_oak_log")
    canvas.set(3, 3, 7, "air")
    canvas.door(4, 1, 7, "south")
    canvas.well(4, 0, 4, "south", "oak_log")
    # The fallen roof lies where it came down, in the west half: rafters, boards, and the ridge across the floor.
    for x, y, z, block in (
            (2, 1, 2, "oak_log[axis=z]"), (2, 1, 3, "oak_log[axis=z]"), (2, 1, 4, "oak_log[axis=z]"),
            (3, 1, 2, "spruce_stairs[facing=west,half=bottom]"), (2, 2, 2, "spruce_slab"), (3, 1, 1, "air"),
            (2, 1, 5, "spruce_stairs[facing=north,half=bottom]"), (2, 1, 6, "spruce_planks"), (3, 1, 6, "spruce_slab"),
            (2, 2, 6, "spruce_slab"), (6, 1, 6, "oak_log[axis=x]"), (5, 1, 6, "oak_slab"), (6, 1, 5, "cobblestone_slab"),
            (6, 1, 2, "cobweb"), (6, 2, 2, "cobweb"), (5, 1, 2, "oak_planks"), (6, 1, 3, "oak_slab"),
            (0, 1, 4, "oak_log[axis=z]"), (0, 1, 5, "oak_log[axis=z]"), (0, 1, 2, "spruce_stairs[facing=east,half=bottom]"),
            (4, 1, 8, "air"), (3, 1, 8, "stripped_oak_log[axis=x]"), (2, 1, 8, "stripped_oak_log[axis=x]"),
            (6, 1, 8, "cobblestone_slab"), (7, 1, 8, "mossy_cobblestone"), (8, 1, 6, "cobblestone_slab"), (8, 1, 5, "oak_slab")):
        if block == "air":
            continue
        if canvas.get(x, 0, z) is None:
            canvas.set(x, 0, z, "coarse_dirt")
        canvas.set(x, y, z, block)
    # The land comes back in: earth through the floor at the edges, growth around the walls.
    floor_edge = [(x, z) for x in range(2, 7) for z in range(2, 7) if (x in (2, 6) or z in (2, 6)) and (x, z) != (4, 6)]
    grow_over(canvas, [cell for cell in floor_edge if random.Random(cell[0] * 7 + cell[1]).random() < 0.5], 44)
    outside = [(x, z) for x, z, _ in ring(0, 0, 8, 8) if (x, z) != (4, 8) and canvas.get(x, 1, z) is None]
    grow_over(canvas, outside, 45)
    canvas.set(0, 0, 7, "grass_block")
    canvas.set(0, 1, 7, "oak_leaves[persistent=true]")
    canvas.set(0, 1, 6, "oak_leaves[persistent=true]")
    canvas.set(0, 2, 7, "oak_leaves[persistent=true]")
    canvas.set(4, 0, 8, "mossy_cobblestone")
    weather(canvas, {"cobblestone": [("mossy_cobblestone", 0.45)], "cobblestone_stairs": [("mossy_cobblestone_stairs", 0.5)],
                     "cobblestone_slab": [("mossy_cobblestone_slab", 0.5)], "cobblestone_wall": [("mossy_cobblestone_wall", 0.5)],
                     "oak_planks": [("spruce_planks", 0.15)]}, 26, low_bias=0.6)
    hang_vines(canvas, 46, share=0.1, longest=3, rows=(3, 9))
    drop_unsupported(canvas)
    return finish(canvas)


# --- Strongholds: stone brick castles -------------------------------------------------------------------------------

BAILEY = [("cobblestone", 4), ("gravel", 2), ("andesite", 2), ("stone", 2), ("coarse_dirt", 1), ("mossy_cobblestone", 1)]
BRICK_WEAR = {
    "stone_bricks": [("cracked_stone_bricks", 0.07), ("mossy_stone_bricks", 0.05)],
    "stone_brick_stairs": [("mossy_stone_brick_stairs", 0.06)],
    "stone_brick_slab": [("mossy_stone_brick_slab", 0.06)],
    "stone_brick_wall": [("mossy_stone_brick_wall", 0.06)],
    "cobblestone": [("mossy_cobblestone", 0.1)],
}
BRICK_RUIN = {
    "stone_bricks": [("mossy_stone_bricks", 0.3), ("cracked_stone_bricks", 0.2)],
    "stone_brick_stairs": [("mossy_stone_brick_stairs", 0.4)],
    "stone_brick_slab": [("mossy_stone_brick_slab", 0.4)],
    "stone_brick_wall": [("mossy_stone_brick_wall", 0.4)],
    "cobblestone": [("mossy_cobblestone", 0.5)],
    "spruce_planks": [("air", 0.5)],
}


def gate(canvas, x, z, top):
    """A gateway three wide through a wall that runs east to west: rows 1 to 3 open, the portcullis drawn up."""
    canvas.fill(x - 1, 1, z, x + 1, 3, z, "air")
    canvas.fill(x - 1, 3, z, x + 1, 3, z, "iron_bars")
    canvas.set(x, 4, z, "chiseled_stone_bricks")
    for y in range(1, top + 1):
        for side in (-2, 2):
            canvas.set(x + side, y, z, "stone_bricks")


def tower(canvas, x1, z1, top, door_side, walk_level=None, walk_sides=(), cap=False, flag=None):
    """A square tower five wide with a ladder inside, a corbelled head and battlements.

    The head overhangs by one block, so the tower needs a free cell all round. `door_side` is where the ground
    door is; `walk_sides` get a doorway at `walk_level`, where a wall walk or a roof meets the tower. With `cap` the
    head is roofed over with a timber spire that rests on the battlements; `flag` names a banner flown from a pole.
    """
    x2, z2 = x1 + 4, z1 + 4
    canvas.fill(x1, 0, z1, x2, 0, z2, "stone_bricks")
    canvas.fill(x1 + 1, 1, z1 + 1, x2 - 1, top, z2 - 1, "air")
    canvas.walls(x1, 1, z1, x2, top, z2, "stone_bricks")
    canvas.walls(x1, 1, z1, x2, 1, z2, "cobblestone")
    cx, cz = x1 + 2, z1 + 2
    openings = {"north": (cx, z1), "south": (cx, z2), "west": (x1, cz), "east": (x2, cz)}
    # The ladder climbs the wall opposite the ground door.
    back = {"north": "south", "south": "north", "east": "west", "west": "east"}[door_side]
    lx, lz = cx - SIDES[back][0] * -1, cz - SIDES[back][1] * -1
    floors = [top] + ([walk_level - 1] if walk_level else [])
    for floor in floors:
        canvas.fill(x1 + 1, floor, z1 + 1, x2 - 1, floor, z2 - 1, "spruce_planks" if floor != top else "stone_bricks")
    for y in range(1, top + 1):
        canvas.set(lx, y, lz, state("ladder", facing=door_side))
    ox, oz = openings[door_side]
    canvas.fill(ox, 1, oz, ox, 2, oz, "air")
    for side in walk_sides:
        ox, oz = openings[side]
        canvas.fill(ox, walk_level, oz, ox, walk_level + 1, oz, "air")
    # Arrow slits on the faces that look out.
    for side, (ox, oz) in openings.items():
        if side != door_side and side != back and side not in walk_sides:
            for y in ((3, 4) if top < 9 else (3, 4, top - 3, top - 2)):
                canvas.set(ox, y, oz, "air")
            # A sill under each slit and a hood over it, so the opening casts a shadow.
            sx, sz = ox + SIDES[side][0], oz + SIDES[side][1]
            for low in ((3,) if top < 9 else (3, top - 3)):
                if canvas.inside(sx, low - 1, sz) and canvas.get(sx, low - 1, sz) is None:
                    canvas.set(sx, low - 1, sz, state("stone_brick_stairs", facing=OPPOSITE_SIDE[side], half="top"))
                    canvas.set(sx, low + 2, sz, "stone_brick_slab[type=top]")
    corbel_ring(canvas, x1 - 1, z1 - 1, x2 + 1, z2 + 1, top, "stone_brick_stairs")
    crenellate(canvas, x1 - 1, z1 - 1, x2 + 1, z2 + 1, top + 1, "stone_bricks")
    for x, z, _ in ring(x1 - 1, z1 - 1, x2 + 1, z2 + 1):
        if canvas.get(x, top + 1, z) is None:
            canvas.set(x, top + 1, z, "stone_brick_slab")
    for x, z, _ in ring(x1, z1, x2, z2):
        canvas.set(x, top, z, "stone_bricks")
        canvas.set(x, top + 1, z, "air")
    canvas.fill(x1 + 1, top + 1, z1 + 1, x2 - 1, top + 2, z2 - 1, "air")
    canvas.set(cx, top + 1, cz, "torch")
    if cap:
        spire(canvas, x1 - 1, z1 - 1, x2 + 1, z2 + 1, top + 2)
    if flag:
        canvas.set(cx, top + 1, cz, "spruce_fence")
        canvas.set(cx, top + 2, cz, "spruce_fence")
        canvas.set(cx, top + 3, cz, state(flag, rotation=8))
        canvas.set(cx + 1, top + 1, cz, "torch")
    return canvas


def spire(canvas, x1, z1, x2, z2, y):
    """A steep timber roof over a rectangle, its eaves resting on whatever stands under them. Returns the row of its tip."""
    top = pyramid_roof(canvas, x1, z1, x2, z2, y, "spruce_stairs", "spruce_planks")
    for x, z in ((x1, z1), (x1, z2), (x2, z1), (x2, z2)):
        canvas.set(x, y, z, "spruce_slab")
    canvas.set((x1 + x2) // 2, top, (z1 + z2) // 2, "spruce_fence")
    return top


def buttress(canvas, x, z, facing, height=3):
    """A stepped pier against the foot of a wall; `facing` is the side the wall is on."""
    canvas.set(x, 0, z, "cobblestone")
    for y in range(1, height):
        canvas.set(x, y, z, "stone_bricks" if y > 1 else "cobblestone")
    canvas.set(x, height, z, state("stone_brick_stairs", facing=facing, half="bottom"))


def stronghold_keep():
    """A square castle: curtain wall with a tower on each corner, a gate to the south and a keep in the middle."""
    size = 25
    canvas = Canvas(size, 22, size)
    low, high = 2, size - 3
    pave(canvas, low, low, high, high, BAILEY, 51)
    canvas.fill(low, 1, low, high, 8, high, "air")
    # Curtain wall two thick: the outer face carries the parapet, the inner one the wall walk.
    wall_top = 5
    for x, z, side in ring(low, low, high, high):
        canvas.fill(x, 1, z, x, wall_top, z, "stone_bricks")
        canvas.set(x, 1, z, "cobblestone")
    for x, z, side in ring(low + 1, low + 1, high - 1, high - 1):
        canvas.fill(x, 1, z, x, wall_top - 1, z, "stone_bricks")
    crenellate(canvas, low, low, high, high, wall_top + 1, "stone_bricks")
    middle = size // 2
    gate(canvas, middle, high, wall_top + 2)
    canvas.fill(middle - 1, 1, high - 1, middle + 1, 3, high - 1, "air")
    canvas.fill(middle - 2, wall_top + 3, high, middle + 2, wall_top + 3, high, "stone_brick_slab")
    for x in (middle - 2, middle + 2):
        canvas.set(x, wall_top + 3, high, "stone_bricks")
    canvas.fill(middle - 1, wall_top + 1, high, middle + 1, wall_top + 2, high, "stone_bricks")
    for x in (middle - 2, middle + 2):
        torch(canvas, x, 3, high + 1, "south")
    canvas.door(middle, 1, high, "south")
    for x in range(middle - 1, middle + 2):
        canvas.set(x, 0, high + 1, "cobblestone")
    # Corner towers, each reached from the bailey and opening onto the wall walk.
    for x1, z1, door_side, walk_sides in ((1, 1, "south", ("east",)), (size - 6, 1, "south", ("west",)),
                                          (1, size - 6, "north", ("east",)), (size - 6, size - 6, "north", ("west",))):
        # The two towers at the back are roofed; the two beside the gate fly the colours.
        tower(canvas, x1, z1, 9, door_side, walk_level=wall_top, walk_sides=walk_sides, cap=z1 == 1, flag=None if z1 == 1 else "red_banner")
        cx, cz = x1 + 2, z1 + 2
        # The wall walk also leaves the tower along the other wall.
        ox = x1 if x1 > middle else x1 + 4
        oz = z1 + 4 if door_side == "south" else z1
        canvas.fill(cx, wall_top, oz, cx, wall_top + 1, oz, "air")
        canvas.fill(cx, 1, oz, cx, 2, oz, "air")
        del ox

    # The keep: nine square, two floors and a fighting top that overhangs.
    k1, k2 = middle - 4, middle + 4
    keep_top = 12
    canvas.fill(k1, 0, k1, k2, 0, k2, "stone_bricks")
    canvas.fill(k1 + 1, 1, k1 + 1, k2 - 1, keep_top, k2 - 1, "air")
    canvas.walls(k1, 1, k1, k2, keep_top, k2, "stone_bricks")
    canvas.walls(k1, 1, k1, k2, 1, k2, "cobblestone")
    for x, z in ((k1, k1), (k2, k1), (k1, k2), (k2, k2)):
        canvas.fill(x, 1, z, x, keep_top, z, "stone_bricks")
    canvas.fill(k1 + 1, 6, k1 + 1, k2 - 1, 6, k2 - 1, "spruce_planks")
    canvas.fill(k1 + 1, keep_top, k1 + 1, k2 - 1, keep_top, k2 - 1, "stone_bricks")
    # Door facing the gate, with a pointed head.
    canvas.fill(middle, 1, k2, middle, 3, k2, "air")
    canvas.set(middle, 4, k2, "chiseled_stone_bricks")
    for x in (middle - 1, middle + 1):
        torch(canvas, x, 3, k2 + 1, "south")
    # Windows: slits below, pairs above.
    for offset in (-2, 2):
        for y in (3, 4):
            canvas.set(k1, y, middle + offset, "air")
            canvas.set(k2, y, middle + offset, "air")
            canvas.set(middle + offset, y, k1, "air")
        for y in (8, 9):
            for x, z in ((k1, middle + offset), (k2, middle + offset), (middle + offset, k1), (middle + offset, k2)):
                canvas.set(x, y, z, "iron_bars")
    # Ladder up the north wall to the hall and the roof.
    for y in range(1, keep_top + 1):
        canvas.set(middle, y, k1 + 1, "ladder[facing=south]")
    # Fighting top.
    corbel_ring(canvas, k1 - 1, k1 - 1, k2 + 1, k2 + 1, keep_top, "stone_brick_stairs")
    crenellate(canvas, k1 - 1, k1 - 1, k2 + 1, k2 + 1, keep_top + 1, "stone_bricks")
    for x, z, _ in ring(k1 - 1, k1 - 1, k2 + 1, k2 + 1):
        if canvas.get(x, keep_top + 1, z) is None:
            canvas.set(x, keep_top + 1, z, "stone_brick_slab")
    canvas.fill(k1, keep_top + 1, k1, k2, keep_top + 2, k2, "air")
    # A timber roof over the fighting top, resting on the battlements, and the colours above it.
    tip = spire(canvas, k1 - 1, k1 - 1, k2 + 1, k2 + 1, keep_top + 2)
    canvas.set(middle, tip + 1, middle, "red_banner[rotation=8]")
    # Sills and hoods at the hall windows, and banners either side of the door.
    for offset in (-2, 2):
        for x, z, side in ((k1 - 1, middle + offset, "west"), (k2 + 1, middle + offset, "east"),
                           (middle + offset, k1 - 1, "north"), (middle + offset, k2 + 1, "south")):
            canvas.set(x, 7, z, state("stone_brick_stairs", facing=OPPOSITE_SIDE[side], half="top"))
            canvas.set(x, 10, z, "stone_brick_slab[type=top]")
        canvas.set(middle + offset, 6, k2 + 1, "red_wall_banner[facing=south]")
    # Buttresses along the curtain between the towers, and banners beside the gate.
    for along in (9, 12, 15):
        buttress(canvas, 1, along, "east")
        buttress(canvas, size - 2, along, "west")
        buttress(canvas, along, 1, "south")
    for x in (middle - 4, middle + 4):
        buttress(canvas, x, size - 2, "north")
    for x in (middle - 3, middle + 3):
        canvas.set(x, 5, high + 1, "red_wall_banner[facing=south]")
    # Inside the keep: light, and a rail round the stair.
    curb(canvas, middle, middle, "stone_brick_wall")
    for x, z, facing in ((k1 + 1, middle, "east"), (k2 - 1, middle, "west"), (middle - 2, k2 - 1, "north"), (middle + 2, k2 - 1, "north")):
        torch(canvas, x, 3, z, facing)
        torch(canvas, x, 9, z, facing)
    canvas.set(middle, 5, middle, "iron_chain[axis=y]")
    canvas.set(middle, 4, middle, "lantern[hanging=true]")
    canvas.set(middle, keep_top + 1, middle, "lantern")
    canvas.well(middle, 0, middle, "south", "stone_bricks")
    # The bailey: a path from gate to door, a lean-to with hay against the west wall.
    for z in range(k2 + 1, high - 1):
        for x in range(middle - 1, middle + 2):
            canvas.set(x, 0, z, "cobblestone" if (x + z) % 3 else "stone_bricks")
    for z in range(k1 + 2, k2 - 1):
        canvas.set(low + 2, 3, z, "spruce_slab[type=top]")
        canvas.set(low + 3, 3, z, "spruce_slab[type=top]")
    for z in (k1 + 2, k2 - 2):
        canvas.fill(low + 3, 1, z, low + 3, 2, z, "spruce_fence")
    canvas.set(low + 2, 1, k1 + 3, "hay_block")
    canvas.set(low + 2, 1, k1 + 4, "hay_block")
    canvas.set(low + 2, 2, k1 + 3, "hay_block")
    canvas.set(low + 2, 1, k2 - 3, "cauldron")
    return canvas


def stronghold_castle():
    canvas = stronghold_keep()
    stonework(canvas, 52)
    weather(canvas, BRICK_WEAR, 52, low_bias=0.8)
    return finish(canvas)


def stronghold_gatehouse():
    """A gatehouse: two towers and the hall between them, the stair down behind the portcullis."""
    canvas = Canvas(19, 18, 13)
    h1, h2, z1, z2 = 5, 13, 2, 10
    hall_top = 7
    canvas.fill(h1, 0, z1, h2, 0, z2, "stone_bricks")
    pave(canvas, h1 + 1, z1 + 1, h2 - 1, z2 - 1, [("stone_bricks", 4), ("cobblestone", 2), ("andesite", 1)], 61)
    canvas.fill(h1 + 1, 1, z1 + 1, h2 - 1, hall_top, z2 - 1, "air")
    canvas.walls(h1, 1, z1, h2, hall_top, z2, "stone_bricks")
    canvas.walls(h1, 1, z1, h2, 1, z2, "cobblestone")
    canvas.fill(h1 + 1, hall_top, z1 + 1, h2 - 1, hall_top, z2 - 1, "stone_bricks")
    crenellate(canvas, h1, z1, h2, z2, hall_top + 1, "stone_bricks")
    middle = 9
    gate(canvas, middle, z2, hall_top)
    canvas.door(middle, 1, z2, "south")
    for x in range(middle - 1, middle + 2):
        canvas.set(x, 0, z2 + 1, "cobblestone")
        canvas.set(x, 0, z2 + 2, "cobblestone")
    # A window over the gate and slits in the back wall.
    for x in (middle - 1, middle + 1):
        canvas.fill(x, 5, z2, x, 6, z2, "iron_bars")
        canvas.fill(x, 3, z1, x, 4, z1, "air")
    # The towers stand forward of the hall and share a wall with it.
    for x1, door_side, walk_side in ((1, "east", "east"), (13, "west", "west")):
        tower(canvas, x1, 7, 11, door_side, walk_level=hall_top + 1, walk_sides=(walk_side,), cap=True)
    for x in (4, 14):
        torch(canvas, x, 3, 12, "south")
        canvas.set(x - 1 if x == 4 else x + 1, 8, 12, "red_wall_banner[facing=south]")
    # A timber gallery over the gate, between the towers, for dropping things on whoever knocks.
    for x in range(middle - 3, middle + 4):
        canvas.set(x, 5, z2 + 1, "spruce_slab[type=top]")
        canvas.set(x, 6, z2 + 1, "spruce_fence" if abs(x - middle) != 2 else "spruce_planks")
        canvas.set(x, 7, z2 + 1, "spruce_planks" if abs(x - middle) in (2, 3) else "spruce_fence")
        canvas.set(x, 8, z2 + 1, state("spruce_stairs", facing="north", half="bottom"))
    for x in (middle - 2, middle + 2):
        canvas.set(x, 4, z2 + 1, state("spruce_stairs", facing="north", half="top"))
    canvas.fill(middle - 1, 5, z2, middle + 1, 6, z2, "air")
    # Buttresses against the back of the hall.
    for x in (h1 + 2, h2 - 2):
        buttress(canvas, x, z1 - 1, "south")
    for z in (3, 5):
        buttress(canvas, h1 - 1, z, "east")
        buttress(canvas, h2 + 1, z, "west")
    # Inside the hall.
    curb(canvas, middle, 6, "stone_brick_wall")
    for x, z, facing in ((h1 + 1, 4, "east"), (h2 - 1, 4, "west"), (middle - 2, z1 + 1, "south"), (middle + 2, z1 + 1, "south")):
        torch(canvas, x, 3, z, facing)
    canvas.set(middle, 6, 6, "iron_chain[axis=y]")
    canvas.set(middle, 5, 6, "iron_chain[axis=y]")
    canvas.set(middle, 4, 6, "lantern[hanging=true]")
    canvas.well(middle, 0, 6, "south", "stone_bricks")
    stonework(canvas, 62)
    weather(canvas, BRICK_WEAR, 62, low_bias=0.8)
    return finish(canvas)


def stronghold_ruin():
    """The castle after centuries: the gate arch and one tower stand, the keep is a broken shell, the yard has gone to grass."""
    canvas = stronghold_keep()
    size = canvas.size[0]
    middle = size // 2
    k1, k2 = middle - 4, middle + 4
    for position, text in list(canvas.cells.items()):
        if short(text).endswith("_banner") or short(text) in ("hay_block", "cauldron"):
            canvas.cells[position] = "air"
    broad = value_noise(71, 5.0)
    fine = value_noise(72, 2.0)

    def height(x, z):
        rough = (fine(x, z) - 0.5) * 3.0
        if abs(x - middle) <= 3 and z >= size - 4:
            return 8
        if x >= size - 7 and z >= size - 7:
            return 11
        if x >= size - 7 and z <= 6:
            return 5 + 6 * broad(x, z) + rough
        if x <= 6 and z <= 6:
            return 2 + 3 * broad(x, z) + rough * 0.5
        if x <= 6 and z >= size - 7:
            return 4 + 5 * broad(x, z) + rough
        if k1 - 1 <= x <= k2 + 1 and k1 - 1 <= z <= k2 + 1:
            # The keep fell away from its north-west corner, which still stands to the eaves.
            near = max(0.0, 1.0 - ((x - k1) ** 2 + (z - k1) ** 2) ** 0.5 / 11.0)
            return 3 + 12.5 * near ** 1.2 + rough
        return 1.5 + 4.5 * broad(x, z) + rough * 0.5

    fallen = cut_down(canvas, height, protect=lambda x, y, z: abs(x - middle) <= 2 and abs(z - middle) <= 2 and y <= 1)
    del fallen
    remove_floating(canvas)
    crumble(canvas, 75, share=0.5, from_row=2)
    drop_unsupported(canvas)
    # The way in stays open: gate, path, keep door, and the stair with its rail.
    canvas.fill(middle - 1, 1, middle + 3, middle + 1, 3, size - 2, "air")
    canvas.fill(middle - 1, 3, size - 3, middle + 1, 3, size - 3, "iron_bars")
    canvas.door(middle, 1, size - 3, "south")
    canvas.well(middle, 0, middle, "south", "stone_bricks")
    curb(canvas, middle, middle, "mossy_stone_brick_wall")
    for x in (middle - 2, middle + 2):
        canvas.set(x, 2, middle + 2, "lantern")

    def clear_way(x, z):
        return (abs(x - middle) <= 1 and z > middle) or (abs(x - middle) <= 2 and abs(z - middle) <= 2)

    # Rubble lies thickest against the walls it fell from; roof timber lies inside the keep and the towers.
    rng = random.Random(76)
    stone = ["cobblestone", "mossy_cobblestone", "cracked_stone_bricks", "stone_brick_slab", "mossy_stone_brick_slab", "cobblestone_slab",
             "stone_brick_stairs[facing=east]", "stone_brick_stairs[facing=north]", "andesite", "mossy_stone_bricks"]
    timber = ["spruce_slab", "spruce_stairs[facing=south]", "spruce_stairs[facing=west]", "spruce_planks", "spruce_slab"]
    for x in range(1, size - 1):
        for z in range(1, size - 1):
            if clear_way(x, z) or canvas.get(x, 0, z) is None:
                continue
            here = canvas.get(x, 1, z)
            if here is not None and short(here) != "air":
                continue
            beside_wall = any(canvas.get(x + dx, 1, z + dz) is not None and short(canvas.get(x + dx, 1, z + dz)) in
                              ("cobblestone", "stone_bricks", "mossy_cobblestone", "mossy_stone_bricks", "cracked_stone_bricks", "andesite", "tuff")
                              for dx, dz in SIDES.values())
            in_keep = k1 < x < k2 and k1 < z < k2
            roll = rng.random()
            if roll < (0.4 if beside_wall else 0.05):
                canvas.set(x, 1, z, rng.choice(timber) if in_keep and rng.random() < 0.5 else rng.choice(stone))
                if beside_wall and rng.random() < 0.3 and short(canvas.get(x, 1, z)) in ("cobblestone", "mossy_cobblestone", "andesite",
                                                                                              "cracked_stone_bricks", "mossy_stone_bricks"):
                    canvas.set(x, 2, z, rng.choice(["stone_brick_slab", "mossy_cobblestone_slab", "cobblestone_slab"]))
    # The yard has gone to grass, with a bush or two where nobody walks.
    yard = [(x, z) for x in range(4, size - 4) for z in range(4, size - 4)
            if not clear_way(x, z) and not (k1 <= x <= k2 and k1 <= z <= k2) and short(canvas.get(x, 0, z) or "air") != "air"
            and (canvas.get(x, 1, z) is None or short(canvas.get(x, 1, z)) == "air") and rng.random() < 0.6]
    grow_over(canvas, yard, 77, ground=(("grass_block", 6), ("moss_block", 2), ("coarse_dirt", 2)))
    for x, z in ((5, 13), (18, 9), (9, 19)):
        if short(canvas.get(x, 1, z) or "air") in ("air", "short_grass", "fern", "moss_carpet"):
            canvas.set(x, 0, z, "grass_block")
            canvas.set(x, 1, z, "oak_leaves[persistent=true]")
            canvas.set(x + 1, 1, z, "oak_leaves[persistent=true]")
            canvas.set(x, 2, z, "oak_leaves[persistent=true]")
    stonework(canvas, 52, mossy=0.25, cracked=0.15)
    weather(canvas, BRICK_RUIN, 73, low_bias=0.8)
    hang_vines(canvas, 78, share=0.05, longest=4, rows=(3, 12))
    remove_floating(canvas)
    drop_unsupported(canvas)
    return finish(canvas)


DESIGNS = {
    "trial_chambers/stairhead": trial_stairhead,
    "trial_chambers/pavilion": trial_pavilion,
    "trial_chambers/ruin": trial_ruin,
    "mineshaft/pit_head": mine_pit_head,
    "mineshaft/winch_house": mine_winch_house,
    "mineshaft/ruin": mine_ruin,
    "stronghold/castle": stronghold_castle,
    "stronghold/gatehouse": stronghold_gatehouse,
    "stronghold/ruin": stronghold_ruin,
}
