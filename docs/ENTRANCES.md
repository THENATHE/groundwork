# Surface entrances

Groundwork gives underground structures a way in from the surface: a small building over a trial chamber or a mineshaft, and a castle over a stronghold, each with a stair down to the structure. This note describes how that works. The owner's decisions behind it are in the ideas folder (`minecraft ideas/groundwork-idea.md`, "Decisions made"); points marked **Default taken** were not decided and are listed again under Open questions.

Everything here runs on the logical server during world generation and uses vanilla blocks only, so players joining a server do not need the mod. Only chunks generated after installing get entrances.

## The parts

| Part | What it is | Where it comes from |
| --- | --- | --- |
| Entrance structure | A structure of its own (`groundwork:entrance/trial_chambers`, `groundwork:entrance/mineshaft`, `groundwork:entrance/stronghold`, all of type `groundwork:entrance`), created from the underground structure's start and stored in the same chunk | `data/groundwork/worldgen/structure/entrance/*.json` |
| Surface building | One template drawn from the structure's pool: three designs per kind, one of them a ruin | `data/groundwork/worldgen/template_pool/entrance/*.json` and `data/groundwork/structure/entrance/<kind>/*.nbt` |
| Well | A lined spiral stair, 5 by 5 outside, from the building's floor down to the level of the structure, ending in a small landing room | Built in code from the blocks named in the structure file (`shaft`) |
| Passage | A lined corridor, one block wide and three high, from the landing room to the structure | Built in code, same blocks |
| Join | The last few blocks, where the passage opens into the structure | Built in code when the chunk is decorated |
| Way on | Mineshafts only: the passage carried on through the first room's box to up to three tunnels beside it, each with a join of its own | Built in code; switched on per kind by `carries_on` in the structure file |
| Clearing | Takes away the trees that stand on the building's ground or within two blocks of its walls | Built in code when the chunk is decorated |
| Isle | `island` mode only: the little island the building stands on | Built in code when the chunk is decorated |

The entrance never changes the underground structure's own pieces, pools or settings. It is a second structure beside it.

## How an entrance finds its structure, whoever made it

After the game has created the structure starts of a chunk (`ChunkGenerator.createStructuresForSets`), Groundwork looks at each new start. A start gets an entrance when its structure matches one of the three kinds:

| Kind | Matches by default | Entrance |
| --- | --- | --- |
| Trial chambers | `#minecraft:on_buried_trial_chambers_maps` | `groundwork:entrance/trial_chambers` |
| Mineshafts | `#minecraft:mineshaft` | `groundwork:entrance/mineshaft` |
| Strongholds | `#minecraft:eye_of_ender_located` | `groundwork:entrance/stronghold` |

These are vanilla's own structure tags. A mod that replaces a trial chamber or a stronghold has to keep its structure in the tag for trial explorer maps and eyes of ender to work, so its structure is found without Groundwork knowing the mod. A structure that is in none of the tags can be given an entrance in the config (`entrances.<kind>.structures`, or an entry in `entrances.overrides`).

Nothing else about the structure is assumed. The entrance reads only the boxes of its pieces: the first piece is the starting room, in vanilla's piece-built structures (stronghold, mineshaft) and in jigsaw structures (trial chambers) alike, and that is the piece the entrance leads to.

## The stair

The well is a spiral round a one-block newel, three blocks square inside. Each side of the square is a stairs block and each corner a full block one step lower, so a turn goes down four blocks in eight steps, every second step is a flat corner to stand on, and three blocks are clear overhead all the way. The walls close it on every side, so there is nowhere to fall but onto the stair. One torch hangs in every turn and one every eight blocks of passage.

Checked in the surveys (figures in `docs/COMPATIBILITY.md`): a player's box moved down and up the middle of every stair against the real collision shapes never meets more than half a block of step and never has to jump or duck. What is known about it:

- **Depth.** Wells in the surveys were 27 to 151 deep, and two in five were over 100. The walk is two blocks of path per block of depth, so the deepest (304 blocks of path) takes a little over a minute at a walk and under a minute at a run. There are no separate rest landings: every corner of the stair already is one. **Open question** whether the deepest ones want something quicker, such as a water drop beside the stair or a spot nearer the structure's own depth.
- **The stair head.** The stair starts in a 3 by 3 opening in the building's floor. The designs rail it off except where the stair is entered, but someone who steps past the first stair drops three and a half blocks onto the turn below. That costs half a heart at most, and the stair is still under them.
- **A well through a room.** The search avoids it (see "How the surface spot is chosen"). Where no other spot exists, the stair goes through the room, and a block there that holds something is not broken, so a pot can stand on a step.
- **Later chunks.** A monster room or a cave decoration generated by a neighbouring chunk after the passage was built can still cut into the passage and take a torch with it. One did in the surveys; it left a darker stretch and a second way in.

## Where the way down meets the structure

- **Level.** The passage runs one block above the bottom of the first piece's box, where a room's floor usually is.
- **Side.** The passage arrives square on at one of the four sides of the first piece. Each side has an arrival point two blocks outside the middle of that side, kept inside the chunk that holds the middle of the side (the join chunk). Where that chunk holds fewer than six columns of the piece, the join would have nothing to work with, so the arrival point lies in the piece's first column of the next chunk instead and the passage runs straight through the sliver. Which side is used falls out of the site choice below.
- **The join.** The last part is decided when the join chunk is decorated, after the structure's own pieces have been placed there. Groundwork looks at the blocks inside the structure's piece boxes in that one chunk, from eight blocks below the first piece to eight above it, for places to stand (a solid block with two open blocks above it), groups them into connected floors, and picks a spot near the arrival point, preferring the passage's own level, the first piece, and a floor of forty cells or more. It then opens a corridor from the arrival point to that spot, with a ladder when the levels differ, never through a block that holds something (a chest, a spawner, a vault). When the piece boxes hold no place to stand in that chunk, the corridor is opened to the middle of the first piece all the same, except for a kind that carries on (below), where the way on does that.
- **Lining.** Outside the structure's boxes the join's corridor is lined like the passage. Inside them it is lined only where bare stone, earth, ore or a liquid lies against it, so no natural ground shows in it, and nothing the structure built is replaced: its bricks, its timber and its open rooms stay as they are.
- **Crossings.** Where the well or the passage cuts through another tunnel or room of the structure, its wall is left out wherever the structure left the block open, so the two join there as well. This is how most mineshaft entrances meet their mineshaft more than once. Blocks that hold something are never replaced.

The join is a heuristic, as the brief says. It can open into a wall niche or a corridor end, and it finds nothing where the structure itself was not built.

### Carrying on through a mineshaft's first room

The game leaves a mineshaft's first room out, chunk by chunk, wherever its box touches water or lava, and only the blocks can tell. A passage that stopped at that room would end at a wall. So for mineshafts (`"carries_on": true` in the entrance structure's file) the way is planned further, from the piece boxes alone:

- **Which tunnels.** The pieces whose boxes lie against the first piece's box are its neighbours. Up to three are taken, no two on the same side, those whose floor is nearest the passage's level first.
- **The way on.** From the arrival point a walk one block wide and three high runs in straight stretches through the first piece's box to the mouth of each: the first column of that tunnel outside the room. Each chunk opens only the blocks of the walk that are closed, mends the floor only where there is none, lines it only where stone, earth or a liquid lies against it, and hangs a torch on the stretches it had to dig. Through a room that was built it therefore changes nothing.
- **A join at each mouth.** Each mouth gets a join of its own, which looks for places to stand in that chunk's tunnels and climbs to them by a ladder when the tunnel's floor is higher than the room's, as mineshaft tunnels often are.
- **Nothing beside the room.** A mineshaft with no piece against its first room gets no entrance.

This cannot promise a way in: every tunnel at every mouth can be missing too, and nothing decided from the seed can know. It makes it unlikely. The measured figures are in `docs/COMPATIBILITY.md`.

