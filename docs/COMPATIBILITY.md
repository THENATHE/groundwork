# Groundwork compatibility and validation

The `qa/` scripts and `/gwqa` commands named in this file are the development test harness. The scripts are not part of this repository.

## Unreleased: the ironing pass (2026-12-30)

Every village type of both stacks was surveyed with the 0.4.0 build and with the build after the pass, same seeds: `qa/survey_all.py`, which asks the server for its tagged villages and surveys each with `/gwqa survey`. The survey now measures every building and the spacing of every pair of neighbours. Pictures are rendered views of both worlds from the same spots (`/gwqa view`) and screenshots from a real 26.4 client on Xvfb (`qa/run_client.py`, vanilla stack).

**Profile stack** (a private village structure pack, Vanilla Structure Update, Lithostitched, C2ME), 14 village types, 5 villages each: 70 villages, 1,567 buildings.

| | 0.4.0 | after |
| --- | --- | --- |
| Pairs of large pieces wall to wall, not joined by the pack | 373 | 23 |
| ... one block apart | 169 | 11 |
| ... two blocks apart | 150 | 8 |
| One standing over or inside another, not joined by the pack | 5 | 1 |
| Tallest step between two wall to wall | 81 | 10 |
| Buildings with a made step of 4 or more beside them | 196 | 94 |
| Floor cells with air under them | 459 | 168 |
| Water blocks replaced by bases | 118,378 | 48,886 |
| Buildings with ground left inside their box | 107 | 74 |
| Groups left where they were generated | 101 | 118 |

**Vanilla stack**, seed `20261230`, 5 village types, 4 villages each: 20 villages, 293 buildings.

| | 0.4.0 | after |
| --- | --- | --- |
| Pairs wall to wall, not joined | 47 | 8 |
| ... one block apart | 25 | 2 |
| ... two blocks apart | 22 | 2 |
| Buildings with a made step of 4 or more | 11 | 6 |
| Floor cells with air under them | 4 | 8 |
| Water blocks replaced by bases | 6,449 | 2,754 |

- **What is left close together:** on the vanilla stack all eight wall-to-wall pairs are a small decoration against the house it belongs to. On the profile stack they are groups left where they were generated, nearly all in villages on islands or shores too small for them, and pieces that are no buildings (cactus plots, wagons, wells beside the house they belong to).
- **Groups left where generated went up** because a group is now one building, not a clump of touching ones, so there are more groups to place.
- **Air under floors, vanilla:** the plains village at -1985, 1942 stands over a ravine wider than six cells; after the first round one house had 7 cells over it where it had 3 (2 after the second round, below). Wide ravines are still open.
- **A third of the profile villages** (26 of 86 generated) had their centre over water and came ashore as a whole.
- **Single structures** (vanilla stack: pyramids, igloos, outposts, portals, wrecks, ruins, swamp huts, trail ruins) measure the same as with 0.4.0, but for three ring samples around one ruined portal.
- **Run to run:** two fresh worlds of the same build and seed gave the same box and level for all 293 village buildings and the same planned shape column for column. One building's edge figures differed because the game placed mangrove trees differently and their roots counted as ground; the measure now leaves roots out. Fluid counts differ by a few dozen blocks, as they do without Groundwork.
- **In a game:** a 0.3.0 config with an override loaded and was not rewritten, `/groundwork info` reported the role from the config, and `/groundwork reload` applied an edited file to the next chunks.
- **Cost:** not measured cleanly; other test servers shared the machine throughout. Back to back on the vanilla stack a village layout took about 1.2 s with the new build and 1.6 s with 0.4.0, with natural heights 3.6 and 5.4 ms a batch in the same two runs, so the load differed by about as much as the result.
- **Errors:** none in any run, and no Groundwork warnings.
- **Not looked at:** the profile stack in a game client (rendered views only), worlds with Tectonic, and seeds other than these two.

### Second round: shores, banks and the lift limit

Surveyed again the same way after the second round, with fresh worlds for 0.4.0 and for the final build. The survey has two more measures. A **sheer cell** is a column of made ground that stands three or more blocks above the column beside it, counted by how much taller the face is than the natural one was; water counts at its surface. **Bare** is made ground topped with plain stone under the sky in a biome whose untouched ground nearby is not stony. A tree's crown is no longer counted as a floor with air under it, so the 0.4.0 figure for air under floors is lower than in the table above.

**Profile stack**, same seed, 70 villages, 1,567 buildings.

| | 0.4.0 | first round | final |
| --- | --- | --- | --- |
| Pairs wall to wall, one apart, two apart (not joined) | 373, 169, 150 | 23, 11, 8 | 23, 11, 8 |
| Sheer cells of made ground | 5,755 | not measured | 1,250 |
| ... of them at water | 3,730 | not measured | 159 |
| Buildings with a sheer face, tallest face | 439, 54 | not measured | 172, 38 |
| Buildings with a made step of 4 or more, of 6 or more | 196, 85 | 94, 48 | 93, 48 |
| Floor cells with air under them (crowns left out) | 335 | not measured | 49 |
| Buildings with ground left inside their box, blocks | 107, 7,840 | 74, 4,553 | 71, 3,664 |
| Buildings with ground over their box | 5 | 6 | 5 |
| Water blocks replaced | 118,378 | 48,886 | 49,001 |
| Buildings lifted or sunk more than 6, the most | 14, 22 | 18, 19 | 7, 19 |
| Bare cells | 4,105 | not measured | 4,165 |

**Vanilla stack**, same seed, 20 villages and 4 outposts, 299 buildings.

| | 0.4.0 | final |
| --- | --- | --- |
| Pairs wall to wall, one apart, two apart (not joined) | 48, 30, 25 | 9, 7, 5 |
| Sheer cells of made ground | 444 | 109 |
| ... of them at water | 352 | 29 |
| Buildings with a sheer face, tallest face | 36, 28 | 12, 23 |
| Buildings with a made step of 4 or more | 11 | 5 |
| Floor cells with air under them | 4 | 3 |
| Buildings with ground left inside their box | 23 | 14 |
| Water blocks replaced | 6,612 | 3,007 |
| Buildings lifted or sunk more than 6, the most | 2, 8 | 0, 6 |
| Bare cells | 201 | 294 |

