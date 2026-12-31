# Groundwork

Structures that sit naturally in the terrain. Groundwork shapes the ground around newly generated structures, fills the gaps under their floors and gives their soil the ground of the place they stand in. It works with vanilla and modded structures.

- **Natural slopes.** Every building stands on level ground of its own, with a small flat margin around it. From there the ground eases back into the terrain: a short slope where the ground is nearly level already, up to 16 blocks where it is not (20 for large foundations and big steps). The slopes vary with world-seeded noise, so they never look stamped. Hills in the way are cut back, and a building's own space is always cleared.
- **Villages on hillsides.** Villages are spread out a little around their centre (all buildings kept), each building group on the nearby spot that needs the least earthwork. The houses are levelled along the village's hill with their neighbours, so none is a cliff apart from the next, and the ground is built up under every house however deep the drop. Every house gets a small platform of its own, the ground between houses follows one smooth surface through all of them, and it meets the natural terrain along gentle banks. No house is walled in by the ground made for a higher neighbour, and none has a neighbour's ground hanging over it. The village's roads are replaced by paths laid between the doors, made of the same blocks the roads were (never farmland or crops). Buildings that are not joined end up at least three blocks apart, and a step between close neighbours is shared out over the ground between them. A village generated in the water comes ashore as a whole, and a single house generated in a lake or the sea is moved to the nearest dry spot. Buildings at the water's edge stay where they were generated, and ponds and wells built into houses keep their water.
- **Natural cliffs kept.** A sheer natural drop of 4 blocks or more (`terrain.cliffHeight`) ends a building's shaping, so cliffs over rivers and lakes stay as the terrain made them. Banks stop 4 blocks below the water's surface, so lakes keep their depth. A building left in the water stands on a small rise with a doorstep and a slope into the water. A village on an island too small for it moves buildings to land in sight or widens the island's shore (on a mainland shore no water is filled for this), and on steep hills close neighbours get a little more room.
- **Shores and cuts.** Ground raised for a building comes down to the water as a slope, one block per block, and does not end in a wall at the shore. A building on a bank above a lake or river gets a slope from its edge into the water; only the columns under that slope lose their water. Natural cliffs, boats, piers and buildings standing in open water are left as they are. Ground cut for a building gets the biome's own surface (grass, sand, snow) however deep the cut.
- **Foundations.** Air left under a floor by caves, ravine edges or dips is filled with the biome's ground. A floor over a ravine too deep to fill gets a short lip of ground from the side, not a pillar. Overhangs, balconies and the space under stilts stay open.
- **Grounding.** The grass, dirt, sand, gravel and paths a structure brings take on the ground beside it, read from the natural terrain around the structure: sand in deserts, red sand and terracotta in badlands, snow on peaks, and a mix in patches where the ground is a mix. A village that crosses from grass to sand changes with it. Plants that can no longer stand are removed, sand is never left floating, and the same world always gives the same result.
- **Water-aware.** Groundwork shapes air and ground and leaves natural water alone. Boats, rafts, driftwood, piers, stilted huts, swamp huts and water villages keep their water, and lakes, swamp pools and shores near structures are not filled in. Two exceptions, both switchable: a land building that ends up over water and cannot be moved ashore gets a solid base straight down to the bed under its own floor, however deep the water, and one standing in shallow water just off the shore gets a narrow strip of ground to the shore.
- **Settled on the seabed.** Ocean ruins and sunken ships rest on the sea floor rather than hovering over dips. Only the water trapped right under their own floor gets the local seabed blocks (sand, gravel, clay or mud). Everything around and inside them stays water.
- **Surface entrances.** Trial chambers and mineshafts get a small medieval building on the surface, and every stronghold a castle or gatehouse, each with a lit spiral stair and a lined passage down into the structure. The stair has half-block steps and can be walked both ways without jumping. There are three designs per kind, one of them a ruin; they are plain vanilla blocks with no loot and no guards. Structures are found by the game's own tags, so replacement trial chambers and strongholds from other mods get one too. A structure under water gets its entrance on the nearest land. Where the game leaves a mineshaft's first room out, the passage carries on to the tunnels behind it. Trees are kept off the building, and two structures close together never get their buildings in each other: the rarer structure's building goes first (stronghold, then trial chambers, then mineshaft) and the other is built clear of it. Ice spikes in the way of an entrance are removed whole. By default one mineshaft in three gets an entrance, and every trial chamber and stronghold. Everything is decided from the seed, so it is the same on every run.
- **Roads to the door.** With Milestones 0.3.0 or newer, generated roads lead to the surface entrances and meet villages at their paths.
- **For mod authors.** The surface-part API (version 2) says where entrances, village paths and shaped ground will be before any chunk exists. See `docs/API.md`.

