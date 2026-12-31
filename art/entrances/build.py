"""Writes the entrance designs as structure files into the mod's data, and a preview picture of each.

Usage: python3 art/entrances/build.py [name ...]     (no names: all designs)
The previews go to qa/runs/entrance-previews/ (git-ignored, not part of the mod).
"""
import sys
from pathlib import Path

from designs import DESIGNS
from preview import sheet

PROJECT = Path(__file__).resolve().parents[2]
STRUCTURES = PROJECT / "src/main/resources/data/groundwork/structure/entrance"
PREVIEWS = PROJECT / "qa/runs/entrance-previews"

names = sys.argv[1:] or list(DESIGNS)
for name in names:
    canvas = DESIGNS[name]()
    target = STRUCTURES / f"{name}.nbt"
    target.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(target)
    picture = PREVIEWS / f"{name.replace('/', '_')}.png"
    picture.parent.mkdir(parents=True, exist_ok=True)
    sheet(canvas, picture)
    print(f"{name}: {canvas.size[0]} x {canvas.size[1]} x {canvas.size[2]}, {len(canvas.cells)} blocks")