- **The owner's test village**, its 26 village pieces: sheer cells 417 → 141, at water 141 → 15, tallest face 33 → 12, made steps of 4 or more beside 24 → 17 buildings, of 6 or more 19 → 6, ground blocks left in boxes 41 → 18, no floor cell over air or water and no ground over a box in either, none lifted more than 6 in either. Since 0.4.0 twenty of the 26 stand somewhere else, all from the first round's spacing (the village as a whole was not shifted): most by 4 to 20 blocks, a `house_3` by 62 up the hill, a `house_5` tower by 44 from the shore to the west slope, and two `house_1` by about 30. The pen, armorer, bonfire, fletcher, the `house_2` at the shore and the top library stand where they did. What is left: terraces between close neighbours on the steep hill (the fletcher, weaponsmith and two houses near the top have steps of 9 and 10), and the illager camp on the peak above, another structure, with faces of 13 where it is cut into the summit.
- **What the sheer faces at water were:** one rule. Ground raised for a building ran to the last dry column before a lake and ended there. The first version of the fix held made ground to one block per block from the shore within eight blocks of water, which left a new face along the line eight blocks out wherever a building asked for more; the plains village at 1925, -1785 showed it as a diagonal wall (119 sheer cells, now 6).
- **The steps of 4 or more that are left** (`qa/causes.py`): 63 of 93 are terraces, two buildings within 6 blocks whose floors are 4 or more apart, on slopes where the lift limit keeps them there. 11 are at water, 18 not sorted (the largest are pads built down into a ravine or sinkhole).
- **Ground inside boxes, by cause:** 38 are trees, fountains and other features with soil of their own, 16 have fewer than 10 blocks, 11 are pieces kept in their water by rule, 1 is a pack's tree piece with a 16-block base generated under the water line (2,950 blocks; ground is never dug below the water line), 5 not sorted. The houses sunk under the water line on a beach (five in the first round, up to 489 blocks each) are gone.
- **Lift over the limit, the 7 left:** 2 buildings of the island village, which stays where it was generated, 2 pieces of the tree with the buried base, 2 small pieces for which the layout sets no floor of their own (a tree and a hut of 28 floor cells), and 1 house that the layout counts at 6 and the survey at 7 (the layout reads the columns under the footprint, the survey those under the floor blocks).
- **Air under floors:** the vanilla house over the ravine at -1985, 1942 has 2 cells (0.4.0: 3, first round: 7). On the profile stack 17 of the 49 cells are one tannery of the island village.
- **Bare cells are not a usable measure on the profile stack:** the village pack's streets are granite and stone laid on the ground, and they are counted. In a column-by-column dump of a savanna house cut 6 blocks into a hill, every cut column outside the streets was grass. On vanilla the rise is the ravine village, where the ravine is carved through shaped columns.
- **Single structures** (vanilla stack): pyramids, igloos, wrecks, ocean ruins and swamp huts measure the same as with 0.4.0. Two of four pillager outposts stand at water; the banks beside their cages replace 1,091 and 1,475 more water blocks than the straight bases did, and their sheer cells went 38 → 18. One ruined portal's ring figures and one jungle pyramid's fluid count (31 → 24) differ.
- **Run to run:** two fresh vanilla worlds of the final build gave the same box, level and planned-shape measures for all 299 buildings. One desert house's edge reading, which is taken from the blocks in the world, differed in one column.
- **Cost:** height batches are the load-independent figure. Profile survey: 169,277 with 0.4.0, 188,105 final (11% more), for the same 86 layouts and about 15,000 planned chunks. A first version of the shore rule read the tiles around every raised column again in every chunk and took 233,039; the water of a tile is now read once per world. Timings were taken with other test servers on the machine: planning 2.8 ms a chunk with 0.4.0 and 2.4 and 3.5 ms in two runs of the finished code, a village layout 1.2 s against 1.7 and 2.2 s. The layout's share is from the first round (the wider search) and from reading the ground under each house exactly.
- **In a game client:** the profile stack was looked at in a real 26.4 client on a virtual display for the first time: the owner's village from four sides and three other villages, on the 0.4.0 world and the final one (`qa/run_client.py`; a client with Fabric API alone joins the profile server). The vanilla spots of the first round were photographed again.
- **Errors:** none from Groundwork in any run.
- **Not looked at:** worlds with Tectonic, seeds other than these two, walking through a village on foot, and lakes above sea level (the rule reads any natural water, but no surveyed village had one).

### Third round: cliffs, water and the last crowded villages

Surveyed again the same way with fresh worlds of the final build. The survey has one more measure. A **cliff column** is a column of untouched ground, more than 3 blocks outside a building's box and within 16 of it, that stands 4 or more blocks above or below the column beside it (water at its surface). It is **altered** when the finished ground there is not the natural ground, and **buried** when the altered column is the low one. The 0.4.0 and round-two worlds were measured again for it (`/gwqa pieces`, 160 blocks around each village, which takes in more buildings than the survey's own count).

**Profile stack**, same seed, 70 villages, 1,567 buildings.

| | 0.4.0 | second round | final |
| --- | --- | --- | --- |
| Cliff columns near buildings | 42,909 | 46,433 | 46,053 |
| ... altered | 26,509 (62%) | 27,800 (60%) | 19,585 (43%) |
| ... buried at the foot | 11,053 (26%) | 11,420 (25%) | 5,718 (12%) |
| Pairs wall to wall, one apart, two apart (not joined) | 373, 169, 150 | 23, 11, 8 | 16, 7, 5 |
| One standing over or inside another, not joined | 5 | 1 | 0 |
| Sheer cells of made ground | 5,755 | 1,250 | 1,547 |
| ... of them at water | 3,730 | 159 | 40 |
| Buildings with a sheer face, tallest face | 439, 54 | 172, 38 | 224, 17 |
| Buildings with a made step of 4 or more, of 6 or more | 196, 85 | 93, 48 | 129, 63 |
| Floor cells with air under them | 335 | 49 | 34 |
| Buildings with ground left inside their box, blocks | 107, 7,840 | 71, 3,664 | 70, 3,556 |
| Water blocks replaced | 118,378 | 49,001 | 37,235 |
| Buildings lifted or sunk more than 6, the most | 14, 22 | 7, 19 | 7, 19 |