The new ground comes from the terrain generator itself, so it gets the biome's normal surface, caves and ores. Only chunks generated after installing are changed. A structure half generated by an older version can show a small seam in the outline of its slopes.

Groundwork reads terrain heights in groups and keeps checking them against single reads. If another terrain mod makes the two disagree, it logs one warning and reads heights one column at a time in that world, which is slower and still correct.

## Installation

Put `groundwork-<version>.jar` in `mods/` together with Fabric API, for Minecraft 26.4 with Fabric Loader 0.20.1 or later, Fabric API 0.169.2 or later and Java 25. For Minecraft 26.3, use 0.2.2+26.3.

- **Singleplayer:** install it in your game like any mod.
- **Servers:** install it on the server. Players do not need it.

## Compatibility

These were tested together: vanilla, Tectonic (with Lithostitched), Vanilla Structure Update, C2ME, Lithium and Streams Reflowing. See [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) for versions and results. Groundwork declares StructBlend as incompatible, because both would shape the same ground.

## Settings

`config/groundwork.json` is created on first start. After the first start it is never rewritten, so your edits stay. Run `/groundwork reload` to apply changes to newly generated chunks; existing terrain never changes. A config from an older version keeps working: settings it does not have take their defaults, and `blendUndersides` and `waterFootingDepth`, which no longer do anything, are still accepted.

| Section | Key | Default | Meaning |
| --- | --- | --- | --- |
| terrain | `enabled` | true | Slopes, fills and cuts around structures |
| | `slopeRadius` / `wideSlopeRadius` | 16 / 20 | The longest a slope may be; the wide radius is for large solid foundations and big steps |
| | `outlineRoughness` | 1.0 | How uneven the outer edge of the shaped ground is: 0 gives a smooth, even edge, 1 lets slopes end up to 30% sooner in places. A config with the old name `slopeIrregularity` keeps its value |
| | `cutHills` | true | Cut terrain back where it rises above a structure's floor. A building's own space is cleared either way |
| | `maxFillHeight` | 24 | A building further above its natural ground than this is left as built (village houses: this or `maxUnderfillDepth`, whichever is more). Ground under a building is never cut short |
| | `maxUnderfillDepth` | 48 | How deep caves under a footprint are filled |
| | `villages` / `villageRadius` | true / 6 | Shape the ground in settlements; the shortest slope around a house |
| | `bigStep` | 8 | A drop of this many blocks at a building's edge is built down as supported ground and gets the wide slope |
| | `villageSpacing` | 1.3 | Spread village buildings apart by up to this factor and lay new paths (1.0 keeps villages as generated) |
| | `villageMaxLift` | 6 | The furthest a village house's floor may end above or below its own natural ground when the village is levelled, measured against the ground under the whole house |
| | `cliffHeight` | 4 | A sheer natural drop of this many blocks or more is a cliff and is left alone (0 to 16). 0 turns the rule off |
| | `waterFootings` | footprint | A base under a land building that stands over water: solid ground from the bed up, under its floor and one block around, however deep the water. `never` turns it off, and the shore join with it `never` also switches off the sloped banks at a shore |
| | `waterFootingDepth` | 8 | No longer used. It limited how deep the water under a base could be, and a base now always goes down to the bed. The key is still accepted, so existing configs load; 0 no longer switches bases off, use `waterFootings` `never` for that |
| | `shoreJoin` / `shoreJoinDistance` / `shoreJoinDepth` | fallback / 6 / 2 | A strip of ground from a building standing in shallow water to the shore, when the shore is this near and the water in between no deeper than this. `never` turns it off |
| foundations | `enabled` / `maxDepth` | true / 24 | Fill air gaps under floors up to this depth |
| | `sunkenStructures` | true | Settle ocean ruins and sunken ships onto the seabed |
| | `exclude` | ruined portals | Structures that never get foundations |
| grounding | `enabled` | true | Local ground for structure soil |
| | `walkways` | fit | What happens to path blocks: `leave`, `fit` (paths stay where a trodden path is at home, and become sandstone, packed mud or the ground itself elsewhere) or `always` |
| | `mixing` / `rareGroundCutoff` | patches / 0.0625 | `patches` lays a mix of the local ground in patches, `single` uses the commonest block only; a block needs this share of the ground to join the mix |
| | `removeStrandedPlants`, `firmFallingBlocks` | true | Remove plants that cannot stand; sand and gravel over a hole become their firm form |
| | `depthLimit` | -1 | Soil more than this far under the natural ground stays as built; -1 is no limit |
| structures | `exclude` | none | Structures Groundwork leaves completely alone |
| | `overrides` | none | Per-structure settings (below) |
| dimensions | `exclude` | none | Dimension ids to leave alone; worlds whose bottom layer is empty (the End, floating islands, sky dimensions) are skipped automatically |

