"""A block grid to build a design in, with the helpers the designs share, and the writer for structure files.

A cell that was never set is left out of the file, so the terrain there stays as it is. "air" is written and clears
the cell. Block states are written the way commands write them: "oak_stairs[facing=north,half=top]".
"""
from nbt import Int, write

DATA_VERSION = 5136
OPPOSITE = {"north": "south", "south": "north", "east": "west", "west": "east"}
CLOCKWISE = {"north": "east", "east": "south", "south": "west", "west": "north"}
STEP = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}


def parse_state(text):
    name, _, rest = text.partition("[")
    properties = {}
    if rest:
        for pair in rest.rstrip("]").split(","):
            key, _, value = pair.partition("=")
            properties[key.strip()] = value.strip()
    if ":" not in name:
        name = "minecraft:" + name
    return name, properties


class Canvas:
    def __init__(self, size_x, size_y, size_z):
        self.size = (size_x, size_y, size_z)
        self.cells = {}
        self.jigsaws = {}

    def inside(self, x, y, z):
        return 0 <= x < self.size[0] and 0 <= y < self.size[1] and 0 <= z < self.size[2]

    def set(self, x, y, z, block):
        if not self.inside(x, y, z):
            raise ValueError(f"({x}, {y}, {z}) is outside {self.size}")
        if block is None:
            self.cells.pop((x, y, z), None)
        else:
            self.cells[(x, y, z)] = block
        self.jigsaws.pop((x, y, z), None)

    def get(self, x, y, z):
        return self.cells.get((x, y, z))

    def fill(self, x1, y1, z1, x2, y2, z2, block):
        for x in range(min(x1, x2), max(x1, x2) + 1):
            for y in range(min(y1, y2), max(y1, y2) + 1):
                for z in range(min(z1, z2), max(z1, z2) + 1):
                    self.set(x, y, z, block)

    def walls(self, x1, y1, z1, x2, y2, z2, block):
        """The four sides of a box, without floor and roof."""
        for x in range(min(x1, x2), max(x1, x2) + 1):
            for z in range(min(z1, z2), max(z1, z2) + 1):
                if x in (x1, x2) or z in (z1, z2):
                    for y in range(min(y1, y2), max(y1, y2) + 1):
                        self.set(x, y, z, block)

    def jigsaw(self, x, y, z, name, orientation, final_state):
        self.set(x, y, z, f"jigsaw[orientation={orientation}]")
        self.jigsaws[(x, y, z)] = (name, final_state)

    def well(self, x, y, z, entry, newel):
        """Marks where the stair down starts: the 3 by 3 around it is cleared for three rows above the floor."""
        self.fill(x - 1, y + 1, z - 1, x + 1, y + 3, z + 1, "air")
        self.jigsaw(x, y, z, "groundwork:well", f"down_{entry}", newel)

    def door(self, x, y, z, facing, final_state="air"):
        self.jigsaw(x, y, z, "groundwork:door", f"{facing}_up", final_state)

    def save(self, path):
        palette = []
        index = {}
        blocks = []
        for (x, y, z), text in sorted(self.cells.items(), key=lambda item: (item[0][1], item[0][2], item[0][0])):
            if text not in index:
                name, properties = parse_state(text)
                entry = {"id": name}
                if properties:
                    entry["properties"] = dict(sorted(properties.items()))
                index[text] = len(palette)
                palette.append(entry)
            block = {"pos": [Int(x), Int(y), Int(z)], "state": Int(index[text])}
            if (x, y, z) in self.jigsaws:
                name, final_state = self.jigsaws[(x, y, z)]
                block["nbt"] = {
                    "id": "minecraft:jigsaw", "name": name, "target": "minecraft:empty", "pool": "minecraft:empty",
                    "final_state": final_state if ":" in final_state else "minecraft:" + final_state, "joint": "rollable",
                    "placement_priority": Int(0), "selection_priority": Int(0),
                }
            blocks.append(block)
        write(path, {
            "DataVersion": Int(DATA_VERSION),
            "size": [Int(value) for value in self.size],
            "palette": palette,
            "blocks": blocks,
            "entities": [],
        })