**Vanilla stack**, same seed, 20 villages and 4 outposts, 299 buildings.

| | 0.4.0 | second round | final |
| --- | --- | --- | --- |
| Cliff columns near buildings | 3,674 | 3,637 | 3,637 |
| ... altered | 1,377 (37%) | 1,356 (37%) | 901 (25%) |
| ... buried at the foot | 620 (17%) | 595 (16%) | 281 (8%) |
| Pairs wall to wall, one apart, two apart (not joined) | 48, 30, 25 | 9, 7, 5 | 9, 7, 5 |
| Sheer cells of made ground | 444 | 109 | 66 |
| ... of them at water | 352 | 29 | 11 |
| Buildings with a sheer face, tallest face | 36, 28 | 12, 23 | 12, 26 |
| Buildings with a made step of 4 or more, of 6 or more | 11, 5 | 5, 4 | 7, 1 |
| Floor cells with air under them | 4 | 3 | 3 |
| Buildings with ground left inside their box | 23 | 14 | 14 |
| Water blocks replaced | 6,612 | 3,007 | 3,436 |
| Buildings lifted or sunk more than 6, the most | 2, 8 | 0, 6 | 0, 6 |

- **Made steps and sheer faces went up on the profile stack, and that is the cliff rule.** Where a pad reaches a kept cliff it now ends flush with it, and where a floor hangs over one it is built straight down, instead of a slope laid across the cliff. Of the 62 buildings that newly have a made step of 4 or more, 60 have cliff columns beside them. By cause (`qa/causes.py`): 56 terraces (63 before), 10 at water, 6 at a natural drop of 6 or more, 57 not sorted, nearly all of them pads at a cliff. The tallest face is a house built down 17 blocks into a pit on the west side of the owner's village; the 38 of the second round (a pad in a sinkhole) is gone.
- **Cliff columns still altered:** the measure counts every changed column within 16 blocks, so it includes the cuts and fills of buildings that stand on the cliff itself, the columns under a neighbour's pad, and steps the rule does not treat as cliffs (a step of 4 to 7 closer than 4 blocks to a box is graded as before).
- **The owner's test village**, its 26 village pieces, 0.4.0 → second round → final: cliff columns altered 1,466 → 1,299 → 972, buried 722 → 582 → 293; sheer cells at water 141 → 15 → 1; sheer cells 417 → 141 → 276 and made steps of 6 or more beside 19 → 6 → 12 buildings (pads ending at kept cliffs), tallest face 33 → 12 → 16; no floor over air and no ground over a box in any. The cliff under the tower at the river is sheer to the water again. Two groups that were left wall to wall where they were generated at the shore were set into the water instead: a house two blocks out (34 water blocks) and the animal pen 30 blocks along the shore on made ground (455 water blocks), which reads as a low stone and grass point in the lake. Three groups were given 23 blocks more room between them.
- **More room on steep ground did little:** 18 groups in 10 of the 86 profile layouts moved, 137 blocks in all (3 to 13 each), and no vanilla group did. Terraces among the steps of 4 or more went from 63 to 56. On a slope steeper than one in one no distance within reach lets two floors meet at a walkable grade, and a move is only taken when the spot is otherwise as good.
- **Other land in sight and wider shores:** 14 groups in 11 profile layouts went to land up to 64 blocks off, 19 groups in 9 layouts were set into the water at the shore. No vanilla layout used either. The island village at 700, -3140: 0.4.0 two pairs one over the other, 5 wall to wall, 5 one or two apart; second round 2, 1 and 1; final none closer than 3 blocks, with 5 groups on made shore (4,182 water blocks).
- **Buildings in the water:** the rise is small on purpose: a doorstep as wide as the building's margin, then two down per block to 4 below the surface and straight below that. Most buildings generated in open water have their floor at the water line, so their doorstep is level with it.
- **Run to run:** two fresh vanilla worlds of the final build gave the same values in every field for all 299 buildings.
- **Cost:** measured back to back with the second-round code on the owner's village and a plains village, both servers running at once on a shared machine: height batches 11,307 → 12,587 (11% more), planning 3.4 → 5.8 ms a chunk over 660 chunks, a village layout 2.9 → 4.3 s. The planning cost is the cliff check, which reads the natural surface along a line from each shaped column to its building. The survey totals are not comparable with the second round's because surface entrances were merged in between.
- **In a game client:** the owner's village from four sides, the plains, taiga and market spots, the island and the two lake villages on the final profile world.
- **Errors:** none from Groundwork in any run.
- **Not looked at:** a building in water deeper than 4 blocks was only checked in the unit tests, not picked out in a world, worlds with Tectonic, other seeds, walking the villages on foot.

## Unreleased: surface entrances (2026-12-30)

The entrances of `docs/ENTRANCES.md`, checked lightly: 164 unit tests (52 of them for the entrances), eight server surveys and one client on a private Xvfb display. Each survey generated the nearest 8 mineshafts, 6 trial chambers and 3 strongholds with `/gwqa entrances`, which reads the decision, generates the chunks, and then walks from the door like a player (one block up or down a step, ladders allowed, no jumping across gaps) and counts the cells it reaches inside the structure's piece boxes. "Reached" below means at least 12 such cells; for a mineshaft, cells on the passage Groundwork digs on through the first room are not counted. All runs but the last set mineshafts to `oneIn: 1`, so that every mineshaft is tried and the figures compare with the earlier rounds.

| Run | Stack | Seed | Mineshafts: built, reached | Trial chambers | Strongholds | Not built |
| --- | --- | --- | --- | --- | --- | --- |
| r3-v1 | vanilla | 1234567 | 8, 8 | 6, 6 | 3, 3 | none (4 moved to land) |
| r3-vB | vanilla | 987654321 | 8, 8 | 5, 5 | 2, 2 | 2 |
| r3-vC | vanilla | 42424242 | 6, 6 | 3, 3 | 3, 3 | 5 |
| r3-pA | profile | 1234567 | 8, 8 | 5, 5 | 3, 3 | 1 |
| r3-pB | profile | private | 6, 6 | 5, 5 | 3, 3 | 3 |
| r3-isl | vanilla, `ocean: island` | 1234567 | 8, 8 | 6, 6 | 3, 3 | none |
| r3-def | vanilla, default settings | 1234567 | 4, 4 | 6, 6 | 3, 3 | 4 mineshafts left out by `oneIn` |

