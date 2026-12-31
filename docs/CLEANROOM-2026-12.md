# Grounding, piece reading and terrain defaults, written anew (December 2026)

Three parts of Groundwork were written again from functional briefs, without their earlier code: the grounding pass, the reading of what kind of thing a structure piece is, and five defaults of the terrain pass. This document holds the brief each part was written from, every decision taken, and where each number, table and list comes from. It is the record for anyone who asks how these parts came to be.

A second round, on 2026-12-31, did the same for four smaller pieces: the test for a village, the test for a world without ground, the list of ground blocks a template carries, and the number mixing behind the ground patches. It is recorded at the end, under "Second round".

A third round, also on 2026-12-31, did it for four more: reading terrain heights many columns at a time, the noise behind the uneven outline of shaped ground, the choice of a village's path blocks, and a small rectangle helper. It also gave every "random but fixed" choice in the mod one shared source. It is recorded under "Third round".

## What was and was not looked at

Looked at:

- The briefs below, as given.
- Minecraft 26.4 itself: its classes (through `javap`), its block and tag lists, its structure templates as loaded by a running server.
- The rest of Groundwork as it stood with the earlier parts already removed: the call sites show which questions the rest of the mod asks.
- Fabric API's public interfaces for data attachments, which Groundwork already depends on.
- Groundwork's own survey tools and what they measured, including on a build of the previous version that was compiled only to produce a jar and figures.

Not looked at, at any point:

- The code, data, pages or documentation of StructureGrounding, StructBlend, Structure Generation Improver (SGI: Foundations!) or any other mod.
- The earlier contents of the removed files (`placement/GroundPalette.java`, `GroundReskin.java`, `SurfaceSample.java`, `SurfaceSampleHolder.java`, `GroundworkTags.java`, `structure/FootprintMask.java` and the block tags `learnable`, `paths`, `protected`, `replaceable`): not in this checkout's history, not in other checkouts, not in build outputs or released jars.
- The audit folder kept beside the project.
- The earlier descriptions of these parts in `docs/DESIGN.md`, `docs/SHAPING_SPEC.md` and the README were treated as untrusted and not followed; they were replaced at the end.

One thing was seen by accident: a search of the issue notes for a village showed half a sentence saying that the earlier "contact row" was the lowest of a template's first eight rows holding some minimum number of blocks. The rest row described below was designed before that and works differently (by how far the begun columns spread, not by a count), and was left as it was.

Names of classes, methods, fields, constants, settings and tags are new. The settings loader still reads the earlier setting names so that existing config files keep their values; those names are the only thing carried over.

## Part 1: grounding

### The brief

When a structure is generated, the plain ground blocks it brought with it (dirt, grass, sand, gravel and the path blocks in its template) should look as if they belong where the structure landed: sand in a desert, red sand and terracotta in badlands, snow on a snowy peak, a believable mix where the forest floor is a mix. Building material is never touched. Nothing is left in an impossible state: no plant on a block it cannot grow on, no sand or gravel hanging over air or water.

The local ground is to be found from the natural terrain around the structure in that world, so that modded biomes and terrain work, with sensible behaviour where the surroundings give no answer. The result must be the same for the same seed and must not depend on the order chunks are generated in. Paths can be left, fitted or always replaced. Block tags in the `groundwork` namespace say what is structure soil, what is a path, what is never touched and what natural blocks may be taken. It runs for every structure piece during world generation and has to be cheap. Old config files must keep working.

### How the ground is sampled

**When.** At the end of the game's terrain step for a chunk. At that moment the chunk holds its final natural ground (in 26.4 the surface blocks and the caves are made in that same step) and nothing else: no structure, no tree, no snow layer. Reading then means a probe can never mistake a building or a plant for ground.

**What.** Sixteen columns per chunk on a four-block lattice, starting two blocks in from the chunk's edge, so the lattice carries on unbroken into the neighbouring chunks. Sixteen is the smallest square lattice that still puts a probe within three blocks of every column of the chunk; with nine chunks read together that is 144 probes for one decision, which is plenty to see a one-in-sixteen share of a second block. Each probe keeps three blocks: the top of the ground, the block right under it, and the block five down. Five because the game lays a biome's soil three to four blocks thick, so the fifth block is the first that is reliably the rock below. It also records whether water lies on the top.

**The top of the ground** is the highest whole, opaque block of the column. That passes through water, ice, powder snow, a layer of snow and leaves, which makes two things true at once: under a lake the probe reads the bed, and a chunk read later (see below) reads nearly what it would have read on the day it was generated. The chunk's own height maps are deliberately not used. Testing showed why: a height map that anything asked for before the terrain existed is still empty when the terrain step ends, and a census taken from it is sixteen probes of air.

**Kept with the chunk.** The census is saved in the chunk's own data (a Fabric data attachment, `groundwork:ground_census`: the list of different blocks met, 48 one-byte references to it and one number for the wet probes). This is what makes the result independent of generation order. A structure that reaches across a chunk border needs the ground of the neighbouring chunk, and that neighbour may have been generated a second ago or last year, may be finished, unloaded and reloaded. Kept only in memory, its census would be gone and the neighbour would have to be read with its buildings and trees on it, giving different answers for different orders. An early version did exactly that, and a test that generated the same village in two orders caught it. A census that cannot be read back whole is dropped, and the chunk is read again as it stands; the same happens for chunks from before this version. That fallback is the one place where the answer can differ slightly from what a fresh world would give.

### From probes to a choice per block

**The ground of a place.** For the chunk a structure is being placed in, the censuses of that chunk and its eight neighbours are added up with weights 4, 2 and 1 (the chunk, its sides, its corners): a 1-2-1 kernel each way. With it the blend shifts gradually from chunk to chunk across a biome border, instead of jumping at chunk edges.

Dry probes give the **cover** (tops) and the **body** (the blocks under them). Wet probes give the **bed**. The deep blocks give the **rock**, whichever whole, lasting block is commonest. Only blocks in the `local_ground` tag count for cover, body and bed.

**When there is no answer.** A blend needs a weight of 12 behind it: three of the chunk's own probes, or as much from around it. Less than that is a pocket of soil on a rock face. And at least a quarter of the dry weight must be takeable ground: where three quarters of the land is bare rock or ice, dressing a structure in the little soil there is would misdescribe the place. Without an answer, soil stays as built. Foundations, which must put something, fall back to the local rock, and under water to gravel, the commonest sea floor.

**Mixes.** A blend keeps at most four blocks with their shares. More than four in one neighbourhood is noise. A block below one sixteenth of the ground (`rareGroundCutoff`, 0.0625) is left out: with 144 probes that is nine probes, enough not to be a single stray one. The commonest block always stays. Equal shares are ordered by block id so that the order never depends on which chunk was counted first.

**Which block where.** A world-seeded number from 0 to 255 for every position picks a block of the blend in proportion to its share. The number is constant over irregular patches: space is cut into squares four blocks wide, each square owns a point somewhere inside it, and a position belongs to the nearest point. Four blocks gives patches of about sixteen columns, so a house's yard shows several and none is a single speck. The patches change every three blocks of height so that a tall fill is not striped from top to bottom. Because the number depends only on the seed and the position, the same block comes out whichever chunk asks first.

### What happens to each block

Only blocks the structure wrote in the chunk being generated are considered, and of those only structure soil. Each is decided on its own, from what it is and what lies on and beside it:

| The block | Becomes |
| --- | --- |
| Soil with water on it, or under a block and beside water | The bed |
| Surface soil (grass, sand, gravel) lying open | The cover |
| Surface soil under a block, and under soil (the dirts) anywhere | The body |
| A walkway | By the `walkways` setting |

Bare dirt in a template stays earth where earth is what lies under the grass, and turns to sand where sand does: that is why under soil takes the body even in the open.

**Walkways.** `leave` keeps path blocks as built. `always` gives them the cover like any soil. `fit`, the default, asks whether a trodden path is at home here: where the commonest cover is a block the game itself lets a shovel turn into a path, the path stays. Elsewhere it becomes the packed form of the ground: sandstone on sand, red sandstone on red sand, packed mud on mud, and the ground itself where there is no such form (snow, terracotta). The pairs are the game's own: sandstone is what it puts under sand, packed mud is made from mud.