Entrance structures generate in the `top_layer_modification` step, the last one. Every underground structure is placed by then, so the join reads finished rooms, and nothing that decorates caves (dripstone, moss, vines, springs) is placed afterwards inside the stair. The surface building is placed after the trees for the same reason, and that is also what lets Groundwork keep trees off it: in each chunk, a trunk that stands on the building's ground or within two blocks of its walls is taken away whole, with the leaves no other trunk is near, and so are leaves, vines and giant mushrooms in that margin or over the roof. The clearing is done just before the building is placed, so it also covers the porch, the yard and the open parts of a ruin, where a design has no block of its own and a trunk would otherwise be left standing in the door. An ice spike that reaches into that margin is taken away the same way, as far as a tree is followed (8 blocks), because one can stand right in the door. A tree or spike further off in a chunk generated later can still reach across; that is left.

## How the surface spot is chosen

The spot is chosen from the world seed and the structure's start alone, before any terrain exists. The search has two steps, because an exact ground height is costly to read (about a millisecond a column).

**The rough step.** For each of the four sides of the first piece, candidate well positions lie on a 4-block grid within 40 blocks, on that side of the arrival point, so the passage can run parallel to the side and then straight in. Each is judged on the generator's own rough surface level (`chunk_surface_level`, the level it uses to decide where the surface is before it builds a chunk), read once per 16-block grid point. A candidate is dropped when:

- the rough level under it is clearly under the sea (more than 12 blocks: the rough level comes in steps of eight);
- the well or the first stretch of passage would pass through the first piece itself;
- any part of the entrance would be more than 96 blocks from the start chunk, since a chunk only hears about structures that start within 8 chunks;
- the first piece is less than `minDepth` under it.

The rest are ordered by cost: the height difference of the rough ground under the building (heaviest), then the distance to the structure, a little for high ground, a penalty for low ground that may turn out to be water, a small one for arriving at a sliver side, and a large one for each other piece of the structure the way down would cut through, four times as large when it is the well that cuts through it. So entrances sit on the flattest ground nearby, do not climb peaks, and drill through a chamber only when there is no other way, which in the maze of a mineshaft is often. The well weighs more than the passage because a passage through a room is two doorways in its walls, while a well through one stands the stair among whatever is in the room, and a pot or a spawner there is left where it is.

**The exact step.** The cheapest candidates are then looked at with Groundwork's own height reader (the generator's terrain with no structures, the same the terrain shaping uses), in a grid from edge to edge of the building and its 2-block shore margin, the columns no more than 7 blocks apart: 16 for a small building, 25 for a castle, and five single ones first. A candidate is passed over when:

- any of those columns is naturally water, under the building or within 2 blocks of it;
- another surface structure could start nearby: Groundwork asks each structure set's placement whether it would try a chunk within 2 chunks of the building (5 chunks for sets holding a village). This uses only the seed, so it also sees structures in chunks that do not exist yet. It is cautious: a placement that would be turned down later for its biome still keeps the entrance away.
- the spot is another entrance's to build on. Two structures that get entrances can lie close together (a mineshaft beside a trial chamber is common), and each is decided when its own structure starts, before the other exists. The rarer kind goes first: a stronghold's castle, then a trial chambers' building, then a mineshaft's.
  - *A greater kind nearby.* Groundwork asks the placements where a structure of a greater kind could start within reach, builds that very structure's pieces from the seed with the game's own code (the pieces of a start depend on nothing else), and decides its entrance exactly as that start will decide it itself. The building found that way is kept clear, with 5 blocks between the walls. A greater kind pays no attention to lesser ones, so a mineshaft never costs a trial chamber or a stronghold its entrance.
  - *The same kind nearby.* The ground between the two possible starts is shared out from the seed: each keeps its building on its own side of the halfway point, back from it by half the distance the two buildings need (22 blocks between the centres of two small buildings, 50 between two castles). Both work that out alike, so their buildings stand at least a clearing apart without either knowing the other's choice. Starts that the `oneIn` draw leaves out claim nothing. This part is cautious: a start the game later turns down for its biome still keeps its half.
  - Working out a greater neighbour costs about as much as generating that structure's start once. The decision is remembered per world (`KnownDecisions`, the last 2048), together with those asked for through `SurfaceParts.planned`, until the config or the data packs are loaded again. What the `oneIn` draw leaves out is known from the seed, and its pieces are never made.