- **Stacks:** vanilla is Fabric API only. Profile is the owner's play profile (a private village structure pack, Vanilla Structure Update 2.13, Lithostitched 2.0.8, C2ME 0.4.2-alpha.0.159, Fabric API). No errors and no Groundwork warnings in any run.
- **Over the five runs with every mineshaft tried:** 85 structures, 74 entrances built (62 near the structure, 12 moved to land), 11 not built because no free dry spot was in reach. All 74 were walked down into the structure: mineshafts 36 of 36, trial chambers 24 of 24, strongholds 14 of 14.
- **Against the second round** (71 built, 71 reached): three of the four entrances lost at crowded coasts are back, now that the rarer kind's building goes first and a lesser kind keeps clear of that building alone and no longer of half the ground: the trial chambers at chunk -86, 10 and the stronghold at -127, 10 of the profile's second seed, and the trial chambers at -100, 82 of seed 987654321. The fourth, the mineshaft at 3, -67 of seed 42424242, is still without one: it lies under open sea with five other mineshafts around it, and the dry ground in reach is on a neighbour's side of the halfway line. Mineshafts still share ground among themselves that way. No building stands in another's clearing in any run.
- **The stair, walked:** `/gwqa entrances` now also moves a player's box (0.6 wide, 1.8 high) a tenth of a block at a time down and up the middle of every stair against the real collision shapes. All 208 walks over the eight runs (each stair both ways) went through without a jump: the largest step up or down is half a block, nothing overhead is in the way, and the longest stair is 304 blocks of walking for a well 151 deep. Two stairs failed this walk at first, both where the only spot in reach put the well through a room of the trial chambers and a decorated pot stood on a step (Groundwork never breaks a block that holds something). A well through a room now counts four times as heavy as a passage through one, and the island search prefers water whose way down is clear, which moved both wells beside the rooms.
- **Light and drops:** the darkest block light along a walked route was 8 in every run but seed 1234567, where the passage of the trial chambers at chunk -83, 9 has a 5 at -1393, -37, 194. A monster room generated afterwards from a neighbouring chunk cut into the passage there and took a torch with it; the stair's own lighting is whole. Shafts were 27 to 151 blocks deep, passages 8 to 128 long; 30 of the 74 wells are more than 100 deep.
- **Ground:** the rim of the building's ground was level with the natural ground for most entrances (-1 to 3 blocks off). Outliers looked at: a pit head on a crag (seed 42424242, chunk -82, -81) has a sheer 19-block drop against its west wall, the natural cliff, which the terrain shaping as it stood in the second round had filled out to a ledge; a mineshaft ruin and two gatehouses stand 4 to 6 above a low spot at one corner, as in the second round.
- **Designs that turned up** (the five runs): pit head 19, winch house 13, mineshaft ruin 4; stairhead 13, trial ruin 10, pavilion 1; castle 4, gatehouse 5, stronghold ruin 5. The draw itself is even (checked over 30,000 chunk positions outside the game); the surveys of seed 1234567 share most of their structures.
- **Island mode** (same world as r3-v1): 3 entrances stand on little islands (2 mineshafts, 1 trial chambers) and 1 was moved to land, as `shift` does, because no island could be built there. The islands rise one block out of the water with 3 to 6 blocks of shore, and one of them runs into the land beside it.
- **Defaults:** with mineshafts at one in 3, 4 of the 8 nearest mineshafts of seed 1234567 got an entrance (a small sample; the draw is per structure).
- **Repeat run:** r3-vB was generated twice from scratch. All 17 decisions, designs, doors, wells and routes were the same, and so were light and rim readings; the count of cells walked differed for 8 of them by up to a quarter, from what the game does in the structure's own rooms and tunnels after the entrance is built.
- **The listing:** every built entrance was in `SurfaceParts` and `/groundwork entrances`, with the same door and design as a fresh decision.
- **Cost:** with `-Dgroundwork.timing=true`, the `entrances` part took 26 to 59 ms per structure start it had to decide, taken over a whole run (2,726 ms for 48 starts up to 4,190 ms for 71, with other programs running on the machine); in the second round it was 13 to 57. The difference is the look at greater kinds nearby, which builds a trial chambers' or a stronghold's pieces once per neighbour. With the defaults, where two mineshafts in three are left out before any of that, it was 23 ms (1,630 ms for 71 starts). Chunks without such a start cost nothing. Deciding again (the listing, the command) took 2 to 132 ms, 5 in the middle.
- **Client:** a 26.4 client joined on Xvfb (no Wayland entries in its environment) and photographed every design, a walk down for each design that turned up, the deepest stair on the way down and on the way up, and the islands. Contact sheets are in `qa/shots/entrances/`.
- **Mineshaft density:** the vanilla stack has roughly one mineshaft start per 250 chunks. With every one of them given an entrance there are many more pit heads than castles or stair heads, which is why the default is one in 3.

## Unreleased: the rewritten shaping (2026-12-13)

A light check, as agreed for local builds: the unit tests (80 at first, 100 by the end of the day), one generated village on the profile stack and one survey on the vanilla stack. No client screenshots, no matrix. "Stage 1" below is the build before the shaping was rewritten (ground floor as footprint, the layout seating whole buildings); both builds ran in the same session on the same seeds.

**Profile stack** (a private village structure pack, Vanilla Structure Update 2.13, Lithostitched 2.0.8, C2ME 0.4.2-alpha.0.159, Fabric API 0.169.3), the village at -907, 325, `/gwqa pieces` over 32 buildings:

| Measure, all buildings together | 0.3.0 | Stage 1 | Rewritten shaping |
| --- | --- | --- | --- |
| Natural ground left inside a building's box | 2,905 blocks | 551 | 70 |
| Ground hanging over a box with air under it | 220 | 18 | 4 |
| Ground-floor cells with air under them | 396 | 9 | 3 |
| Natural water blocks replaced | 616 | 612 | 0 |