**No impossible states.** After a block changes, whatever stands on it is asked whether it can still stand there (the game's own survival test); if not it is removed, and so is what stood on that, up to 24 blocks (taller than any cactus, cane or bamboo grows by itself). Whole blocks, blocks holding data and kept blocks end the sweep. A falling block that would end up with air or water under it becomes its firm form instead: sandstone, red sandstone, stone for gravel, the local rock for anything else.

**Order.** No block's outcome depends on another block's outcome, so the order of visiting does not matter.

### Tags

Chosen by going through the 26.4 block list and its tags and asking of each kind of block: would a builder use this as plain ground, and does the game lay it as natural ground?

| Tag | Holds | Why |
| --- | --- | --- |
| `groundwork:grounding/surface_soil` | `#minecraft:grass_blocks`, sand, red sand, gravel | The blocks the game lays as the top of natural ground and templates use as lawn, yard and beach |
| `groundwork:grounding/under_soil` | `#minecraft:dirt` | The earths found under a top block or as bare ground |
| `groundwork:grounding/walkways` | dirt path | The one block that is a path by nature |
| `groundwork:grounding/kept` | suspicious sand and gravel, farmland, `#minecraft:concrete_powders`, soul sand, soul soil | Loot, crops and chosen building material that look like soil; never touched and never cleared as a plant |
| `groundwork:grounding/local_ground` | `#minecraft:grass_blocks`, `#minecraft:dirt`, sand, red sand, gravel, snow block, mud, clay, `#minecraft:badlands_terracotta` | What the game's surface rules lay as cover, body or bed and a structure can sensibly be dressed in |

Left out of `local_ground` on purpose: stone and the other rocks (a house on a cliff keeps its lawn), ice and packed ice, powder snow (a trap), moss and sculk (grown features, not laid ground), sandstone (it lies under sand, never as cover), nylium and other Nether ground (other dimensions are not dressed). Clay is takeable but not structure soil, so a template's clay is never changed. All are ordinary data-pack tags.

The older tag `groundwork:soil` was no longer referenced by any code and was removed with the others.

### Settings

Section `grounding` of `config/groundwork.json`:

| Setting | Default | Choices | Meaning | Earlier name it is read from |
| --- | --- | --- | --- | --- |
| `enabled` | true | | The whole pass | `enabled` |
| `walkways` | `fit` | `leave`, `fit`, `always` | What happens to path blocks | `pathMode`: `keep`, `adapt`, `always` |
| `mixing` | `patches` | `patches`, `single` | A mix in patches, or the commonest block only | `mixedPalettes`: true, false |
| `rareGroundCutoff` | 0.0625 | 0.01 to 1 | The share a block needs to join a mix | `mixMinimumShare` |
| `removeStrandedPlants` | true | | Take away plants left on ground they cannot grow on | `clearUnsupportedPlants` |
| `firmFallingBlocks` | true | | Sand and gravel over a hole become their firm form | `gravitySupport` |
| `depthLimit` | -1 | -1 or more | Soil more than this far under the natural ground stays as built | `maxDepth` |

The earlier names are the ones written by versions up to 0.4.0. Every setting of the section had an earlier name; none is new in meaning (an earlier revision of this table called `depthLimit` new, which was wrong: the loader reads it from `maxDepth`). A file with the earlier names loads with every value carried over; where both names are present the new one wins; a value the loader cannot read gives a warning and the default. The per-structure override `grounding` is unchanged. New installs get the new names only. Unit tests cover each of these.

### Cost

Measured with the repo's own timer over the vanilla survey (about 8,100 chunks): the census takes 58 ms in all, 7 microseconds a chunk; finishing structures (foundations and grounding together) 76 ms. The previous version spent 372 ms and 111 ms on the same steps. Nothing is allocated per block, no chunk is loaded, and neighbours are only read.

## Part 2: what kind of thing a piece is

### The brief

From a piece's template blocks alone, before it is placed, tell apart: an ordinary building that should stand on level ground; something that floats or stands in water on purpose; loose natural debris; a small decoration that should get no platform of its own; and an open or partial base from a solid floor. Criteria and numbers are to come from measurements of vanilla 26.4 templates, with the table recorded and representative cases as unit tests. The helper tests for "natural ground" and "decorative" blocks are to be designed from the block list. The water sampling that classes a whole structure as floating, submerged or on land is to be redesigned, keeping the roles.

### The tool

`/gwqa templates <label>` (in `src/qa`) asks the running server for every structure template it has, reads each with the mod's own reader and writes one line per template: the kind, base, rest row and every measurement, with the template as a grid of letters, one per block. All figures below come from that file for the vanilla server (1,520 templates). The same was run on a stack with several third-party structure packs (8,482 templates) as a check that criteria chosen on vanilla hold elsewhere; it changed two decisions, noted where they come up.

### Blocks

Each block of a template is one of nine kinds, decided as far as possible by shape, so that blocks from other mods sort themselves:

- **Nothing:** air, structure voids, barriers, light blocks, jigsaw blocks, and fluids other than water.
- **Water.**
- **Timber** (logs, mushroom stems, mangrove roots) and **foliage** (leaves, every plant, vines, mushroom caps, bee nests, moss carpets, cocoa, bamboo, cane, cactus): together "growth".
- **Trim:** anything with no collision shape (a torch, a sign, a carpet).
- **Post:** fences and walls.
- **Fitting:** a block that does not fill its square of floor or is under half a block tall (a door, a trapdoor, a chest, a lantern), and beds. A full block, a slab and a stair cover the whole square and stand at least half a block tall; that is the line.
- **Earth:** the world's own ground carried in a template (see below). Farmland and paths are soil somebody worked and count as mass.
- **Woodwork:** planks and the slabs and stairs cut from them. **Mass:** every other carrying block.

Mass, woodwork, earth and timber "carry". A column begins at its lowest carrying block.

**Carried terrain** (the earth kind) was defined again in the second round; the definition and the reason for every entry are under "Second round" below. **Decorative** is trim, posts and fittings as defined above.

### The rest row

Going up from the bottom, the rest row is the first row by which the columns that have begun reach across at least half of the piece's extent in one direction. Fence posts count as legs for this.

This rule came from three measured cases. Wrecks begin with a keel one block wide that runs most of the hull's length: it reaches across. Some houses have a block or two lower than the rest under one corner (`desert_farm_2`, a step; `savanna_cartographer_1`, a stair foot): these do not reach across, and the next row is tried. A count of blocks cannot separate the two, because a keel can be as few blocks as a step. Posts were added after the third-party check: a tent pitched on a ring of fence posts was read as resting where its cloth begins, and the ground was raised into the posts.

### The base

The **lower body** is the columns that begin within three rows above the rest row. Three, because that stays under the eaves of every vanilla house, so roofs do not count. The **rest share** is the part of the lower body that begins on the rest row.

| Measured on vanilla | Rest share |
| --- | --- |
| The 20 shipwrecks | 0.12 to 0.34 |
| The 220 village houses | 0.57 (`plains_tannery_1`, `snowy_small_house_7`) to 1.0 |

Below 0.45, the middle of that gap, the base is **open**. From 0.75 it is **solid**; between, **partial** (41 village houses, the ones with porches and overhangs low down).

### The kinds, in the order they are tested

1. **Debris:** growth outnumbers worked blocks at least sixteen to one. `pillager_outpost/feature_logs` is the one vanilla case (no worked block at all); sixteen allows a lantern or a chest on a log pile.
2. **Ornament:** the piece spans less than 25 squares of ground (five by five) or begins fewer than 13 columns. The smallest vanilla houses span exactly 25 (`desert_small_house_4`) and 30 (`snowy_small_house_8`, which stands on 22 columns). The largest vanilla ornaments, the outpost tents and a village crossroad, span 20. Thirteen columns is half of the smallest house's floor: four pillars far apart are an arch, not a house.
3. **Watercraft**, any of:
   - a **hull**: an open base, at least nine tenths of the carrying blocks wood, and columns beginning on at least three of the lower body's four rows (a row counts with a tenth of the lower body's columns). All 20 wrecks are 99 % wood or more and widen over three or four rows, upright, on their side or keel up. The wood and the widening were added after the third-party check, which held dozens of stone houses that begin one row above a few footing stones: an open base, but everything begins on one row, and they are not wood. The open-based vanilla pieces that are not ships (blackstone bridges, fossils) have no wood at all, so any share between would separate them; nine tenths leaves room for ballast or a hearth.
   - a **deck**: nothing but wood, at most two rows from bottom to top. A raft or a pier.
   - a **moored** piece: a boat entity in the template and no earth. A boathouse on its own soil is a house.
4. **Building:** everything else.

Two further answers for buildings:

- **On legs:** an open base, with the row on which most of the lower body begins two or more rows above the rest row. `savanna_cartographer_1` is the vanilla case, a house on two-high posts. One row is a footing or a step, not a leg. By natural water the village layout leaves such a house where it is.
- **Wide base:** a solid base of 144 columns or more (twelve by twelve): wider than the ordinary slope is long, so it gets the wide slope. In vanilla: the giant ruined portals, the big ocean ruins, three village meeting points, `grass_16x16`, and Groundwork's own castle.
- **Walled:** at least eight columns with carrying blocks in both rows above the rest row, two sides of the smallest room. Used to pick the anchor piece of a structure.

Buildings and watercraft want level ground on land. Debris and ornaments get nothing of their own.