The first candidate whose ground differs by 5 blocks or less under the building is taken. When none of the six looked at is that even, the most even of them is taken. Up to 24 candidates that turn out wet are looked at besides.

The building is turned by a seeded choice of the four rotations, and its design is drawn from the pool with the pool's weights. The same seed and start always give the same design, rotation and spot.

### Water and oceans

When no dry candidate exists within 40 blocks, `entrances.ocean` decides:

| Value | What happens |
| --- | --- |
| `shift` (default) | The search widens on an 8-block grid up to `entrances.shiftDistance` (64, at most 80) for the nearest dry spot that passes the same checks; the passage is simply longer. When there is none, the structure gets no entrance |
| `skip` | The structure gets no entrance |
| `island` | The building is placed at the nearest candidate over open water (water whose way down misses the structure's other rooms before water that does not), on a little island of its own that stands one block out of the water. Around the building lies a strip of shore 3 to 6 blocks wide with an uneven outline, grass where it stands clear of the water line and sand at the edge (gravel where it is cold enough to snow). From there the ground steps down to the water line, goes on gently under the water for six blocks and then drops two blocks for every block out, so that deep water does not need a hill of fill; the island reaches at most 40 blocks down. Where the bed is higher already nothing is built, so an island near a coast runs into it. An island is only raised in open water; where there is none within 40 blocks (a coast too steep or too wet to build on), the search goes on as for `shift`, so this mode builds nothing only where `shift` would build nothing either. The island is the entrance's own work and no longer needs `terrain.waterFootings` |

The well and the passage are closed on every side by their own walls, and every block inside them is set, so water, lava and caves they pass through are shut out. This is the exception to "Groundwork leaves water alone" that the owner allowed for entrance shafts.

### Entrances that are not built

A structure also gets no entrance when its first piece is less than `entrances.minDepth` (12) blocks under the natural ground at the chosen spot: it is open to the surface already (most badlands mineshafts), and there is no room for a stair.

A mineshaft with nothing beside its first room gets none either (see "Carrying on" above).

A structure whose every spot is taken by other structures, or belongs to another entrance, gets none ("no free spot"). Buildings are kept apart, and with them the wells under them. It does not stop one entrance's passage from crossing another's deep underground; where that happens the two simply open into each other.

## On the ground

The surface building is an ordinary rigid template piece of a structure Groundwork classes as standing on land, so the existing passes treat it like any other building: the terrain pass gives it its level pad, margin and fade, foundations fill what is left under its floor, and grounding swaps its soil for the biome's. Its floor is set at the median natural ground under its footprint. The well and passage are terrain-following pieces as far as the shaping is concerned: nothing is shaped for them.

With `terrain.enabled` off the building stands on unshaped ground at the same height, and foundations still fill under it.

## Designs

Nine templates, all of vanilla blocks: for each kind two whole buildings and one ruin. Each ruin is one of the whole buildings taken down: the miners' hut with its chimney corner and a scrap of roof still up, the stair tower with one corner standing to the eaves, the castle with its gate arch and one tower whole and the keep a broken shell. Walls are cut to a planned height per column, their broken edges turned into stair, slab and wall stumps, the fallen stone and timber laid where it would have landed, and moss, vines and grass let in. The door, the way to the stair and the stair's opening are kept clear, and a lamp or lantern still burns by the stair. The limits are the owner's: a stronghold's castle is at most 30 by 30, the others at most 10 by 10. They are plain buildings: no loot, no spawners, nothing that guards the way down. A castle is lit unevenly, so mobs can spawn in its darker corners like anywhere else.

A template is replaceable by a data pack (same path) or with a structure block. Two jigsaw blocks tell Groundwork what it needs:

| Jigsaw name | Where | Meaning |
| --- | --- | --- |
| `groundwork:well` | In the floor, at the centre of a 3 by 3 opening with three clear blocks above it. Pointing down; its top side marks the side the stair is entered from | The well is built under this block. The 3 by 3 at floor level is overwritten by the stair's first turn |
| `groundwork:door` | The lower block of the doorway, pointing out of the building | Reported by the surface-part API as the way in |

Both are replaced by their `final_state` when the building is placed. A template without a `groundwork:well` jigsaw gets its well under its centre; one without a `groundwork:door` reports the middle of the side that is its south before turning.

The pool decides the share of each design. Add an element to a pool to add a design.

## Settings

In `config/groundwork.json`. A config written by 0.4.0 has no `entrances` section; it loads as before and the defaults below apply.

```json
"entrances": {
    "enabled": true,
    "ocean": "shift",
    "shiftDistance": 64,
    "minDepth": 12,
    "trialChambers": { "enabled": true, "oneIn": 1, "structures": ["#minecraft:on_buried_trial_chambers_maps"] },
    "mineshafts":    { "enabled": true, "oneIn": 3, "structures": ["#minecraft:mineshaft"] },
    "strongholds":   { "enabled": true, "oneIn": 1, "structures": ["#minecraft:eye_of_ender_located"] },
    "overrides": []
}
```

- `enabled` switches the whole feature off.
- `oneIn` says how many of a kind's structures get an entrance: 1 is every one, 3 is one in three, up to 10 for one in ten, and 0 is none. Which ones is decided per structure from the seed. Mineshafts are far more common than the other two, so their default is one in three. A config that still has the older `share` (a part from 0 to 1) keeps working: it is read as the nearest one-in-so-many, and `oneIn` goes first when both are there.
- `structures` lists what belongs to the kind, in the same pattern form as the rest of the config (`#tag`, `namespace:*`, an id).
- `overrides` settles single structures: `{ "structure": "mymod:vault", "entrance": "stronghold" }` gives a structure the castle, `"entrance": "none"` takes an entrance away, and `"oneIn"` and `"ocean"` may be set per entry. The most specific matching entry wins.

`/groundwork reload` applies changes to chunks generated afterwards.

## Determinism and threads

- Every decision (whether, where, which design, which rotation, the stair, the passage) is a function of the world seed, the config, the registries and the underground start's pieces. No generated block and no shared mutable state is read for it, so C2ME's worker threads always agree.
- The well and passage are pure geometry: each block is a function of its position, so neighbouring chunks agree whichever is generated first.
- Blocks are read in two places only, both inside the chunk being decorated, on that chunk's thread, after the structure's pieces in it are placed: the join, and the well and passage where they cross another piece of the structure (to leave an opening). Neither changes where anything is built.
- The index behind the surface-part API is written when a start is created. It is an output only: nothing in world generation reads it.

## Cost

- **Per structure start:** the site search reads the rough surface level at a few hundred grid points, exact heights for at most a few hundred columns, and asks each structure set's placement about a few chunks. It runs once per underground structure of a kind that gets entrances, on the worker thread that creates the start.
- **Per chunk:** placing well, passage and building is ordinary block writing. The join scans one chunk's share of the structure's boxes once.
- **Afterwards:** nothing ticks. The API answers from memory.

Measured figures are in `docs/COMPATIBILITY.md`.

## The surface-part API

Other mods can ask where the above-ground parts are and where their doors are, and since version 2 also where they will be, before any chunk exists. See [API.md](API.md).

## Open questions

Defaults taken where the brief left a choice. Each is built to the default and waits for the owner.

1. **Server-side only.** Built server-side only with vanilla blocks, like the rest of Groundwork.
2. **Names.** None: these are features of Groundwork.
3. **What the API reports.** Only the above-ground parts Groundwork adds.
4. **How many mineshafts.** Settled: `oneIn` per kind, mineshafts one in 3 by default, the others every one. The defaults are the main session's choice.
5. **One stair for all three.** Settled: the spiral stair for every kind, in its own blocks, "as long as it is easy to traverse"; see "The stair". Still open there: whether wells over 100 deep want something quicker than walking.
6. **Island size.** Settled: a little island, see "Water and oceans".
7. **Close neighbours.** Settled: the rarer kind goes first, see "How the surface spot is chosen".