- **What is left inside boxes:** 29 blocks in the fletcher and 28 in three camp tents, where a pillager camp from another pack generated at the foot of the cliff the fletcher is built out over. Both structures' boxes are respected, so the camp sits in notches of the fletcher's ground. The other 13 blocks are single blocks in three buildings. The 4 blocks of hanging ground are over one of those tents.
- **Air under floors:** two cells of one library overhang a ravine a carver cut after the terrain was made (34 deep), and one cell of a tent in the camp above. (The 0.3.0 and stage 1 columns still counted window boxes and other fittings as ground floor: 4,860 cells against 4,258 now.)
- **Water:** nothing was replaced, because the only building in the water, the tower of issue 3, stands in water 2 to 16 deep and counts as meant for water. The tower has since been moved ashore by the layout (see below). No building in this village met the conditions for footings or a shore join; both are covered by unit tests and by one pillager outpost on the vanilla stack (three of its small pieces got footings, one of them a join of one column).
- **Errors:** none, and no Groundwork warnings.

**Vanilla stack** (Fabric API only), seed 1234567, three of each structure, Groundwork on in both columns:

| Structure | Floating floor cells, stage 1 → now | Over water | Cliffs | Buried | Fluid blocks around them |
| --- | --- | --- | --- | --- | --- |
| Plains village | 0% → 0% | 1.5% → 5.4% | 0.8% → 1.5% | 0% → 0.7% | 294,790 → 299,276 |
| Pillager outpost | 6.6% → 6.6% | 0% → 14.2% | 0% → 0% | 0% → 0% | 49,167 → 51,229 |
| Shipwreck | 0% → 0% | 0% → 0% | unchanged | unchanged | 37,556 → 37,601 |
| Ocean ruin (cold) | 0% → 0% | 0% → 0% | unchanged | unchanged | 23,566 → 23,580 |
| Swamp hut | 0% | 0% | 0% | 0% | 6,665 → 6,665 |
| Jungle pyramid, igloo | unchanged | unchanged | unchanged | unchanged | unchanged |

- **Over water went up, on purpose.** One plains village has two houses generated in sea 15 deep, and one outpost has tents and cages in water 9 deep. Stage 1 and 0.3.0 put ground under them, replacing the water. They now count as meant for water and keep all of it, which is why there are more fluid blocks and more floor cells over water. The village's cliff and buried figures rise for the same two houses.
- **Water structures keep their water:** no structure in the table has fewer fluid blocks than before. The swamp huts are unchanged block for block.
- **Sunken wrecks:** the wreck on the sea floor is settled with its mound; the wreck on a shoal with its masts above the water is left alone.

**Village buildings moved ashore** (later the same day; unit tests now 85, one run of each stack again, compared with the figures above):

- **Profile stack:** the issue 3 tower was moved 14 blocks east and 18 north, from the lake (57 of 57 ground-floor cells over water) to a stone shelf on the shore at -899..-887, 343..349. Its level went from 62 to 67 on natural ground at 69, and it has no cell over water or air. No spot with two dry blocks all round exists within 48 blocks; the spot taken is dry under the whole ground floor. No other building moved, and every other figure in the first table is unchanged: 70 blocks left inside boxes, 4 hanging, 3 cells over air, 0 water blocks replaced.
- **Vanilla stack:** plains villages over water 5.4% → 1.5%, floating 0%, cliffs 1.5% and buried 0.7% as before. The village astride a river had its centre group (the meeting point and two houses) in water 15 deep; the group was moved 18 east and 22 south onto the bank. The 34 cells still counted over water are the weaponsmith's own lava pool. The cliff and buried counts of that village did not go back to the stage 1 figures (13 and 5 ring samples against 7 and 0): the bank the group now stands on slopes. Every other structure in the table is unchanged.
- **Cost:** the layout of the test village took 1,238 ms before and 1,272 ms after in the same session (a second run with the change took 1,651 ms, so the difference is within the spread between runs); the five villages of the vanilla run took 5,113 ms in the run above and 4,411 ms now.
- **Errors:** none in either run.

**A base down to the bed, and a plug over a ravine** (later again the same day; unit tests now 100, one run of each stack, compared with the figures above):

- **Profile stack, the test village:** the library's two floor cells over the ravine at -884, 298..299 now stand on a plug 3 blocks thick (y 96 to 98) that joins the ground to the west; the ravine is open under it. Cells over air went from 3 to 1 (the tent of the camp above, 5 deep, which has ground under it and is not the plug's case). Everything else is as before: 70 blocks left inside boxes, 4 hanging, 0 cells over water, 0 water blocks replaced. The planned shapes of all 58 logged pieces are identical to the run above; nine columns differ in the height map, all of them trees.
- **Vanilla stack:** pillager outposts over water 14.2% → 0%, floating 6.6% as before. The outpost in the lake at -2855, -1783 has six pieces over water (three cages, two log piles, one cage half on the shore), and each now stands on a base of its ground floor and one block around it. Natural water replaced, per piece: 516, 524 and 496 blocks for the three pieces in water 9 deep, 91 and 87 for two at the shore, 7 and 1 for two with one wet column beside them; 1,722 in all. Plains villages are unchanged (floating 0%, over water 1.5%, cliffs 1.5%, buried 0.7%), and so are the igloos and jungle pyramids.
- **Carved bases:** on the first run those bases ended 8 blocks down with water under them. An underwater canyon is carved after the terrain is shaped and had taken the bed, 6 blocks deeper, from under them. The foundations pass now closes a base column down to what the carver left; the second run shows whole columns to the canyon floor (y 49 to 62 under the cage at -2835, -1801). Of the 1,722 blocks above, 242 are this mending.
- **Water structures:** fluid blocks around swamp huts 6,665, shipwrecks 37,601 and ocean ruins 23,580, each the same as before. Around the three plains villages 300,447 against 300,444: three more water blocks in a cave at y 29 to 31 under the river village, none fewer anywhere.
- **Swamp huts on the profile stack:** Vanilla Structure Update's hut is one solid-floored piece and a land building by every test. One survey of four huts (seed 1234567) showed that the build before this one already put ground under a hut in a shallow pool, and that without a depth limit a second hut, in deeper water, lost 2,012 water blocks. `minecraft:swamp_hut` is now kept out of footings by name. With that, the hut in deep water is unchanged (14,221 fluid blocks, 175 floor cells over water), the one in the shallow pool has its water back (6,013 → 6,171, 37 cells over water), and the two on land are as before.
- **Cost:** not comparable this time. A game client was running on the machine during these runs and every part of the timer, the untouched village layout included, came out one and a half to three times slower than in the runs above. The foundations pass, which holds the plug and the mending, took 37 ms over the village run against 33 to 37 ms before.
- **Errors:** none in any run.
- **Which build ran:** the village and the swamp huts ran on the final build. The vanilla survey ran on the build just before the swamp hut rule was added; the vanilla swamp hut has no template and is not shaped by either.