A jigsaw piece that places several templates over each other at one spot (a "list" element: the outpost's watchtower with its overgrown copy) is read through the first of them. Without that the outpost had no building at all once its tents were ornaments.

### The table

What the vanilla 26.4 templates are read as:

| Templates | Building, solid base | Building, partial base | Building, open base | Building on legs | Watercraft | Debris | Ornament | Empty |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `abandoned_camp` | 289 | 3 | 1 | 0 | 0 | 0 | 4 | 0 |
| `ancient_city` | 56 | 0 | 0 | 0 | 0 | 0 | 2 | 0 |
| `bastion` | 85 | 42 | 2 | 4 | 0 | 0 | 17 | 17 |
| `desert_well` | 1 | 0 | 0 | 0 | 0 | 0 | 1 | 0 |
| `end_city` | 13 | 1 | 1 | 2 | 0 | 0 | 3 | 0 |
| `entrance` (Groundwork's own) | 9 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| `fossil` | 0 | 12 | 0 | 2 | 0 | 0 | 2 | 0 |
| `igloo` | 1 | 1 | 0 | 0 | 0 | 0 | 1 | 0 |
| `nether_fossils` | 0 | 0 | 0 | 0 | 0 | 0 | 14 | 0 |
| `pillager_outpost` | 2 | 0 | 0 | 0 | 0 | 1 | 6 | 2 |
| `ruined_portal` | 13 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| `shipwreck` | 0 | 0 | 0 | 0 | 20 | 0 | 0 | 0 |
| `spring` | 1 | 9 | 0 | 0 | 0 | 0 | 0 | 0 |
| `trail_ruins` | 71 | 5 | 0 | 0 | 0 | 0 | 8 | 0 |
| `trial_chambers` | 116 | 0 | 0 | 0 | 0 | 0 | 69 | 6 |
| `underwater_ruin` | 48 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| `village/common` | 0 | 0 | 0 | 0 | 0 | 0 | 1 | 20 |
| `village/decays` | 3 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| `village/desert` | 62 | 0 | 0 | 0 | 0 | 0 | 8 | 6 |
| `village/plains` | 81 | 8 | 0 | 0 | 0 | 0 | 10 | 5 |
| `village/savanna` | 85 | 0 | 0 | 1 | 0 | 0 | 7 | 5 |
| `village/snowy` | 61 | 16 | 0 | 0 | 0 | 0 | 7 | 5 |
| `village/taiga` | 59 | 17 | 0 | 0 | 0 | 0 | 10 | 6 |
| `woodland_mansion` | 52 | 1 | 0 | 0 | 3 | 0 | 17 | 0 |
| all 1,520 | 1,108 | 115 | 4 | 9 | 23 | 1 | 187 | 73 |

By name, the pieces that are not buildings among the structures Groundwork works on:

- **Watercraft:** all 20 shipwrecks.
- **Debris:** `pillager_outpost/feature_logs`.
- **Ornaments:** the outpost's cages, tents and targets; the village lamps and lamp posts, `plains_accessory_1`, the taiga decorations, `well_bottom` and the small street pieces; the igloo's ladder shaft; the desert well's sand pocket.
- **Empty:** the outpost's plates, the villager and animal markers.
- **Buildings:** every village house, farm, pen and meeting point, the outpost's watchtower, both igloo rooms, every ruined portal and ocean ruin, the desert well.

The three mansion "watercraft" are wooden floor pieces of a structure Groundwork does not shape. The unit tests draw one synthetic template for each line of the criteria: a house, a house on footing stones, a hut on legs, a tent on posts, a hull, a hull with ballast, a raft, a pier, a plaza, a boathouse, a log pile, a lamp, a cage, four pillars, a wide base.

### Floating, submerged, on land

The structure's anchor piece is read against the natural ground at nine points: the middles of the nine parts its box falls into when each side is cut in three. Every point stands for the same share of the box, so "more than half of the points" is "more than half of the piece".

- **In water** means more than half of the nine points stand in natural water, however shallow. Depth is not asked here because it is asked next.
- In water and a watercraft: **floating**.
- In water otherwise (and not a land building that has merely strayed over a shore, which the terrain pass tests itself): the water line decides. If at most a third of the box's height is under the surface of the middle wet point, the piece shows most of itself and was built to stand in the water: **floating**. Otherwise it lies under it: **submerged**. A third, because a ruin on the sea floor is under water entirely and a tower in a lake stands in it to its ankles; a third sits between with room on both sides.
- Its ground level further above the highest of the nine surfaces than the fill limit plus its own height: **airborne**. Further up than any fill reaches, by more than itself.
- Its top below the lowest of the nine surfaces: **buried**.
- Otherwise **on land**.

Villages and structures that pick their height while being placed are handled before any of this, as they were. The config's `role` values mean what they meant.

## Part 3: defaults of the terrain pass

Five defaults were looked at again: `slopeRadius` 16, `wideSlopeRadius` 24, `maxUnderfillDepth` 48, `villageRadius` 6 and `slopeIrregularity` 1.0. (`slopeIrregularity` was renamed `outlineRoughness` in the second round; this part keeps the name it was measured under.) One changed (`wideSlopeRadius`, to 20). Four stayed, because the survey favoured the number already there or could not tell the candidates apart; the figures for each follow. Only the default changes: a config file that names a setting keeps its value, and every file Groundwork has written names all five.

### How it was measured

One survey per candidate, each changing one setting from the others' present values: the vanilla stack, one seed, every surface structure kind the survey set covers, 322 buildings. The figures are sums over those buildings:

- **sheer**: cells where ground Groundwork made stands as a sheer face beside a building;
- **bare**: cells where made ground was left as bare stone;
- **cliffs changed** and **buried**: natural cliff columns near a building that the plan altered, and those it covered;
- **edge**: how far the ground at the walls is from the floor level, summed;
- **steps of 4+**: buildings with a made step of four blocks or more beside them;
- **plan**: milliseconds spent planning the shapes in the whole run.

Air under floors (5 cells), water replaced (547), floating cells (30) and the tallest step (30) were the same in every run and are left out. This is one seed. A difference of a few cells in three hundred is within what another seed would move, and is read that way below.

### `wideSlopeRadius`: 24 to 20

| Value | sheer | bare | cliffs changed | buried | edge | steps of 4+ | plan |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 16 | 273 | 188 | 3235 | 941 | 323 | 24 | 2895 |
| 18 | 287 | 146 | 3301 | 963 | 320 | 25 | 2656 |
| **20** | 288 | 139 | 3339 | 980 | 326 | 25 | 2659 |
| 22 | 292 | 136 | 3392 | 995 | 329 | 25 | 3510 |
| 24 (was) | 294 | 135 | 3425 | 1006 | 326 | 26 | 2966 |
| 28 | 307 | 135 | 3487 | 1033 | 324 | 26 | 3128 |
| 32 | 308 | 135 | 3538 | 1043 | 323 | 26 | 3160 |

Every step longer changes and buries more natural cliff and leaves more sheer faces: a long fade reaches further into ground that was fine. Going shorter helps steadily until bare stone starts to show: from 24 down to 20 it rises by 4 cells, from 20 to 18 by 7 and from 18 to 16 by 42. 20 is the last value before that turn: 86 fewer cliff columns changed than at 24 (2.5%), 26 fewer buried, 6 fewer sheer cells, one building fewer with a step of four, for 4 more bare cells.

### `slopeRadius`: stays 16

| Value | sheer | bare | cliffs changed | buried | edge | plan |
| --- | --- | --- | --- | --- | --- | --- |
| 8 | 302 | 170 | 3205 | 979 | 318 | 2203 |
| 12 | 301 | 142 | 3346 | 998 | 317 | 2177 |
| 14 | 298 | 148 | 3410 | 1006 | 319 | 3433 |
| **16** | 294 | 135 | 3425 | 1006 | 326 | 2966 |
| 20 | 299 | 144 | 3446 | 1004 | 321 | 3328 |
| 24 | 299 | 144 | 3446 | 1004 | 326 | 4069 |

16 has the fewest sheer cells and the fewest bare cells of the six. 12 changes 79 fewer cliff columns and plans faster, and pays 7 sheer and 7 bare cells for it; with the wide fade at 20 as well, 12 gave 292 sheer and 150 bare against 288 and 139 for 16. Nothing here favours another number, so it stays.

### `villageRadius`: stays 6

| Value | sheer | bare | sheer + bare | cliffs changed | buried |
| --- | --- | --- | --- | --- | --- |
| 3 | 324 | 114 | 438 | 3394 | 988 |
| 4 | 315 | 118 | 433 | 3404 | 995 |
| 5 | 315 | 129 | 444 | 3412 | 999 |
| **6** | 294 | 135 | 429 | 3425 | 1006 |
| 7 | 280 | 146 | 426 | 3442 | 1015 |
| 8 | 281 | 166 | 447 | 3461 | 1018 |

This setting trades one fault for the other: a longer shortest fade leaves fewer sheer faces and more bare stone and changed cliff. 6 and 7 are level (the sums differ by 3 cells, and 7 changes 17 more cliff columns); 5 and 8 are both worse. With no value clearly ahead, the present one stays.

### `slopeIrregularity`: stays 1.0

| Value | sheer | bare | cliffs changed | buried | edge |
| --- | --- | --- | --- | --- | --- |
| 0 | 292 | 162 | 3614 | 1043 | 314 |
| 0.5 | 301 | 158 | 3544 | 1038 | 314 |
| 0.75 | 299 | 147 | 3483 | 1031 | 322 |
| **1.0** | 294 | 135 | 3425 | 1006 | 326 |

The noise only ever shortens a fade, so the full setting also means the least ground touched: fewest bare cells, fewest cliff columns changed and buried. The even outline (0) fits the walls a little closer (edge 314 against 326) and is worse on the rest. 1.0 is the top of the range and the best value in it.

### `maxUnderfillDepth`: stays 48

16, 32, 48 and 64 gave the same figure in every column: nothing the survey measures moves with this setting, because it only decides how far down a cave under a floor is closed and how far below its level a village house may find its ground. The survey can therefore not choose. What it does give is the tallest drop beside any building, 30 blocks: a depth of 32 would cover that with two blocks to spare, 48 covers it with room for a cave under the drop, and 64 buys nothing measured. Planning time did not differ beyond run-to-run noise (2751 to 2966 ms). The evidence does not favour a change, so the number stays.

## Checks

All of this was run on 2026-12-30 with the build of the final commit, against a build of the `mc-26.4` branch as it stood before the two parts were removed ("before"). Server only; no game client was opened. Pictures are top views and cut-aways drawn by the QA tool, and one perspective view of the test village.

### Unit tests

`./gradlew build --offline` passes with 240 tests and no failures. 198 were there before; 42 are new: 17 for the piece reading (one synthetic template per line of the criteria), 12 for the choice of local ground, 4 for the patch noise, 4 for saving the ground census, 5 for the grounding settings and their earlier names.

### Vanilla stack, one seed

The survey generates four of each structure kind in its set (14 kinds, 56 structures) and measures every building.

| Measure, summed | Before | After |
| --- | --- | --- |
| Buildings measured | 339 | 322 |
| of them in villages | 316 | 318 |
| Floor cells over air | 20 | 5 |
| Deepest gap under a floor | 6 | 3 |
| Floating cells (structure measure) | 55 | 30 |
| Ground left inside a building's box | 66 | 48 |
| Ground at the walls off the floor level | 382 | 326 |
| Made ground standing as a sheer face | 335 | 288 |
| of that beside water | 2 | 7 |
| Made ground left as bare stone | 173 | 139 |
| Water replaced | 4982 | 547 |
| Natural cliff columns changed | 3391 | 3339 |
| Natural cliff columns buried | 946 | 980 |
| Buildings with a made step of 4 or more | 26 | 25 |
| Tallest face | 10 | 10 |
| Generation time, all structures | 115.8 s | 118.2 s |

Most of the drop in the first rows is the pillager outpost: before, 23 of its pieces were measured as buildings (tents, cages, targets), now the tower alone (4). Villages only:

| Villages only | Before | After |
| --- | --- | --- |
| Floor cells over air | 6 | 5 |
| Ground inside a box | 48 | 48 |
| Ground at the walls off level | 296 | 297 |
| Sheer made ground | 290 | 287 |
| of that beside water | 2 | 7 |
| Bare stone | 138 | 124 |
| Water replaced | 3024 | 8 |
| Cliff columns changed | 3362 | 3327 |
| Cliff columns buried | 939 | 977 |
| Buildings with a made step of 4+ | 23 | 24 |

By village kind, sheer cells before and after: desert 69 and 70, plains 155 and 165, savanna 1 and 1, snowy 63 and 51, taiga 2 and 0. Bare stone in plains villages went from 30 to 44 and in taiga villages from 35 to 7.

**Better:** almost no water is replaced in villages now (the taiga and plains villages of this seed lost 2,428 and 410 water blocks before, none now); fewer floors over air; less bare stone overall; outposts.
**Worse:** sheer made ground beside water in the plains villages (0 to 6 cells), 10 more sheer cells and 14 more bare cells in plains villages, 38 more natural cliff columns buried in villages (4%), one more building with a made step of four.
**Different:** pillager outposts. The tower is shaped as a building on land; tents, cages and targets get no ground of their own. Around outposts 539 water blocks are replaced against 1,958, and 1 sheer cell stands against 45. A taiga meeting point is now counted as a building, which doubles the survey's cliff figure for taiga villages (2.4% to 4.8% of ring samples) without any sheer cell being made there.

Spacing between neighbours is the same: 362 large pieces both times, pairs touching 12 and 12, one block apart 8 and 8, two blocks apart 15 and 14. The steps between touching pairs sum to 8 against 4.

**Time.** The whole run's generation time was 118.2 s against 115.8 s in this pair of runs and 112.1 s against 115.8 s in an earlier pair with the same code paths; the difference is inside the run-to-run spread. Groundwork's own timers: noting the ground 90 ms for 7,596 chunks (the part it replaces: 372 ms), finishing structures 77 ms (111 ms), planning 2,890 ms (3,114 ms), reading structures 2,567 ms (2,612 ms). Heights and layout, which this work did not touch, vary by 5 to 10% between runs.

**Repeatability.** The final build gave figure for figure the same survey as the candidate run with the same settings (two separate servers). Ground decisions were compared chunk by chunk between two generation orders and across a restart on a badlands village: 26 of 26 chunks the same, and the same count of every surface block. A checksum over all blocks cannot be used for this, because the game's own generation differs slightly with the order chunks are asked for even with Groundwork switched off.

### The owner's mod stack, the test village

One village (a third-party village pack on a river cliff), measured twice with the final build with identical figures.

| Measure, summed | Before | After |
| --- | --- | --- |
| Buildings measured | 32 | 30 |
| Floor cells over air | 1 | 3 |
| Deepest gap, summed | 5 | 12 |
| Ground inside a box (worst building) | 47 (23) | 70 (34) |
| Ground over a box | 7 | 4 |
| Sheer made ground | 340 | 231 |
| Tallest faces, summed | 194 | 135 |
| Made steps, summed | 218 | 175 |
| Bare stone | 39 | 40 |
| Ground at the walls off level | 496 | 429 |
| Cliff columns changed | 1264 | 1156 |
| Cliff columns buried | 405 | 352 |
| Water replaced | 0 | 0 |

Pieces whose ring of ground is level with them: 26 of 66 both times; one piece is now one block off.

**Better:** a third less sheer made ground, lower faces and steps, fewer cliff columns changed and buried. About two thirds of that came with the piece reading (sheer 233 with the old default) and the rest with the shorter wide fade.
**Worse:** more ground left inside boxes (70 against 47; one building 34 against 23) and two more floor cells over air. Two pieces the old code treated as buildings are ornaments now.

Time, both builds run side by side: reading structures 217 ms against 142 ms for 15 structures (the template reading costs more on large third-party pieces; it is done once per template), noting the ground 10 ms against 65 ms, planning 580 against 575 ms, finishing 44 against 45 ms.

The template table of this stack (8,482 templates) was read through for misreadings; that is where the hull and leg rules got their present form.

### Pictures

All in `qa/runs/pictures/` of the work tree (not committed) and looked at:

- **Desert, badlands, snowy slopes, old-growth forest:** a plains-style village forced into each by a test data pack, with grounding on and off (`grounding-<biome>-<n>-on.png` and `-off.png`). Desert: grass yards and dirt paths become sand, the village reads as built on the desert. Badlands: the same in red sand and terracotta. Snowy slopes: path stretches that lie under snow blocks are gone, the rest is unchanged. Forest: no difference to see at this scale; the ground there is grass, which is what a plains village brings.
- **Shipwrecks, an ocean ruin, outposts, one village of each kind** from the survey, before and after (`vanilla-*-before.png`, `-after.png`). Wrecks and the ruin stand as before. The outpost tower stands as before.
- **The test village** in perspective and as a map (`profile-village-*.png`): nearly the same; one cliff-edge house sits slightly differently.

### Not checked

- No game client, so nothing was seen as a player sees it, and client-side effects of the saved ground data (there should be none; it is server data) were not looked at.
- One seed on the vanilla stack and one village on the owner's stack. Jungle, swamp and mushroom ground, the Nether and the End were not looked at for grounding.
- Ocean ruins and shipwrecks pick their own height and get foundations only; the survey has no building figures for them, so they were compared in pictures and by the count of water blocks around them, which is the same before and after for every wreck and ruin.
- What the game logs when a world with saved ground data is opened after Groundwork is removed.
- Chunks generated before this version have no saved ground data; structures finishing in them read the ground at that moment instead. That path was exercised while the saving was being built (it was the only path then) but has no test of its own and was not surveyed in its final form.
- Performance was measured with the mod's own timers on short runs, not with a profiler or a long pregeneration.
- The remaining code was not reviewed for likeness to anything; only the two parts and the five defaults were in scope.

## Second round (2026-12-31)

Four smaller pieces were taken out and written again the same way, and a handful of names changed. The same rules held as in the first round: nothing of any other mod was looked at, the removed code was not looked at (not in this checkout's history, not in other checkouts, build outputs or released jars), and the audit folder was not opened. What was looked at: the briefs, the code that calls the four pieces, Minecraft 26.4's classes, data files, block list and tags, a running 26.4 server, and this document.

Three fact-finding commands were added to the QA helper for this round (`src/qa/.../WorldFacts.java`). Every number below comes from what they wrote on the vanilla server:

- `/gwqa starts <structure> <count> <label>`: the pieces of some starts of a structure, each with its box and what it is read as. Only the starts are made, no terrain.
- `/gwqa blockuse <label>`: for every block, how many templates of each family hold it and how many blocks that is.
- `/gwqa floor <label>`: what the world-floor test reads in the dimension the command is run in.

### Part 4: is this structure a village?

**The brief.** Decide whether a structure start is treated as a village by the terrain pass. Anything in the game's village tag is one. Beyond that, an untagged structure from another mod should count when it is a settlement: several separate buildings spread over an area, as opposed to one large building assembled from many jigsaw pieces (a castle, a mansion, a dungeon) or a single building with a few ornaments. Definition, criteria and thresholds are to be designed here and measured on vanilla 26.4.

**What is measured.** The buildings of a start are its rigid pieces that the piece reading calls a building or a watercraft (the list the caller already has; streets, lamps, markers and debris are not in it). Each building is asked one question: does any other building touch it? Two buildings touch when, seen from above, their boxes share a wall, meet at a corner or overlap. The test for that is one comparison: a box grown by one column reaches exactly the columns right beside it, so whatever it meets is touching. A building that touches no other **stands free**.

The reasoning behind the question: a jigsaw connection puts a piece's box flush against the box of the piece it hangs on. A castle, a mansion or a dungeon is assembled room against room, so every piece touches another. In a settlement a house hangs on a street, the street is not a building, and so most houses have open ground on every side. No grouping of pieces is worked out and none is needed: counting the buildings that stand free is enough to tell the two apart.

**The table.** 257 starts on one seed, as generated by the game with Groundwork's passes switched off (so villages are as the game lays them, not as Groundwork spreads them):

| Structure | Starts | Buildings | Standing free | Share standing free |
| --- | ---: | ---: | ---: | ---: |
| `village_desert` | 20 | 5 to 28 | 3 to 16 | 0.29 to 0.83 |
| `village_plains` | 20 | 6 to 25 | 6 to 25 | 0.67 to 1.00 |
| `village_savanna` | 20 | 6 to 23 | 4 to 20 | 0.44 to 1.00 |
| `village_snowy` | 20 | 7 to 26 | 7 to 22 | 0.54 to 1.00 |
| `village_taiga` | 20 | 8 to 25 | 5 to 21 | 0.62 to 1.00 |
| `abandoned_camp_*` (8 of the 18 kinds) | 64 | 1 to 2 | 0 | 0 |
| `pillager_outpost` | 8 | 1 | 0 | 0 |
| `ancient_city` | 5 | 64 to 73 | 0 | 0 |
| `trail_ruins` | 5 | 16 to 20 | 0 | 0 |
| `trial_chambers` | 5 | 48 to 66 | 0 | 0 |
| `bastion_remnant` | 6 | 11 to 63 | 0 | 0 |
| `mansion` | 5 | 192 to 214 | 0 | 0 |
| `end_city` | 6 | 8 to 47 | 0 to 2 | 0 to 0.08 |
| `igloo` | 5 | 1 to 2 | 0 | 0 |
| `ocean_ruin_cold` | 5 | 3 | 0 | 0 |
| `ocean_ruin_warm` | 5 | 1 to 6 | 0 to 6 | 0 to 1.00 |
| `ruined_portal`, `shipwreck` | 5 each | 1 | 0 | 0 |
| `desert_pyramid`, `jungle_pyramid`, `swamp_hut`, `monument`, `stronghold`, `fortress` | 5 each (fortress 3) | 0 (no templates) | 0 | 0 |

The free buildings of an end city are its ship and, once, a small piece two blocks from the rest. The one `ocean_ruin_warm` start with six free buildings is a ruin cluster: six small ruins scattered over a patch of sea floor, which is a settlement by this definition and by eye. It never reaches the test, because ocean ruins pick their height while placing and are handled before it. Of everything in the table only the villages, the abandoned camps and the outpost reach the test in the game: the others are underground, bury themselves, sit at a fixed height or are not placed from a start's fixed positions.

**The criteria.** A structure is a settlement when

- at least **3** of its buildings stand free: "several". The smallest village measured had three (of five buildings), and the most any other structure had was two; and
- at least **one building in 5** stands free. Among villages the lowest share was 0.29 (a desert village, 4 of 14: desert houses often share a wall), among everything else the highest was 0.08. One in five lies between with room on both sides. This is what keeps a castle with a few huts in its yard a castle.

All 100 villages pass on these two alone, without the tag; every other start in the table fails, the ruin cluster excepted. Tagged structures do not go through the count at all.

**Code.** `structure/Settlement.java` holds the count and the two numbers and knows nothing of the game; `StructureProfiles.isVillage` hands it the boxes. `SettlementTest` has nine cases: houses along a street, rooms wall to wall, a castle with two outbuildings, a great hall with three huts (three free of thirty-three), one building or two tents, three houses, a town of terraces, what counts as touching, and the measured extremes.

**Not covered.** No settlement from another mod was measured in this round (no network, and the owner's profile was not used), so the claim that untagged settlements pass rests on the vanilla villages passing without their tag. A settlement whose houses are all built wall to wall along its streets (a walled town of terraces) would read as one building; its pack can tag it, and the config's `role: village` says the same.

### Part 5: a world without ground

**The brief.** The terrain pass must do nothing in worlds that have no continuous ground to blend into (the End, floating-island or void presets, modded sky dimensions) and must keep working in the Overworld. To be recognised from first principles and checked on the vanilla presets.

**The idea.** Ground that Groundwork raises or lowers has to run out into ground that is already there. On an island hanging in nothing, past the rim there is none. What such worlds share, whatever their blocks, sea level or name, is that the bottom of the world is empty; a world with ground has rock at its lowest layer everywhere. So the test asks the generator itself: `WorldFloor` reads nine columns, on a three by three lattice 1,024 blocks apart around the origin, and looks at the lowest block of each. If fewer than half are solid, the world has no floor and the terrain pass leaves it alone. A fluid at the bottom is not a floor.

- **Nine columns, 1,024 apart:** far enough apart that no one island or cave holds two of them, and an odd number so there is always a majority. In the vanilla worlds all nine agree every time, so the count is headroom for modded worlds with holes or pillars.
- **The same nine for every caller,** so every chunk of a world gets the same answer whichever is generated first. It is worked out once per world and kept.
- **The lowest block the generator makes,** not the lowest of the dimension: floating islands generate from y 0 in a dimension that goes down to -64, and the column the generator returns starts where its terrain does.
- Sea level, the default block and the dimension's name are not used: a data pack can give a sky world any of them.

**What each world reads as** (`/gwqa floor`, seed 1234567; the last four are the game's own terrain settings given a dimension each by the test pack `qa/datapacks/world-kinds`):

| World | Terrain settings | Columns with a floor | Read as |
| --- | --- | ---: | --- |
| Overworld | `minecraft:overworld` | 9 of 9 | ground |
| Nether | `minecraft:nether` | 9 of 9 | ground (whether the Nether is shaped is decided elsewhere) |
| The End | `minecraft:end` | 0 of 9 | no floor: skipped |
| Amplified | `minecraft:amplified` | 9 of 9 | ground |
| Large biomes | `minecraft:large_biomes` | 9 of 9 | ground |
| Floating islands | `minecraft:floating_islands` | 0 of 9 | no floor: skipped |
| Caves | `minecraft:caves` | 9 of 9 | ground |

The method moved out of `TerrainShaper` and is `WorldFloor.isMissing`. It is asked only for chunks that have a structure near them.

### Part 6: terrain a template carries

**The brief.** Is this template block the world's own ground carried along in a structure template, so that it reads as earth and not as building material? To be defined by going through the 26.4 block list and tags, with a reason for every entry.

**The definition.** A block is carried terrain when the world generator lays it as ground or rock, and the game's own templates do not build with it. The first half was read from the game's data: the material rules of each dimension name the blocks the terrain step lays (`data/minecraft/worldgen/material_rule`), and the tags the generator's own features use (`moss_replaceable`, `lush_ground_replaceable`, `dripstone_replaceable_blocks`) say what else lies in its place. The second half was measured: `/gwqa blockuse` counted every block in all 1,520 vanilla templates.

| Block or tag | In? | Templates holding it, blocks (summed over the blocks of the row) | Why |
| --- | --- | --- | --- |
| `#minecraft:substrate_overworld`: dirt, coarse and rooted dirt, grass block, podzol, mycelium, mud, muddy mangrove roots, moss and pale moss | in | dirt 439, 10,710; grass block 283, 7,672; the rest 50, 499 | The soils. In templates they are the yard a house brings along. A tag, so a mod's soil joins by joining the game's tag |
| `#minecraft:sand`: sand, red sand, suspicious sand | in | 80, 3,206 | Desert yards, the sea floor of ocean ruins |
| Gravel, suspicious gravel | in | 186, 13,928 | The buried ground of trail ruins, sea floor |
| Clay | in | 9, 142 | Small patches in village and camp templates; a terrain feature lays it, and it is in `lush_ground_replaceable` |
| `#minecraft:base_stone_overworld`: stone, granite, diorite, andesite, tuff, deepslate | in | 116, 17,746 | Rock as it lies. Cut, cobbled and polished stone are other blocks and stay building material |
| Calcite, sulfur, cinnabar | in | 0; 10, 985; 10, 841 | Laid by the material rules; in templates only in the ten springs, as their rock |
| Netherrack, `#minecraft:nylium`, end stone | in | netherrack 15, 1,876; the others 0 | The ground of the other two dimensions. Netherrack is the scorched patch a ruined portal brings |
| Sandstone, red sandstone | out | 10, 283 | Laid under sand, but the desert well is built of it, and it is the plain form of what desert houses are made of |
| Terracotta, plain and coloured | out | terracotta, white and orange alone 87, 1,580 | Laid in badlands, but walls and floors in desert, savanna and plains villages and trail ruins |
| Snow block | out | 35, 729 | Laid on peaks, but the igloo is built of it and 22 snowy village templates hold it |
| Ice, packed ice, blue ice | out | 18, 365 | Built with in snowy village houses and the igloo |
| Powder snow | out | | Has no collision; sorted as trim before this is asked |
| Ores, raw ore blocks | out | coal ore 10, 588 | A deposit, not ground; the coal in fossils is part of the fossil |
| Soul sand, soul soil, magma | out | soul sand 13, 231; magma 73, 287 | Placed for what they do (a soul fire, a bubble column) |
| Basalt, blackstone | out | 221, 62,311 | What bastions are built of |
| Farmland, dirt path | out | 34, 856; 541, 13,544 | Soil somebody worked; they count as mass, as they did |
| Bedrock, obsidian, everything else | out | | Not laid as ground, or built with |

The method is `BlockTraits.isCarriedTerrain`. The table of what the vanilla templates are read as (Part 2) was made again with it and is the same in every cell.

The survey's own measure of "ground left inside a building's box" counts blocks in a finished world, not in a template, and there a snow cap, farmland and a path are ground. It keeps counting them, in the QA helper, on top of carried terrain.

### Part 7: the numbers behind the patches

**The brief.** A well-mixed 64-bit number for each grid square of a world (seed, square x, square z), and a way to fold the height layer into a patch's number to give 0 to 255. The mixing is to be our own construction, not a hash recalled from elsewhere with its constants.

**What was built.** No constants of our own at all. The game has a 64-bit mixer that it seeds its own random sources with, `RandomSupport.mixStafford13`, and the three steps call it:

- a square's number is `mix(mix(seed + squareX) + squareZ)`: the seed takes in one coordinate, is mixed, takes in the other, is mixed again. Each step is one-to-one, so two squares of one world can only share a number by chance in 2^64, and the two coordinates are not interchangeable;
- the roll of a position is the top eight bits of `mix(patchNumber + layer)`, where the layer is the height divided by three, rounded down.

The geometry around it (squares four blocks wide, a point in each from the low four bits of its number, a column belonging to the nearest point, layers of three) was not part of this round and is as it was.

**Tested.** `PatchNoiseTest` kept its four cases and gained five: every one of the 64 bits is set in half of 6,400 squares, within five standard deviations; changing one seed bit, or stepping to the next square in x or in z, changes 32 of 64 bits on average, within half a bit; (a, b) never equals (b, a) or (-a, -b); no number repeats in 16,384 squares; patches average 16 columns and none passes 49. Measured over 1,024 by 1,024 columns on four seeds: 15.9 columns to a patch, the largest 32 to 34, the same roll next door 70 % of the time, every roll value drawn between 0.80 and 1.19 times its even share (the unevenness is that of patches, not of bits: 65,536 patches spread over 256 values).

One existing test had to be widened: the mixed-forest test of `LocalGroundTest` counted three blocks over 4,096 columns, which is 256 patches, and asked the rarest (32 patches expected) to be within a quarter of its share. That holds for some seeds and mixers and not for others. It now counts 65,536 columns and asks for an eighth.

### Names

Plain renames; nothing they touch behaves differently, except where noted.

| Was | Is | Note |
| --- | --- | --- |
| `GroundBlend.Tally` | `GroundBlend.Weights` | |
| local `wooden` in `BlockTraits` | `cutFromPlanks` | |
| `PieceAnatomy.Strip(minX, maxX, z)`, `restStrips()` | `PieceAnatomy.FloorRun(z, firstX, lastX)` with `length()`, `restRuns()` | |
| the set `covered`, `StructureProfile.coveredPieceBoxes` | `unbearded`, `unbeardedPieceBoxes` | The pieces taken out of the game's beard |
| `GenerationTimer.NANOS`, `CALLS`, `start()`, `stop(part, started)` | each `Part` keeps its own two totals; `GenerationTimer.now()` and `Part.addSince(began)` | |
| `PlacementWindow.MAX_RECORDED = 1 << 20` | `MOST_PLACES_FOLLOWED = 16 * 16 * 384` | See below |
| `TerrainShape.IRREGULARITY_SHARE` | `ROUGH_OUTLINE_SHARE` | Still 0.3 |
| setting `terrain.slopeIrregularity` | `terrain.outlineRoughness` | Read from the old name too; see below |

**The placement window's limit.** A window keeps what one structure writes into one chunk, by position. So it can never hold more entries than the chunk has blocks: 16 by 16 columns times the height of the world. For the Overworld's 384 rows that is 98,304, and less in the Nether and the End (256 rows). The limit is that number: in the three vanilla dimensions it cannot be passed, and in a taller world from a data pack (the game allows up to 4,064 rows) a structure would have to write more than a whole Overworld chunk's worth into one chunk to pass it, and then it is merely not grounded, as before. The check moved to after a write is noted, so that a window holding exactly every block of an Overworld chunk still counts as within the limit.

**The renamed setting.** `terrain.outlineRoughness` (0 to 1, default 1.0) is how uneven the outer edge of the shaped ground is: at 0 every slope runs out the same distance from its building, towards 1 it ends up to three tenths sooner in places. `slopeIrregularity` is the name written by versions up to 0.4.0; the loader reads it wherever the new name is absent, the new name wins when both are there, a value it cannot read gives one warning and the default, and new installs get the new name only. `SettingsLoaderTest` has a case for each. The note in a newly written config describes the setting in those words.

### Checks of the second round

Run on 2026-12-31 with the build of this round's commit, server only, seed 1234567. Nothing was compared against a build of the code that was removed, because that code was not to be built or read; the figures stand alone.

- **Build and unit tests.** `./gradlew build qaJar --offline` passes with 258 tests and no failures: 240 from before, 9 for the settlement count, 5 more for the patch numbers, 4 for the renamed setting.
- **Templates.** `/gwqa templates` on the vanilla server gives the Part 2 table again cell for cell (1,520 templates: 1,108, 115, 4, 9, 23, 1, 187, 73), so the new list of carried terrain moves no vanilla piece to another kind.
- **Survey.** `qa/run_server.py <label> vanilla on --survey set --count 1 --fresh` completed with no error or warning from Groundwork in the log. One start of each of the 15 kinds in the set; 106 buildings measured, 85 of them in villages. Summed over the buildings: floor cells over air 0; deepest gap 0; made ground standing as a sheer face 52 (51 in the snowy village, none beside water); made ground left as bare stone 47; ground at the walls off the floor level 683 (106 in villages; the rest is the buried trail ruins, which Groundwork does not shape); water replaced in villages 7; natural cliff columns changed 330 and buried 123; buildings with a made step of four or more 5; generation time for all structures 28.6 s. This is one start per kind where the first round's tables had four, so the two are not to be compared.
- **Villages are villages.** All five vanilla villages of the survey came out with the role village and were shaped. The pillager outpost came out as a building on land, as before. Apart from the tag, all 100 villages of the table in Part 4 pass the settlement count on their own.
- **Worlds without a floor are skipped.** The test pack gives a dimension to plains on floating-islands terrain and one to plains on End terrain, so that villages generate there. Four villages were generated in them (about 1,400 chunks): the terrain pass planned nothing (its counter stood at 9 runs before and after, all 9 from the Overworld's spawn area), while the same village in the amplified dimension right afterwards took it to 201. An end city generated in the real End moved it neither.
- **Not checked.** No game client. No third-party settlement or sky dimension. One seed. The village layout (the spreading of houses) is a separate step from the terrain plan and is not stopped by the world-floor test, in this round as before it; it ran for the villages in the two floorless test dimensions.
- The test worlds were deleted afterwards. The command output is kept in `qa/runs/cleanroom2/` of the work tree (not committed): the starts, the block census, the floor readings, the template table, the survey and the patch figures.

## Third round (2026-12-31)

Four more pieces were taken out and written again from briefs, and a few small things were restated. The rules were those of the first two rounds: nothing of any other mod was looked at, the removed code was not looked at (not in this checkout's history, not in other checkouts, build outputs or released jars), the audit folder was not opened, and nothing was fetched from the network. What was looked at: the briefs, the code that calls the four pieces, Minecraft 26.4's classes (through `javap`) and structure templates, a running 26.4 server, and this document.

Two things were seen that were meant to be left unread. While searching the documents for passages to replace, the search printed the old paragraph on the outline noise in `SHAPING_SPEC.md` (two layers of lattice values, 8 and 3 blocks apart) and two sentences in `DESIGN.md` and `COMPATIBILITY.md` saying that the first eight batches of a world used to be checked against single columns. Both came up after the designs below were written and measured, and neither was followed: the noise here has no lattice of values and one layer, and the check here is a different rule with different numbers. All three passages now describe what was built in this round.

Every figure below was measured in this round on the vanilla server, seed 1234567, and is kept in `qa/runs/cleanroom3/` of the work tree (not committed).

### Part 8: many columns at a time

**The brief.** `NaturalHeights` gives the natural surface and floor of any column from the seed and the column alone, before chunks exist. Callers want a square lattice of columns known at low cost, because asking the generator column by column is slow. To be designed from what Minecraft 26.4 offers: how to read many columns of a noise-based generator together; how the mod protects itself against a generator for which a grouped read differs from a single one; safe for many threads; a generator that is not noise-based, or a failure, falls back to single columns without filling the log. Also: what one generator column reads as.

**One column.** `getBaseColumn` returns a column of solid markers, fluids and air. The game's own `ChunkGenerator.getFirstFreeHeight` reads the two worldgen heightmaps from such a column as `topBlockY() + 1` (world surface) and `findTopSolidBlockY() + 1` (ocean floor). `NaturalHeights.Column` holds the blocks themselves, not the free space above them, so it is those two methods without the one added. A column with nothing in it gives the block under the world for both, as the two methods do: it reads as dry ground lower than anything real. The callers were gone through for that case: the rules that act on water do nothing for it, and the terrain pass and the village layout do not run in worlds without a floor at all.

**Many columns.** This is how the game reads one column (`NoiseBasedChunkGenerator.getBaseColumn`, from its bytecode): it makes a `DensityVolume` one column wide and as tall as the world, makes a `NoiseChunk` on it with no sampler fields (so no structures and no blending), and asks it for column 0, 0. And this is how it fills a chunk (`buildTerrain`): the same, with a volume of 16 by 16 columns. `NoiseChunk` has a public constructor, and a volume can have any size and any step between its columns. So a lattice of columns is read by making one volume that holds exactly those columns (`count` by `count`, `step` blocks apart) and one `NoiseChunk` on it, built from the same things the generator passes for a single column: the random state, the final density of the generator's settings, its aquifer settings, and its global fluid picker (reached through the accessor that was already in the tree). Each column is then prepared and read in turn; the noise chunk hands out one column object over and over, so each is read before the next is asked for.

**What can go wrong.** In the game itself the density of a block does not depend on which volume it is sampled in; that was measured (below). A mod could break that: by caching per volume, by interpolating from a volume's corners, or by a density function that looks at the volume. Nothing about a generator says so beforehand. So each world checks its own lattices against single columns (`terrain/LatticeTrust.java`):

- **At first, in full.** The first 4 lattices of every spacing are read a second time column by column, all of them, before anything of theirs is stored. A generator that depends on its volume everywhere is caught by the first. Four, not one, because over open sea two different densities still give the same surface, and four lattices are four different chunks. Every spacing separately, because only a spacing of one is a volume the game itself fills chunks from; a mod might handle that one right and a stepped one wrong.
- **Afterwards, now and then.** One lattice in 4 has one column read again. Which lattice, and which column of it, is drawn from the lattice's position (no counter is shared between threads), so over time every place in a lattice has its turn. This is for a generator that differs only in some places, a biome or a region of its own. There most lattices are wrong, and a handful of them is enough to hit one.
- **On a difference.** The world stops reading lattices for good. Everything remembered of its heights is dropped (the height table and the water and surface tiles kept beside it are swapped for empty ones as a whole), because any of it may have come from a lattice. One warning is logged, with the column and both readings. Chunks that were planned before that keep what they were planned with; nothing can be done about those, and the warning says so.
- **On an exception** from the grouped read: the same fall-back, with one warning per server run (`Groundwork.warnOnce`).
- A generator that is not noise-based has no volume to share and is read column by column from the start, with nothing logged: that is its normal state.

Threads: a lattice read builds its own volume and noise chunk and shares nothing. The trust is one flag and one small counter per spacing, both atomic. A lattice's values go into the memory that was current before the trust was last asked, so a lattice that finishes after another thread has withdrawn the trust writes into the memory that was thrown away, never into the new one.

**Measured: grouped equals single.** `/gwqa heightcheck` reads 81 chunks around a point both ways, as whole chunks and as 5 by 5 lattices four apart (the two shapes the mod uses), at four points per world, 91,044 columns per world:

| World (terrain settings) | Columns compared | Differing | A 16×16 lattice, ms | A column alone, ms | A 5×5 lattice four apart, ms | A column alone there, ms |
| --- | ---: | ---: | --- | --- | --- | --- |
| Overworld | 91,044 | 0 | 6.28 to 6.61 | 0.33 to 0.37 | 2.39 to 2.70 | 0.16 to 0.19 |
| Amplified | 91,044 | 0 | 5.98 to 6.63 | 0.33 to 0.38 | 2.49 to 2.61 | 0.17 to 0.20 |
| Large biomes | 91,044 | 0 | 5.89 to 7.56 | 0.34 to 0.48 | 2.54 to 2.89 | 0.17 to 0.29 |
| Caves | 91,044 | 0 | 1.75 to 2.09 | 0.08 to 0.09 | 0.71 to 0.80 | 0.03 |
| Nether | 91,044 | 0 | 1.25 to 1.46 | 0.06 to 0.07 | 0.49 to 0.54 | 0.02 |
| Floating islands | 91,044 | 0 | 1.98 to 2.94 | 0.20 to 0.25 | 0.64 to 0.87 | 0.12 to 0.15 |
| The End | 91,044 | 0 | 1.25 to 1.46 | 0.14 to 0.18 | 0.41 to 0.52 | 0.07 to 0.10 |

So in the Overworld a chunk read as a lattice costs about a fourteenth of its 256 columns read alone (6.4 ms against 90), and a 5 by 5 lattice about half of its 25 (2.6 ms against 4.4).

**Measured: what the checks cost.** The timer got a line of its own for the checks (`height_checks`, part of `heights`), and the survey of fifteen structures was run with both rules:

| Rule after the first lattices | `heights` at the end of the run | of which `height_checks` | Lattices |
| --- | --- | --- | ---: |
| one column of every lattice | 8,530 ms | 986 ms | 681 |
| one column of one lattice in four (five runs) | 8,377 to 9,569 ms | 604 to 813 ms | 678 to 681 |

The comparisons in full are 1,124 single columns (four lattices of 256 and four of 25), about half a second, and are paid once per world. A world that is first touched in the void check below shows it alone: 589 ms for its first 9 lattices. What is left for the later checks is about 0.4 s per 680 lattices when every lattice is checked and 0.05 to 0.25 s at one in four. One in four was taken: it is a hundredth or two of the time spent reading heights, and it still meets a generator that is wrong in one region within a few lattices there. A generator that is wrong in single scattered columns only would take long to find at either rate; none is known, and the cost of looking harder would be paid in every world for it.

**Names.** `prefetch(minX, minZ, count, step)` kept its name and signature. `compareBatchWithSingleColumns` is `tryLattice`, and returns a `LatticeTrial` (columns, how many differ, the time each way took, the first difference) where it returned text. New: `LatticeTrust` with `LATTICES_COMPARED_IN_FULL` (4) and `LATER_LATTICES_PER_CHECK` (4), `NaturalHeights.Memory`, `readAlone`, `readLattice`, `GenerationTimer.Part.HEIGHT_CHECKS`.

**Tested.** `LatticeTrustTest`, six cases on made-up terrain: the first four lattices of a spacing are read again in full and of the later ones about one in four in one column; another spacing starts over; a lattice wrong everywhere is caught at once, with the right column reported; a column of a stepped lattice is read again where it really lies; a lattice wrong in one column in sixteen is caught within a few hundred; every place in a lattice has its turn; trust is withdrawn once.

### Part 9: the outline noise

**The brief.** `OutlineNoise.at(x, z)`: a smooth value from 0 to 1 for every column, from the seed and the column alone, the same on every thread and in every chunk. `TerrainShape` uses it to end a slope up to three tenths sooner (`ROUGH_OUTLINE_SHARE`, by `terrain.outlineRoughness`), so that the outline of shaped ground is not an even ring. Feature sizes to be decided from the slopes it shapes; random numbers from the game's own mixing.

**The construction.** The world is strewn with points: every square of 8 by 8 columns holds one, somewhere in its middle, with a number of its own between 0 and 1. A column's value is the average of the points around it, each weighted by how near it is: (1 − d²/r²)² for a distance d up to the reach r, nothing beyond. The weight depends on the distance alone and the points do not stand in rows, which is what keeps the field from having a favourite direction; the weight and its slope both reach zero at r, so the field has no creases. An average of several numbers seldom comes near 0 or 1, so it is spread at the end: 0.23 and below is 0, 0.76 and above is 1, and a smooth step runs between.

One mixed number per square, `PositionMix.of(seed, squareX, squareZ)`, gives all three things, 21 bits each: where the point lies along x, where along z, and its number.

**The numbers.**

- **Points keep 0.35 of the side from each edge of their square, and reach 1.35 sides.** The nearest point of a square two squares away is then at least 1.35 sides off, so only the nine squares around a column ever count; and the column's own point is never further than 0.92 sides (the diagonal of what is left of the square), so some point always counts. The clearance was chosen by measurement: with 0.25 a column could lie far from every point, and the value changed by up to 0.46 from one column to the next there; with 0.30 by 0.38, with 0.35 by 0.33, with 0.40 by 0.28. From 0.35 on the points begin to stand in rows, and 0.33 is already no more than a slope whose outline runs at 45 degrees (0.33 × 0.3 × a fade of 16 is 1.6 blocks from one column to the next, at the one worst place in a million columns; the average is 0.2).
- **Squares of 8.** `OutlineFigures` (in the run folder) drew the outline of one building's slope for squares of 6, 8, 12, 16 and 24, for an ordinary fade (16), a wide one (20) and a village yard's (6): `outline_candidates.png`. With 6 the outline was nicked, several small dents to a side. With 12 it had three broad lobes; with 16 and 24 it was an even ring pushed to one side, and the short village fade did not change visibly at all from 12 on. With 8 a bulge is 18 to 19 columns wide (from one crossing of the middle value to the next), about the length of an ordinary slope, so the outline of a single building has four or five of them and a village yard's short slope still shows one.
- **Spread from 0.23 to 0.76.** These are the 5th and 95th percentiles of the plain average over a million columns (0.231 and 0.763). One column in twenty is then exactly 0 and one in twenty exactly 1, and the mean is 0.50.

**As built, over 1,024 by 1,024 columns:** mean 0.502; 5.0 % of columns at 0 and 5.2 % at 1; steepest change between neighbours 0.329; mean change per block 0.0446 along x, 0.0443 along z and 0.0444 along the diagonal; 18.6 columns between crossings of one half along x and 18.6 along the diagonal.

**Cost.** Nine mixed numbers and nine weights per column, asked once per column that lies in some fade. `plan` in the survey: 548 to 672 ms for 1,133 plans at the end of the run (five runs).

**Tested.** `OutlineNoiseTest`, six cases over four seeds: every value in 0 to 1 and both ends reached, mean near a half; neighbouring columns differ by less than 0.4, also across the origin and across square borders; the same column gives the same value from four threads walking in different orders; another seed gives another field and x and z are not interchangeable; the mean change per block along rows, columns and both diagonals is within a twentieth of their average; a bulge is 12 to 24 columns wide. The earlier case in `FadeCurveTest` still holds.

**What changes for players.** The outline of shaped ground differs from earlier versions in newly generated chunks. A structure that was half generated before the update can show a small seam in the outline of its slope. The reach of a slope is unchanged: the noise only ever shortens a fade.

### Part 10: what a village's paths are laid in

**The brief.** From the counted blocks of a village's street pieces, choose the few blocks its paths are laid in and with what weights; dirt paths when nothing was counted. Limits to be derived from a count over the vanilla street templates.

**The count.** `street_blocks.py` (in the run folder) reads the 167 street and street-end templates under the village folders of the server jar and counts them as `VillageLayout.roadSurface` does (no air, jigsaw blocks, fluids, replaceable plants or blocks with a snowy state), per kind of village, and then per village over the street pieces of the 100 villages listed in the second round:

| Village | Street pieces per village | Blocks and their share of one village's street blocks |
| --- | --- | --- |
| Desert | 11 to 93 | smooth sandstone 0.950 to 1.000; terracotta 0 to 0.050 |
| Plains | 36 to 147 | dirt path 1.000 |
| Savanna | 24 to 107 | dirt path 0.531 to 0.936; farmland 0.027 to 0.228; wheat 0.024 to 0.181; melon stem 0.003 to 0.044; dirt 0.002 to 0.020 |
| Snowy | 10 to 118 | dirt path 0.996 to 1.000; dirt 0 to 0.004 |
| Taiga | 11 to 88 | dirt path 0.978 to 0.998; dirt 0.002 to 0.022 |

The street ends of savanna, snowy and taiga villages are not in those kinds' own folders and the script did not find them, so they are missing from the last three rows; the desert's and the plains' are counted, and are road block only.

**What it shows.** Two kinds of block are in a street piece without being street. Savanna streets carry fields: farmland and crops are together up to 0.45 of what a savanna village's streets hold, and farmland alone up to 0.23, far too much for any share limit to keep out. And every kind has a few stray blocks, never more than a twentieth of a village's street blocks.

**The rule.**

- Only what one walks on is counted. Farmland is left out by name, and anything without a collision shape (crops, stems) by that. This is a rule, not a threshold, because of the savanna.
- A block has to make up at least an **eighth** of the counted blocks (`LEAST_STREET_SHARE`, 0.125): more than twice the largest stray share measured (0.050), and low enough that a street of four blocks in equal parts keeps all four.
- No limit of its own on how many blocks: the choice is a `GroundBlend`, which keeps four kinds at most, the limit the grounding pass has always had. `GroundBlend.Weights` is public now and does the counting; a second counter and its sorting are gone.
- The weights handed to the path pieces are each block's share of the blend's 256 rolls.
- Nothing counted: dirt path, weight 1.

In vanilla that gives dirt path alone in four kinds of village and smooth sandstone alone in the desert. A village from another mod whose streets are a real mix keeps the mix.

**Names.** `MAX_ROAD_BLOCKS` is gone and `MIN_ROAD_SHARE` is `LEAST_STREET_SHARE`.

**Not known.** Whether the removed code let farmland through was not looked at. If it did, savanna villages used to get field blocks in their paths and no longer do.

### Part 11: a template's floor in the world

**The brief.** `PieceTemplate.worldRectangles`: the rectangles of a template's ground row turned into world space, each as minimum x and z, maximum x and z.

**What was built.** A rectangle that is rotated or mirrored about an axis is still a rectangle, so two opposite corners are carried into the world with the method the piece already has (`toWorld`), and the game's `BoundingBox.fromCorners` puts them back in order.

### Restated

Small things written again in the mod's own way. Nothing they touch behaves differently, except where it says so.

| What | Was | Is |
| --- | --- | --- |
| Repeatable random numbers | Six places each mixed coordinates with constants of their own (`OutlineNoise`, `PathElement.blockAt`, `ShaftStyle.pick`, `EntrancePlanner.randomFor`, `Isle.corner`, `VillageLayout.worn`) | One class, `PositionMix`: the seed takes in one coordinate at a time and goes through the game's `RandomSupport.mixStafford13` after each. `PatchNoise` uses it too, with the same results as in the second round. Uses that have no world seed get one from the game's hash of a name (`RandomSupport.seedFromHashOf`, as `PositionMix.seedFor`). No number constants of the mod's own are left in any of it. **This changes the draws**: see below |
| `GroundBlend.pick` | Walked the kinds until the roll fell under one's end | The 256 rolls are dealt out among the kinds once, when the blend is made, and `pick` looks the roll up. The same roll picks the same block as before; `GroundBlendTest` has the boundaries |
| `PatchNoise.CELL` | | `SQUARE` |
| `BlockTraits.isSoil`, `isUncutRock`, `isOtherworldGround` | Three lists in code | One block tag, `groundwork:structure/carried_terrain`, with the same twelve entries, so a pack can add its world's ground. `/gwqa templates` gives the table of Part 2 again cell for cell |
| `NaturalBlocks.isTerrain` | A list in code | A block tag, `groundwork:entrance/tunnel_terrain`, with the same eighteen entries |
| Grouping a village's pieces (`VillageLayout.find`, `unite`) | A union-find over an array of parents | `Groups`: every piece has a group number, and joining two moves the first one's group over to the second's. The groups and their order are the same |
| `VillageLayout.touches` | Four comparisons | The game's `BoundingBox.intersects(minX, minZ, maxX, maxZ)` against the other box grown by one |
| The checksum of `/gwqa surface` (development only) | A hash with constants | `java.util.zip.CRC32`. Checksums from earlier runs do not compare with new ones |

**The draws that changed.** Which block a path column gets, which path edge columns are left as ground, the mix of blocks in an entrance's stair shaft, the shore outline of an entrance island, and which structures the `oneIn` draw gives an entrance to. All are still a pure function of the seed and the position (and for entrances the kind), the same on every thread and after a restart. They differ from 0.4.0 in new chunks only. No unit test or kept checksum held any of the old values, so none had to be changed.

**Floorless worlds.** The second round noted that the village layout still ran in worlds without a floor. `VillageLayout.apply` now asks `WorldFloor.isMissing` and leaves such a village as generated.

### Checks of the third round

Run on 2026-12-31 with the build of this round's commit, server only, seed 1234567.

- **Build and unit tests.** `./gradlew build qaJar --offline` passes with 278 tests and no failures: 258 from before, 6 for the lattice trust, 6 for the outline noise, 5 for `PositionMix`, 3 for the blend's rolls.
- **Grouped equals single:** the table in Part 8; 637,308 columns in seven worlds, none differing.
- **Templates.** `/gwqa templates` gives the same reading for all 1,520 templates as the second round's file, compared line by line.
- **Survey.** The same run as in the second round (`--survey set --count 1`, vanilla stack), five times with the final build; no error and no warning from Groundwork in any. The figures were the same in every run:

| Summed over 106 buildings (85 in villages) | Second round | Third round |
| --- | ---: | ---: |
| Floor cells over air | 0 | 0 |
| Ground left inside a box | 1,729 | 1,726 |
| Ground at the walls off the floor level | 683 | 675 |
| Made ground standing as a sheer face | 52 | 53 |
| Made ground left as bare stone | 47 | 50 |
| Water replaced | 4,300 | 4,300 |
| Natural cliff columns changed | 330 | 324 |
| Natural cliff columns buried | 123 | 119 |
| Buildings with a made step of 4 or more | 5 | 5 |
| Tallest face | 7 | 7 |

  The small movements are the new outline: a fade that ends a column sooner or later here and there. None is beyond what the first round found another seed to move.
- **Time.** The second round kept one timer line, written half a minute into its run: heights 4,764 ms for 5,589 reads. The lines at the same point of four of this round's runs: 5,602 ms for 5,648, 5,249 for 5,228, 5,763 for 5,550 and 5,327 for 5,225, of which 593 to 789 ms were the checks. So reading heights costs about what it did, plus the checks, which are mostly the half second at the start of a world. Runs of the same build differ by a tenth among themselves on this shared machine. Plans: 463 ms for 803 then, 132 to 262 ms for 736 to 795 now. Layout: 2,559 ms for 5 villages then, 2,952 ms for 5 now (the one run that had all five by that line).
- **Worlds without a floor.** Four villages were generated in the two floorless test dimensions: each was "kept as generated: this world has no floor", the layout timer stood at 4 ms for its 8 calls, and the plan counter did not move (16 before and after). The same village in the amplified dimension right afterwards was laid out (998 ms) and planned (208).
- **Pictures.** The survey's top views of the snowy, taiga and savanna villages, and three drawings of where the plan changes the ground and by how much (`outline_snowy.png`, `outline_taiga.png`, `outline_outpost.png`, made from `/gwqa shape`): the changed ground ends in rounded, uneven lobes, with no ring at an even distance from a building, no edge along the x or z axis and no single-column teeth. Paths in the savanna village are dirt path throughout.
- **Not checked.** No game client. No terrain mod: that a generator with volume-dependent density is caught rests on the unit tests of the trust and on reading the code, since no such generator was at hand and none was to be fetched. No third-party village with mixed street blocks. One seed.
- The test worlds were deleted afterwards. What the runs wrote is in `qa/runs/cleanroom3/` of the work tree (not committed).

## After the third round (2026-12-31)

A further likeness check named two small things, changed by hand:

- **The island outline** (`entrance/Isle`). The little island of the `island` ocean mode had a value noise of its own for its uneven shore, written while the earlier grounding code was still in the tree. It was removed, and the island now asks the terrain pass's `OutlineNoise` (third round) for the same number.
- **The tunnel terrain tag** (`groundwork:entrance/tunnel_terrain`). The list was restated by where a block is met on the way down: what covers the surface (the dirts, mud, the sands, gravel, clay, snow blocks, ice, packed ice), what lies under it in dry lands (the terracottas, sandstone, red sandstone), the rock itself and what is set in it (the Overworld's base stones, calcite, smooth basalt, dripstone, obsidian, magma), the ores, and what grows on rock (moss, glow lichen, sculk). Snow blocks, ice, packed ice and sculk are new in it: a stair under a frozen peak or into the deep dark passes through them like any other ground.