Structure patterns can be `*`, `mymod:*`, `#mymod:some_tag` or `mymod:structure`. An override can set `terrain`, `foundations`, `grounding`, `cutHills`, `slopeRadius`, `baseOffset` (raise or lower the planned ground level), `slopeCurve` (0.5 to 2; higher hugs the structure) and `role`. The role can be `auto`, `land`, `village`, `floating`, `submerged` or `skip`. Structures in `#minecraft:village` are villages; an untagged structure from another mod is treated as one when at least three of its buildings stand free of every other building and at least one in five does, and `role` overrides this either way. Use `floating` for a modded dock or water village that Groundwork does not recognise.

```json
"structures": {
  "exclude": ["#mymod:sky_islands"],
  "overrides": {
    "mymod:harbour": { "role": "floating" },
    "mymod:*": { "slopeRadius": 12 }
  }
}
```

### Entrances

The `entrances` section is not written into a config made by an older version; the defaults below apply until you add it by hand.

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

- `ocean` says what happens to a structure under water: `shift` builds the entrance on the nearest land within `shiftDistance`, `skip` builds none, `island` raises a little island with a shore and a gentle bank, and falls back to `shift` where it cannot.
- `oneIn` says how many of a kind's structures get an entrance, decided per structure from the seed: 1 is every one, 3 is one in three, up to 10, and 0 is none. A `share` from an older config still loads.
- `structures` lists what belongs to a kind (`#tag`, `namespace:*` or an id), and `overrides` settles single structures.
- Each design is one structure file under `data/groundwork/structure/entrance/`, which a data pack can replace.

`/groundwork entrances` lists the entrances near you. Other mods can read where the buildings and their doors are through the surface-part API, described in `docs/API.md`.

`/groundwork info` (operators, or cheats in singleplayer) tells you what Groundwork decided about the structures where you stand, and why.

Other mods and data packs can set a structure's role without your config, through five structure tags: `#groundwork:role/village`, `role/land`, `role/floating`, `role/submerged` and `role/skip` (files `data/groundwork/tags/worldgen/structure/role/<role>.json`). They mean the same as `role` in an override. A role in your overrides wins over a tag, and `"role": "auto"` there sends a tagged structure back to the automatic checks. A structure in several role tags takes the first of skip, submerged, floating, village, land.

The grounding settings were renamed in 0.5.0. A config file with the earlier names (`pathMode`, `mixedPalettes`, `mixMinimumShare`, `clearUnsupportedPlants`, `gravitySupport`) still loads with every value kept.

Data packs can extend `groundwork:structure/carried_terrain` (the world's own ground a structure template may carry), `groundwork:entrance/tunnel_terrain` (what an entrance's stair may be dug through) and the block tags under `groundwork:grounding/`: `surface_soil` and `under_soil` (the soil a structure brings that may be changed), `walkways` (path blocks), `kept` (never touched) and `local_ground` (natural blocks a structure may be dressed in). The tags of earlier versions (`groundwork:soil`, `replaceable`, `paths`, `protected` and `learnable`) are gone, so a pack that added blocks to them must add them to the new ones.

## Credits

Groundwork's features come from three mods, and the idea for each is theirs:

- **TheFlareStar**, [StructBlend](https://www.curseforge.com/minecraft/mc-mods/structblend): blending the terrain around structures.
- **Vivideru**, [Structure Generation Improver (SGI: Foundations!)](https://www.curseforge.com/minecraft/mc-mods/structure-generation-improver-sgi-foundations): filling foundations and sloping the ground.
- **Hardek**, [StructureGrounding](https://www.curseforge.com/minecraft/mc-mods/structuregrounding): giving structure ground the biome's blocks.

Groundwork is its own implementation and contains none of their code or assets. Parts of earlier versions (the grounding, the reading of structure pieces and a few smaller tests) were found in a likeness check to follow two of these mods too closely, and were written again from scratch for 0.5.0; [docs/CLEANROOM-2026-12.md](docs/CLEANROOM-2026-12.md) is the record. The same credits appear in the mod's description, in Mod Menu's contributor list and at the top of `config/groundwork.json`. How it works: [docs/DESIGN.md](docs/DESIGN.md).

## Building

Run `./gradlew build` with JDK 25. The JAR is written to `build/libs/`.