**Cost**, from the built-in timer (`-Dgroundwork.timing=true`), whole run, stage 1 → now. Natural heights are read inside the other parts, so they are not added on top.

| Run | Natural heights | Structure profiles | Chunk plans | Village layout |
| --- | --- | --- | --- | --- |
| Profile stack village | 3.6 s → 4.4 s | 0.04 s → 2.0 s | 2.7 s → 0.7 s | 0.5 s → 1.9 s |
| Vanilla stack survey (21 structures, 5 villages laid out) | 12.4 s → 10.4 s | 0.2 s → 4.1 s | 10.6 s → 1.5 s | 1.6 s → 5.1 s |

The work has moved from the chunks to the structure: a structure's buildings, sites and fades are worked out once, with every column around its buildings read exactly, and chunk plans are then cheap. Profiles, plans and layout together took 3.2 s before and 4.6 s now for the test village, and 12.4 s before and 10.7 s now for the vanilla survey. The height table was enlarged four times (to 262,144 columns) and heights are now read in chunk-sized tiles; with the old table a large village pushed its own columns out and they were read again and again.

**Not run:** the full stack (Tectonic and the others have no 26.4 builds here), client screenshots, other village types on the profile stack.

## 0.3.0+26.4 (2026-12-08)

The 26.4 port was checked on the vanilla stack only (Fabric API 0.169.2+26.4), seed 1234567, with Groundwork off and on, three of each structure below. The same survey was run with the 0.2.2 release JAR on 26.3 from a checkout of its commit, so the two columns compare the versions, not two different worlds.

| Structure | Floating floor cells, off → on (26.3 / 26.4) | Over water | Cliffs | Buried |
| --- | --- | --- | --- | --- |
| Plains village | 0.5% → 0% / 0.5% → 0% | 0.2% → 1.7% / 0.2% → 1.7% | 3.0% → 0.9% / 3.0% → 0.9% | 3.0% → 0.3% / 3.0% → 0.3% |
| Pillager outpost | 12.1% → 6.6% / 12.2% → 6.6% | 0% / 0% | 0% / 0% | 0% / 0% |
| Desert pyramid | 0% (skipped, buries itself) | 0% | 0% | 0% |
| Shipwreck | 0% / 0% | 85.7% → 0% / 85.7% → 0% | 100% / 100% | 100% / 100% |

- **Errors:** none, and no Groundwork warnings, in either 26.4 run.
- **Heights:** batched and single-column natural heights agreed at every column checked (`/gwqa heightcheck`: 81 grids of 25 columns and one full chunk of 256).
- **Fluid blocks** around the surveyed structures differ by a few dozen between 26.3 and 26.4 in the off runs too, so that is vanilla's terrain, not Groundwork.
- **Cost:** natural heights and planning took about the same time as 0.2.2 (heights about 2.3 ms per batch on 26.4, 3.3 ms on 26.3; plans about 7 and 9 ms).
- **Not run on 26.4:** the full and profile stacks, whose mods have no 26.4 builds here, and client screenshots.

## 0.2.1+26.3 (2026-11-17)

0.2.1 was checked against the same Groundwork-off baselines (seed 1234567) on the vanilla and full stacks, with the release JAR (SHA-256 `16fe5b36…`). 0.2.0's release JAR was surveyed again alongside it, so all three columns below come from the same survey.

- **Errors:** none on either stack, and no Groundwork warnings.
- **Pairing:** spread villages move their measured centre a little, so `qa/compare.py` now pairs each village with the baseline village within 48 blocks, and only paired villages count. The 0.2.0 tables further down counted every village surveyed, paired or not; their taiga cliff figure (5.8%) came mostly from one extra village the baseline never surveyed. Paired, 0.2.0 taiga was 4.6%.
- **Everything else** is surveyed at identical spots and is unchanged from 0.2.0 (jungle pyramid cliffs 32.1% → 6.1%, desert pyramid 12.6% → 1.5%, pillager outpost 5.0% → 0%, sunken wrecks and ruins at 0% over water).
- **The user's hillside village** (the owner's play profile), ground columns in the village area: steps of 6 or more blocks between neighbouring columns 183 off, 78 with 0.2.0, 75 with 0.2.1; steps of 3 or more 332, 350, 346; exposed stone on top 30, 90, 128 columns.
- **Cost:** laying out a village now tries about 20 spots per group and took about 560 ms per village on the full stack (240 ms in 0.2.0), once per village, off the main thread with C2ME.

### Villages, full stack, paired (off → 0.2.0 → 0.2.1)

| Village | n | Floating floor cells | Deepest gap | Cliffs beside houses | Buried beside houses |
| --- | --- | --- | --- | --- | --- |
| Plains | 5 | 2.9% → 0.2% → 0.1% | 9 → 11 → 11 | 7.1% → 4.9% → 3.3% | 5.1% → 4.0% → 2.4% |
| Desert | 5 | 1.0% → 0% → 0% | 8 → 0 → 0 | 1.7% → 4.2% → 3.2% | 1.5% → 0.3% → 0.3% |
| Savanna | 4 | 2.5% → 1.3% → 1.2% | 32 → 32 → 5 | 8.9% → 4.2% → 4.2% | 6.0% → 2.5% → 2.2% |
| Snowy | 5 | 0.1% → 0.1% → 0% | 5 → 12 → 11 | 6.1% → 2.2% → 1.4% | 5.8% → 2.2% → 0.5% |
| Taiga | 5 | 0.3% → 0.3% → 0% | 4 → 17 → 0 | 4.4% → 4.6% → 2.1% | 3.5% → 2.6% → 3.4% |

### Villages, vanilla stack, paired (off → 0.2.0 → 0.2.1)

| Village | n | Floating floor cells | Deepest gap | Cliffs beside houses | Buried beside houses |
| --- | --- | --- | --- | --- | --- |
| Plains | 5 | 0.6% → 0% → 0% | 2 → 0 → 1 | 3.7% → 0.9% → 1.2% | 3.7% → 1.3% → 0.9% |
| Desert | 5 | 1.2% → 0% → 0% | 7 → 0 → 0 | 7.0% → 0.1% → 0.1% | 7.0% → 0.3% → 0.2% |
| Savanna | 5 | 3.9% → 0.2% → 0.2% | 4 → 3 → 3 | 0.8% → 1.0% → 0.9% | 0.8% → 1.0% → 0.9% |
| Snowy | 5 | 0.2% → 0% → 0% | 2 → 0 → 0 | 5.1% → 0% → 0.2% | 5.1% → 0.3% → 0.3% |
| Taiga | 5 | 0.3% → 0.1% → 0.1% | 2 → 1 → 3 | 0.6% → 2.1% → 1.7% | 0.6% → 2.1% → 2.2% |

Known edge cases:

- **Taiga village on a rock spire** (-5386, 870): cliffs beside houses 26 → 7 samples and no gaps (0.2.0 left a 17-block drop), but houses on the lower part of the plateau are lifted to the rest and the ones on top are set into the rock, so more wall samples have ground above them (9 → 41).
- **Lakeside taiga village** (-3758, 6533, not in the baseline survey): its buildings by the water keep their generated heights, and 46 floor cells over the shore have gaps up to 9 blocks, as in 0.2.0.
- **Plains:** an upper floor reaching 10 blocks out over the ground (-1348, -1424) and one house corner over a lake edge (1280, 2372) are the deepest gaps.
- **Caves:** the ground under a cut is kept solid against terrain caves, but carver caves are cut after the terrain and can still open beside a house cut into a hill.

## 0.2.0+26.3 (2026-11-17)

0.2.0 was checked the same way as 0.1.x (below), against the same Groundwork-off baselines (seed 1234567), with the release JAR (SHA-256 `9f09fc0e…`). The full stack now uses C2ME 0.4.2-alpha.0.119, the build in the owner's play profile. A third stack, the worldgen mods of that profile (Tectonic, Lithostitched, Vanilla Structure Update, C2ME, Lithium and Geophilic), regenerated the hillside village from that profile's world for the before/after pictures.

- **Errors:** none on any stack, and no Groundwork warnings.
- **Players without the mod:** a 26.3 client with only Fabric API (no Groundwork) joined a 0.2.0 server, walked the spread village and disconnected normally. The new `groundwork:path` element is not synced to clients.
- **Village layouts:** villages are spread and re-pathed, so their buildings are not in the same places in both worlds. The village numbers below are totals over every village surveyed (6 per type with Groundwork, 5 in the baselines), not pairs.
- **Everything else** is surveyed at identical spots, and matches or improves on 0.1.1: VSU jungle pyramid cliffs 32.1% → 6.8% and desert pyramid cliffs 12.6% → 1.5% (full stack), pillager outpost cliffs 5.0% → 0% (it is now shaped as a settlement), sunken wrecks and ocean ruins at 0% of floor cells over water, beached wrecks afloat untouched.
- **Cost:** laying out a village (spreading, heights near water read column by column, paths) took about 240 ms per village on the full stack, once per village. Groundwork's per-chunk cost is otherwise unchanged.

### Villages, full stack (off → 0.1.1 → 0.2.0)

| Village | Floating floor cells | Cliffs beside houses | Buried beside houses |
| --- | --- | --- | --- |
| Plains | 2.9% → 0.2% → 0.2% | 7.1% → 7.1% → 4.4% | 5.1% → 5.1% → 3.6% |
| Desert | 1.0% → 0% → 0% | 1.7% → 1.8% → 3.1% | 1.5% → 1.5% → 0.2% |
| Savanna | 2.2% → 1.3% → 1.3% | 9.9% → 9.0% → 5.6% | 6.2% → 6.3% → 3.7% |
| Snowy | 0.1% → 0% → 0.5% | 6.1% → 6.0% → 1.9% | 5.8% → 5.8% → 1.8% |
| Taiga | 0.3% → 0% → 0.7% | 4.4% → 4.0% → 5.8% | 3.5% → 3.7% → 3.9% |

### Villages, vanilla stack (off → 0.1.1 → 0.2.0)

| Village | Floating floor cells | Cliffs beside houses | Buried beside houses |
| --- | --- | --- | --- |
| Plains | 0.6% → 0% → 0% | 3.7% → 1.6% → 0.7% | 3.7% → 1.6% → 1.0% |
| Desert | 1.2% → 0.9% → 0% | 7.0% → 7.0% → 0.1% | 7.0% → 7.0% → 0.3% |
| Savanna | 3.9% → 0.5% → 0.2% | 0.8% → 0.4% → 0.9% | 0.8% → 0.4% → 1.0% |
| Snowy | 0.2% → 0% → 0% | 5.1% → 5.1% → 0% | 5.1% → 5.1% → 0.3% |
| Taiga | 0.3% → 0.2% → 0.1% | 0.6% → 0.6% → 2.0% | 0.6% → 0.6% → 2.0% |

Known edge cases: on steep Tectonic ground a few spread taiga and snowy houses end up with a deck or corner over a deep drop (deepest gaps 17 and 12 blocks), and spread houses next to water put a little more of their floor over water (taiga 3.4% vs 2.1% on vanilla). Village roads were turned into grass by 0.1.x grounding; 0.2.0 keeps them (and the new paths) in the road blocks.

## 0.1.x

Groundwork 0.1.0+26.3 and 0.1.1+26.3 were validated on 2026-11-14 and 2026-11-15 with local Fabric 26.3 servers. Each stack was generated twice from the same seed (1234567), once with Groundwork's passes off and once with them on. The QA helper (`src/qa`, never released) surveyed the same structures in both worlds.

## Stacks

| Stack | Mods |
| --- | --- |
| Vanilla | Groundwork, Fabric API 0.166.0+26.3 (Fabric Loader 0.19.5, Java 25) |
| Full | Vanilla plus Tectonic 3.0.32, Lithostitched 2.0.6, Vanilla Structure Update V2.12, C2ME 0.4.2-alpha.0.116, Lithium 0.26.3 and Streams Reflowing 2.17.4 |
| Full without streams | Full minus Streams Reflowing (used to separate Streams Reflowing's own water from Groundwork's) |

All of them load, generate and shut down cleanly, with no errors and no Groundwork warnings. The only warnings come from C2ME's optional ScalableLux/Starlight hooks and are present without Groundwork too.

## What was measured

- **Floating:** contact cells (floor blocks a structure placed on its ground layer) with air under them, and the deepest such gap.
- **Over water:** contact cells with water under them.
- **Cliff / buried:** ground two blocks outside each grounded piece that is 4 or more blocks off the piece's ground level, or 3 or more above it.
- **Fluid blocks:** every water and lava block in a fixed region around the structure, from 64 below sea level to 32 above. The region is the same in both runs.
- **Generation time:** a 17×17 chunk area generated at a fixed spot.

## Results (5 of each structure, Groundwork off → on, release build)

### Full stack

| Structure | Floating floor cells | Deepest gap | Cliffs beside it | Buried beside it |
| --- | --- | --- | --- | --- |
| Desert pyramid (VSU jigsaw) | 2.4% → 1.6% | 11 → 11 | 12.6% → 1.9% | 12.6% → 2.0% |
| Jungle pyramid (VSU jigsaw) | 0 → 0 | — | 32.1% → 6.4% | 23.2% → 4.6% |
| Plains village | 2.9% → 0.2% | 9 → 9 | 7.1% → 7.1% | — |
| Desert village | 1.0% → 0% | 8 → 0 | — | — |
| Snowy village | 0.1% → 0% | 5 → 0 | — | — |
| Taiga village | 0.3% → 0% | 4 → 0 | 4.4% → 4.0% | — |
| Cherry village (VSU) | 0.2% → 0% | 5 → 0 | — | — |
| Swamp village (VSU) | 3.7% → 0.4% | 7 → 7 | — | — |
| Pillager outpost | 3.1% → 1.5% | 6 → 6 | — | — |
| Igloo | 13.3% → 6.7% | 3 → 2 | — | — |

Under water, on the full stack (0.1.1, worlds generated in matching order): sunken shipwrecks, warm ocean ruins and cold ocean ruins all went to 0% of floor cells over water. The trapped water became seabed mounds: 492, 534 and 239 water blocks across 5 of each. Beached shipwrecks whose hull rides at the water line are afloat and kept every water block.

Villages are only ever raised, never cut, so their cliff numbers barely move. That is deliberate: hillside villages keep their terraces.

### Vanilla stack

| Structure | Floating floor cells | Deepest gap | Cliffs beside it |
| --- | --- | --- | --- |
| Plains village | 0.6% → 0% | 2 → 0 | 3.7% → 1.6% |
| Savanna village | 3.9% → 0.5% | 4 → 4 | 0.8% → 0.4% |
| Snowy village | 0.2% → 0% | 2 → 0 | — |
| Pillager outpost | 7.8% → 4.2% | 4 → 4 | — |

Under water on vanilla (0.1.1): ocean ruins (warm and cold) and sunken shipwrecks all went to 0% of floor cells over water. Beached shipwrecks afloat at the water line were left exactly as they were.

Vanilla's desert pyramid, jungle pyramid and swamp hut are built without templates and already lay their own foundations, so Groundwork leaves them alone. Trail ruins bury themselves on purpose. Ruined portals are excluded from foundations by default.

### Water

- **Without Streams Reflowing:** fluid counts around land structures and every village type are identical with Groundwork on and off. That includes a savanna village built at the edge of a pond and the swamp hut standing among swamp pools.
- **Sunken structures:** the only water Groundwork removes is under sunken shipwrecks and ocean ruins, which settles them onto the sea floor. The mound is rounded and always leaves at least 3 blocks of water above it.
- **Afloat structures:** shipwrecks whose hull rides at the water line keep every water block.
- **Run order:** vanilla ocean ruins pick their height from the blocks around them when they are placed, so the same ruin can differ slightly depending on generation order. This happens with Groundwork off too. Underwater before/after comparisons therefore use worlds generated with exactly the same command sequence.
- **Other differences:** a few tens of water blocks differ around some land structures. This is features that place water by reading the terrain adapting to it, such as springs flowing into caves that were filled under a footprint, and Streams Reflowing's ponds.

### Generation cost

- **Measurement:** Groundwork's own time comes from its built-in timer (`-Dgroundwork.timing=true`). Wall-clock comparisons were not meaningful, because the test machine was running a dozen other test clients at the same time.
- **Batched heights:** after natural heights were batched per chunk, Groundwork's work over a full-stack survey (about 12,800 chunks) averaged roughly 1–2 ms per chunk, most of it reading natural terrain heights near structures.
- **Exactness:** batched heights were compared with single-column reads over 162 grids and two full chunks, and every value matched. How each world checks its grouped reads against single columns today is described under "Heights" in DESIGN.md.

## Mod by mod

- **C2ME:** all per-chunk work stays on the generating thread, foundations and grounding write only inside the chunk being generated, and shared caches are deterministic. C2ME's own optimised vanilla beard keeps running. Repeat runs of the same stack gave identical fluid counts structure by structure.
- **Tectonic and Lithostitched:** Tectonic's `final_density` still adds the structure beard, so slopes apply to Tectonic terrain. Lithostitched's wrapped pool elements are unwrapped generically.
- **Vanilla Structure Update:** its jigsaw pyramids, swamp hut and villages (including the swamp and cherry villages) all get the full terrain pass.
- **Streams Reflowing:** no conflicts; see the water notes above.
- **Lithium:** no interaction.
- **StructBlend:** marked incompatible (`breaks`). Both mods would shape the same ground.

## Singleplayer

Groundwork has no client code and runs on the logical server, so singleplayer behaves exactly like a dedicated server. A 26.3 client with Groundwork installed joined the test server on a private Xvfb display and was used to take the before and after screenshots in `qa/shots/`. Its environment was checked free of Wayland entries.

## Reproducing

```sh
./gradlew build qaJar
python3 -I qa/run_server.py runA full off --fresh --survey set --count 5
python3 -I qa/run_server.py runB full on  --fresh --survey set --count 5
python3 -I qa/compare.py runA runB
```
