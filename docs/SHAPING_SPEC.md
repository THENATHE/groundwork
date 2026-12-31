# Terrain shaping specification

Written 2026-12-13 for Groundwork on Minecraft 26.4. This document describes, in prose, how Groundwork shapes the ground around structures while a chunk's terrain is generated. The shaping is to be implemented fresh from this document alone. It was designed from the user's wishes, a report of eight village blending faults and first principles. Every number in it is a starting value with its reasoning, to be tuned on test villages, unless it is called a setting or a rule.

The document covers the terrain pass only. The village layout, the foundations pass and the grounding pass exist already and are described in `docs/DESIGN.md`; where the shaping needs something from them, section 12 says what.

## 1. What the shaping is for

- A structure sits on ground that looks as if it had always been there: a level patch under it, rounded at the corners, that fades into the natural terrain over a generous distance.
- A village reads as one hillside. The terrain is blended around the village; the village is not forced onto the terrain. Each house has a small level patch of its own, and between houses the ground follows the hill.
- The bigger the height difference at a building's edge, the longer the fade.
- There is never a sharp-cornered pad, a one-block rim, a wall of new ground beside a house where a slope fits, or a pedestal with a hollow under it.
- Every building owns the space of its box. Natural water is kept, with the two exceptions the user allowed.
- Every chunk reaches the same answer from the world seed, the templates and the stored pieces alone.

## 2. Vocabulary

Each term is defined here once and used in this sense everywhere below.

| Term | Meaning |
| --- | --- |
| Column | One block position seen from above, given by world x and z. |
| Natural column | What the terrain generator would make in a column with no structure shaping at all: its natural surface (the top block, water included) and its natural floor (the top solid block). Both come from the seed and the column only. |
| Natural height | The natural floor of a column. Written N. |
| Wet column | A column whose natural surface is above its natural floor, so natural water (or lava) stands in it. Its water depth is the difference. Every other column is dry. |
| Water line | The sea level of the dimension, and in a wet column the natural surface of that column. |
| Piece | One stored part of a structure start, with its bounding box. |
| Building | A rigid piece, fixed in place when the structure start is created, that has a template, stands on the ground, covers at least 16 columns with its box, does not stand on another piece, is not meant for water (section 9) and is seated (section 5.2). Only buildings get ground made for them. |
| Small part | A rigid piece whose box covers fewer than 16 columns: a lamp, a villager marker, a bell. It gets no ground of its own and no protection; it stands on whatever surface results. |
| Kept piece | A rigid piece of 16 columns or more that is not a building: a hut on posts, a raised deck, a bridge, a pier, a boat. Nothing is made for it, and no ground is raised into it (section 7.2). |
| Box | A piece's bounding box. "Inside a box" for a column means inside the box seen from above. |
| Ground floor | The columns of a building whose lowest solid block is in the ground or on the first row above it, as `GroundFloor` already works them out. Eaves, balconies, window boxes and upper floors are not part of it. |
| Level | The y of the top terrain block a building wants under its ground floor: the piece's ground top (`PieceTemplate.groundTopY`) plus the structure's `baseOffset`. Written L. The shaping never changes a level. |
| Site | One building, or several buildings of one structure whose ground floors lie within 1 block of each other and whose levels are equal. A site acts as one building with one ground floor, one margin and one fade. Where this document says "building" in a rule about distances and fades, it means the site. |
| Group | The layout's word: village pieces that touch and were moved together. The shaping does not use groups; it only sees buildings and sites. |
| Distance to a site | For a column, the straight-line distance from the column to the nearest ground-floor column of the site, measured between column positions. It is 0 on the ground floor. Written d. |
| Skirt | The columns outside the ground floor with d at most 1.5: the ring of eight neighbours around every ground-floor column. |
| Pad | The ground floor and the skirt together. A pad is always exactly at the level. |
| Margin | The columns outside the pad with d at most the margin width plus one half. A margin is at the level unless a rule with precedence says otherwise. |
| Excess distance | For a column outside pad and margin, d minus the margin width minus one half; 0 inside them. Written e. |
| Blend zone | The columns with excess distance above 0 and below the site's fade length. Here the ground goes from the level to the natural terrain. |
| Fade length | How far a site's blend zone reaches past its margin. Written R. |
| Edge difference | One number per site: how far the natural ground just outside its margin lies from its level. Written E. |
| Yard | The ground between the buildings of a village, wherever at least one blend zone covers it. |
| Target surface | The y of the top solid block the shaping wants in a column. Written T before rounding. |
| Raise, cut | A raise makes the target surface higher than the natural height; a cut makes it lower. |
| Reach | The furthest any site of a structure can change a column, measured from its ground floor. |
| Strayed building | A land building of which part stands over natural water although it was not designed for water (section 9.1). |
| Meant for water | A piece designed to stand in or on water. It keeps all its water (section 9.1). |
| Footing | Ground made in natural water under a strayed building's pad. |
| Shore join | A strip of ground that joins a strayed building standing in shallow water to the nearest dry land. |
| Pocket | The space cleared for a building that is set into a hill or stands under another building, with the ground above it kept. |

## 3. Inputs and determinism

### 3.1 What may be read

Per structure start:

- The stored pieces: box, position, rotation, template, declared ground level, projection (rigid or terrain-matching).
- From each template, cached per template: the ground floor, the lowest solid row of every column, and what the piece reading makes of it (`docs/DESIGN.md`, "Piece reading"): whether it wants level ground (a building or a watercraft), whether it is a watercraft (a wooden hull, a raft or pier deck, a piece with a moored boat), and whether it has a wide base.
- The structure's role and its per-structure overrides, from the profile.
- The settings snapshot that was current when the chunk started generating.
- The start chunk of the structure.

Per column:

- The natural column (surface and floor), from `NaturalHeights`.
- The sea level and the lowest and highest y of the dimension.
- One world-seeded noise value (section 6.5).

### 3.2 What may never be read

- Blocks of any chunk, generated or not.
- Anything another chunk's shaping worked out, except through a shared memo whose value is a pure function of the inputs above.
- The order in which chunks or threads run.

A shared memo may be filled by two threads at once. Both must compute the same value, and no lock may be held while computing.

### 3.3 What must be the same everywhere

For a given seed, set of templates, stored pieces and settings, the target surface of a column is one fixed number. It does not depend on which chunk asks, on which other columns were asked before, or on whether the neighbouring chunks exist. All distances, noise values and natural heights are taken in world coordinates, never relative to the chunk.

A reload of the settings while a world is generating can make neighbouring chunks differ along one seam. That is accepted, as it is today.

### 3.4 Computed once per structure, per chunk and per column

- **Once per structure** (kept with its profile): which pieces are buildings, kept pieces and small parts; the sites; for every site its level, margin width, edge difference, fade length and amplitude limit; for every building whether it is seated, open or a pocket, strayed or meant for water, and its shore join if it has one; the rectangle of columns each site can influence.
- **Once per chunk:** the list of sites whose influence rectangle touches the chunk, and the list of boxes that touch it. If both are empty the chunk is left to vanilla.
- **Per column:** the natural column, the distance to each listed site, and the rules of sections 6 to 9.

## 4. Levels

### 4.1 A single structure

The level of each building is its piece's ground top plus the structure's `baseOffset`. The pieces of a single structure are placed by the game and the shaping cannot move them. Buildings of one structure that touch and share a level form one site. Buildings at different levels are separate sites and follow the same rules as neighbouring village houses.

### 4.2 A village

The village layout sets every building's position and height before the start is stored, and the shaping reads the result. The shaping relies on these promises of the layout, which exist since stage 1:

- A building's level lies within `terrain.villageMaxLift` (6) of the natural ground under its ground floor.
- Neighbouring buildings are evened out until they differ by no more than one block per block of ground between them, wherever the lift limit allows it. Where it does not, the pair keeps a step.
- A land building is moved off natural water where a dry spot exists.
- Two buildings of which one reaches over the other are slid apart where room exists.

The shaping must still give a sound result when a promise could not be kept: sections 6.7 and 6.8 handle a step between neighbours, section 9 handles a building still in water, and section 7 handles boxes that still overlap.

### 4.3 How neighbouring levels relate in the ground

- On its pad every building has exactly its own level.
- Between two buildings the ground is a weighted mix of their levels, each counting more the nearer it is (section 6.4), blended with the natural terrain.
- Added ground never rises from a building's margin faster than one block per block, so a lower building is never walled in by ground made for a higher one. What is left of a step stands as a face on the higher building's side.
- Where that face would be taller than `terrain.bigStep`, the ground around is built up to take part of it (section 6.8).

## 5. Sites

### 5.1 Margin width

The margin width of a site is the shorter side of the rectangle around its ground floor, divided by 6 and rounded to the nearest whole number (a half rounds up), but never less than 1 or more than 3.

Reasoning: the apron around a building should be in proportion to it. One block is a doorstep around a hut 7 blocks wide, two blocks is a walkway around a house 9 to 14 wide, three blocks is a terrace around a hall. More than three starts to look like a parade ground, and the earth moved grows with every block of margin. Because the pad and margin are measured by straight-line distance and include the extra half block, their corners are cut off diagonally and never square.

### 5.2 Seated buildings

A piece that stands on the ground is seated when at least a quarter of its ground-floor columns have their natural floor no more than the seat limit below its level. The seat limit is `terrain.maxFillHeight` for a single structure and the larger of `terrain.maxFillHeight` and `terrain.maxUnderfillDepth` for a village building. A piece standing on another piece keeps the small allowance the profile uses today and is never a building.

A piece that is not seated was raised on purpose (a deck, a tower on a spire, a sky structure). It is a kept piece.

Reasoning: this replaces a test on one column at the centre with a test on the whole ground floor, so a building half over a cliff is still seated, and one that floats entirely is still left alone. With `terrain.maxFillHeight` 0 no building is seated and nothing is raised anywhere.

### 5.3 Open buildings and pockets

A building is a pocket when, in at least half of the columns inside its box, the natural floor is more than 1 block above the top of the box. The pack placed such a building inside a hill. Every other building is open.

- An open building gets a pad, a margin and a blend zone, and its box is cleared to the sky (section 7.1).
- A pocket gets its box cleared and its ground floor made solid, and nothing else: no margin, no blend zone, no cut around it. The hill above and around it stays.

### 5.4 Edge difference

The ring of a site is every column with d above the margin width plus one half and at most the margin width plus two, so it is about one and a half columns wide just outside the margin. Columns that are wet or inside any building's box are left out of the ring.

For every ring column take the absolute difference between the site's level and the natural height. The edge difference E is the 90th percentile of these: with the values sorted from small to large and n values in all, the value in position ceiling(0.9 × n), counting from 1. With fewer than 4 ring columns, E is 0.

Reasoning: the step that has to be hidden is the one right at the building's edge, so that is where it is measured, and not further out where the terrain may do anything. The 90th percentile ignores a single hole or spike beside the building but still notices a corner that hangs over a drop.

### 5.5 Fade length

The fade length R of a site is 2.5 times its edge difference, kept between a shortest and a longest value.

- **Shortest:** `terrain.villageRadius` (6) for a village building, half of the structure's slope radius for any other.
- **Longest:** the structure's slope radius (`terrain.slopeRadius`, 16, or the structure's own `slopeRadius` override). For a site whose building has a wide base, and for any site whose edge difference is at least `terrain.bigStep`, the longest value is `terrain.wideSlopeRadius` (20) instead, or the slope radius if that is larger. A structure with its own `slopeRadius` override uses that one value as both.
- **Reference limit:** R is never longer than the site's allowed reach (section 10.2) minus its margin width minus 1.

Reasoning for 2.5: along the fade curve of section 6.2 the steepest point is about 1.57 times the average slope. With 2.5 blocks of run for every block of height the steepest point is about 0.63 blocks per block, so the slope never has a riser of two blocks and can be walked everywhere. A shorter fade starts to read as a bank, a longer one moves more earth for little gain. With the default slope radius the ordinary fade is used up at an edge difference of about 6, which is the lift limit of the village layout; anything bigger is a big step and gets the wide radius.

### 5.6 Amplitude limit

The amplitude limit A of a site is its edge difference plus 2, and at least 3.

The blend never moves a column up or down by more than the amplitude limit. Reasoning: the fade exists to hide the step at the building's edge. A ravine or a cliff that begins some way off is a feature of the land, and a correction many times larger than the building's own step would fill or carve it.

## 6. The target surface

This section gives the surface for a dry column outside every box. Water is section 9, boxes are section 7, and section 8 puts them in order.

### 6.1 On the pad

On a building's ground floor and skirt the target surface is exactly the building's level. Nothing in this section changes that.

### 6.2 The fade curve

The fade curve h takes a number t from 0 to 1 and returns one half of (1 plus the cosine of π times t). It is 1 at t = 0, one half at t = 0.5 and 0 at t = 1, it is flat at both ends, and it never rises. Below 0 it is 1 and above 1 it is 0.

Reasoning: the ground should leave the margin level and arrive at the natural terrain level with it, with no crease at either end, and be convex at the shoulder and concave at the toe as a settled bank of earth is. A half cosine wave is the simplest curve that does this.

The structure's `slopeCurve` override c (0.5 to 2, default 1) bends it:

- For c of 1 or more the weight is h raised to the power c. A higher value drops faster near the structure, so the slope hugs it.
- For c below 1 the weight is 1 minus (1 minus h) raised to the power 1/c, the mirror image, so the slope is spread further out.

Both stay flat at both ends, are 1 at t = 0 and 0 at t = 1. At t = 0.5 the weight is 0.25 for c = 2 and 0.75 for c = 0.5.

### 6.3 A site's weight

For a column with excess distance e to a site, the site's weight w is the bent fade curve at e divided by the site's local fade length (section 6.5). On the pad and margin w is 1. At and beyond the fade length w is 0 and the site has no say in the column at all.

### 6.4 Several sites: the yard

For a column take every site with a weight above 0, from every structure the chunk knows.

- **Combined weight W** is 1 minus the product of (1 minus w) over those sites. It is 1 wherever any site's weight is 1, never above 1, and equal to the single weight when only one site is near.
- **Share of each site:** its odds, w divided by (1 minus w). A site whose weight is 1 owns the column outright. If two have weight 1, section 6.6 decides.
- **Blended level G** is the average of the sites' levels weighted by their shares. **Blended amplitude limit** is the average of their amplitude limits weighted the same way.

Reasoning: the product form makes the influence of two nearby houses add up without ever exceeding 1, so the ground between close neighbours is fully the village's and the ground between distant ones eases back to natural. The odds make a site dominate smoothly as its pad is approached, so the surface arrives at each pad at that pad's level with no jump. Where houses follow the village's hill, G follows the hill too, and the yard reads as one slope.

### 6.5 Irregular outline

The local fade length of a site at a column is R times (1 minus 0.3 × `terrain.outlineRoughness` × n), where n is a noise value between 0 and 1 for that column.

The noise is a fixed function of the world seed and the column's world x and z, the same whichever site, chunk or thread asks (`OutlineNoise`). Every square of 8 by 8 columns holds one point, somewhere in its middle (at least 0.35 of the side from each edge), with a number of its own between 0 and 1; place and number come from the seed and the square through the game's own mixer. A column's value is the average of the points of the nine squares around it, each weighted by (1 − d²/r²)² for its distance d, with r 1.35 sides (10.8 blocks), so a point counts for nothing from there on and the value has no creases. The average is then spread: 0.23 and below becomes 0, 0.76 and above becomes 1, with a smooth step between. Measured over a million columns: a bulge or dent is 18 to 19 columns wide, the value changes by 0.044 a column on average and never by more than 0.33, and rows, columns and diagonals change alike.

Reasoning: the noise only ever shortens a fade, so the reach of a structure is known exactly and never grows with the setting. A third is enough to break the outline up; more makes the bank lumpy, because a fade shortened by a third is already half as steep again. `terrain.villageRadius` and the other shortest values are meant before this shortening.

### 6.6 The margin

A margin column belongs to the site whose ground floor is nearest. If two are equally near it belongs to the one with the lower level, and if that is equal too, to the piece that comes first in the structure's piece list. In a margin column the blended level G is the owner's level and the combined weight is 1.

A margin never enters another building's box, and it yields to the limits of section 6.7. Only the pad is unconditional.

### 6.7 The blended surface and its limits

For a dry column outside every pad:

1. **Blend.** Take the difference between the blended level G and the natural height N, keep it between minus and plus the blended amplitude limit, multiply by the combined weight W and add it to N. This is the blended surface. It carries the natural hills and dips along in proportion to (1 minus W).
2. **Cuts switched off.** If the structure has cutting switched off (`terrain.cutHills` false, or its own `cutHills` override), a blended surface below N is put back to N. When sites of several structures share the column, cutting is off if it is off for the site with the largest share.
3. **Never wall a building in.** If the blended surface is a raise, it may not exceed the soft limit of any site near the column, but it never goes below N because of this rule. The soft limit of a site at a column is its level plus the bank value for a grade of 1.

The **bank value** for a grade g, an excess distance e and a fade length R is g × e divided by (1 minus the square of e/R). It is 0 at the margin, close to g blocks per block near the building, and grows without limit as e approaches R. At and beyond R there is no limit at all. It uses the site's full fade length R, not the shortened local one.

Reasoning: near a building, added ground may climb away from its margin at one block per block at most, which is the steepest bank that still reads as a slope and can be walked. The limit must let go completely where the site's influence ends, or a chunk that does not know the site would disagree with one that does; the divisor does that without a seam. The rule limits added ground only. A natural cliff beside a house stays a cliff, trimmed by the blend within the amplitude limit.

### 6.8 The big step

`terrain.bigStep` (default 8) is the tallest drop that may stand as a bare face right beside a building's pad.

For every open building, in every dry column outside pads and boxes with excess distance below its fade length, the **support height** is the building's level, minus `terrain.bigStep`, minus the bank value for a grade of 1 taken at the excess distance less 1 (and at 0 where that would be negative). So one column outside the margin the support height is exactly `terrain.bigStep` below the level, and from there it falls away at one block per block, steepening towards the end of the fade.

The **hard limit** of a site at a column is its level plus the bank value for a grade of 2.

After the steps of section 6.7, the surface is raised to the highest support height of any building near the column, but not above the lowest hard limit of any site near the column. It is never lowered by this rule.

What this does:

- A building at the top of a drop taller than the big step gets ground built up around it: a face of at most `terrain.bigStep` blocks and below it a bank of earth, in place of a sheer pier or a pedestal. This is the user's "fill around it".
- Between a low building and a much higher neighbour, the ground rises from the low one at one block per block. If that leaves a face taller than the big step at the high one, the ground between is built up further, up to two blocks per block around the low building, until the face is down to the big step or the hard limit is reached. What still remains stands as a face on the higher building's side.
- A building whose edge difference reaches `terrain.bigStep` also gets the wide fade length (section 5.5), so the built-up ground has room to run out.

Reasoning for 8: natural terrain has faces of four to six blocks everywhere, and they do not look built. A face taller than the walls of the house beside it, about two storeys, reads as a wall. With the layout's lift limit of 6, two neighbours can differ from the land by 12 between them at most, so 8 is only passed where the limit really was hit or the land itself drops away. Reasoning for the grade of 2: steeper than that is a wall in all but name, and it would put the face beside the lower house, which is the worse place for it.

This rule only raises. With `terrain.maxFillHeight` 0 it does nothing.

### 6.9 Rounding and untouched columns

The target surface is rounded to the nearest whole y, a half rounding up. If the rounded target equals the natural height and no rule of sections 7 to 9 applies to the column, the column is not touched at all: no density is changed in it.

A column where every site's weight is 0, that is in no box and is no footing or shore join, is never looked at.

### 6.10 Worked example for tests

Flat natural ground at y 64. One building of a single structure, ground floor 9 by 9, level 68, `slopeRadius` 16, outline roughness 0, curve 1.

- Margin width 2 (9 / 6 = 1.5, rounded up). The pad and margin are at 68 for every column with d at most 2.5.
- Edge difference 4, amplitude limit 6, fade length 10 (2.5 × 4, above the shortest value of 8).
- At excess distance 5 the weight is one half and the surface is 66. At excess distance 10 and beyond it is 64 and the column is untouched.
- The surface never rises with distance, and neighbouring columns never differ by more than one block.

## 7. Boxes

### 7.1 Every building owns its box

For a column inside the box of a building A:

- **Ceiling.** No rule of any building, A included, raises ground above A's level in this column. A neighbour's margin, yard, support height and blend all stop at this ceiling.
- **Clearing.** Natural ground above A's level is removed from one block above the level upwards. For an open building it is removed all the way to the natural surface, so nothing is left hanging over the building. For a pocket it is removed up to the top of the box only.
- **Under another building.** Where the pad of a higher building B also covers the column, the clearing for A stops two blocks below B's level, so the two top blocks under B's floor stay. This is the pocket the lower building gets under the upper one.
- **No limit on height.** The clearing is not held back by any fill or cut limit, and it is done even when cutting is switched off, because this is the clearing the game's own structure shaping would have done for the piece. It is still held back by the water rule (section 9.5).
- Outside A's ground floor and skirt, a column inside A's box follows section 6 as any column does, under the ceiling.

Where the boxes of two buildings cover one column, the one with the lower level is the owner, and its ceiling and clearing apply.

### 7.2 Kept pieces

For a column inside the box of a kept piece (a hut on posts, a bridge, a raised deck, a boat), no ground is raised above the block below the bottom of that box. Nothing is cleared for it. Small parts have no such protection.

### 7.3 A higher building over a lower one

Where a ground-floor or skirt column of a higher building B lies inside the box of a lower building A:

- B gets no ground there. Those columns of B reach over A with nothing added between.
- The one exception: if the natural ground that is left above A's cleared space in that column is at least two blocks thick, B's ground may be made on top of it, from the natural height up to B's level. Ground is then standing on the hill that was there, not hanging over A's roof.
- The game's own supporting ground for B is not used in those columns either (section 12).

The layout slides such pairs apart where it can, so this is the fallback.

### 7.4 Whole columns under a ground floor

In every pad column of a building, unless section 7.3 or the water rule forbids it:

- The column is solid from the level down to the natural floor, however deep the drop. A seated building never has open air under its pad.
- Below that, the column is made solid through any cave down to `terrain.maxUnderfillDepth` blocks below the level.
- The new ground is always a whole column. No rule in this document makes ground with air or water left under it. The `terrain.blendUndersides` setting is not read.

In a blend zone or yard column a raise is solid from the natural floor up to the target.

### 7.5 Cuts

- A cut removes everything from one block above the target up to the natural surface.
- The 5 blocks below a cut's new surface are made solid. Reasoning: the surface gets about four blocks of soil from the biome, and one block of solid ground under that keeps the roof of a cave from opening into a pit beside a house. Caves carved later by the carvers can still break through; the foundations pass deals with those.
- A cut never takes a column's top block below sea level, and never below the natural surface of any wet column among its eight neighbours. If the natural height is already below that, the column is not cut. So a cut never lets water in and never makes a place for a pool.
- As a second guard, the generator's fluid choice is still asked twice for every block a plan changes, as it is today: a block that a cut would open to water or lava stays ground.

## 8. Order of precedence in one column

For any one column the rules are applied in this order. A rule further up is never undone by one further down.

1. **Water.** A wet column is left exactly as it is, unless it is a footing column or a shore join column (section 9). If it is one of those, its target is set by section 9 and the remaining steps are skipped, except that step 2 can still forbid it.
2. **Boxes.** If the column is inside a building's box, the owner's ceiling and clearing apply (section 7.1). If it is inside a kept piece's box, that ceiling applies (section 7.2).
3. **The pad.** If the column is on a building's ground floor or skirt and step 2 allows it, the target is the level and the column is solid below (section 7.4).
4. **Margin and yard.** Otherwise the blended surface is worked out with the margin rule (sections 6.4 to 6.7).
5. **The big step.** The support height may raise it (section 6.8).
6. **Final limits.** The ceilings of step 2 are applied to any raise. The water guards of section 7.5 are applied to any cut. The target is kept at least 1 block above the bottom and 1 block below the top of the world. It is rounded, and a column with nothing to change is left untouched.

A pocket takes part in steps 1 to 3 only.

## 9. Water

The rule so far stays: Groundwork shapes air and ground, and leaves natural water alone. The user allowed two exceptions, footings and the shore join. Everything else in this section says where they stop.

### 9.1 Strayed, or meant for water

The test is made once per piece, from the template and the natural columns only.

A piece is **meant for water** if any of these holds:

- Its structure's role is floating or submerged, by the automatic rules or by a config override.
- Its template is read as a watercraft: a wooden hull, a raft or pier deck, or a piece with a boat moored at it.
- It stands on posts: fewer than half of the columns that have any block are ground-floor columns.
- Its level is more than 1 block below the natural surface of the water under its ground floor, so its floor is under water.
- No ground-floor column of it is dry, and either no dry column lies within `terrain.shoreJoinDistance` blocks of its ground floor or the water under its ground floor is more than 3 deep somewhere.

A piece meant for water is a kept piece. No ground is made for it, no water under or around it is changed, and section 7.2 keeps other buildings' ground out of its box.

A land or village piece that stands on the ground, has at least one wet column on its pad, and is not meant for water is a **strayed building**. In words: it has a solid ground floor, its floor is at or above the water, and either part of it is on dry land or dry land is close and the water shallow.

An automatic structure role of "built on the water surface" is only given when the structure's main piece is not a strayed building by this test. A role set in the config always wins.

Reasoning for 3 deep: water up to three blocks is a shore or a pond edge a builder would wade into; deeper than that with no land under any part of the building means the builder chose open water.

### 9.2 Footings

`terrain.waterFootings` is `footprint` (the default) or `never`. With `footprint`, a strayed building gets footings when no wet ground-floor column of it has water deeper than `terrain.waterFootingDepth` (8). If one has, the building gets no footings at all: its dry pad columns are made as usual, and its wet ones are left as they are.

Footing columns are the wet columns of its pad: its ground floor and the one block around it. A skirt column with water deeper than the limit is left out on its own.

In a footing column the ground is solid from the natural floor, the lake bed, up to the building's level. It is a whole column and the water in it is replaced. The sides of the footing stand straight in the water.

A footing never reaches further than the pad, and never into another building's box or a kept piece's box. In wet columns there is no margin beyond the skirt, no blend zone, no yard and no support height.

### 9.3 The shore join

`terrain.shoreJoin` is `fallback` (the default) or `never`. The layout first tries to move a strayed building onto dry land. The join is for a building that is still in the water when the shaping sees it, which is all the shaping needs to know; it does not ask the layout what it tried. With `terrain.villageSpacing` 1.0 the layout moves nothing, and the join then applies directly.

A strayed building gets a join when all of these hold:

- It has footings.
- No column of its pad is dry, so it stands as an island.
- A dry column lies within `terrain.shoreJoinDistance` (6) blocks of its ground floor.

The geometry:

- **Landing.** The dry column nearest to the ground floor. Of several equally near, the one with the smallest z, then the smallest x.
- **Anchor.** The ground-floor column nearest to the landing, with the same tie-break.
- **Centre line.** The straight line from anchor to landing.
- **Half width.** The shorter side of the ground floor less 1, divided by 4 and rounded down, but at least 1 and at most 2. The strip is therefore 3 or 5 blocks wide and never wider than the building.
- **Strip columns.** Every wet column whose distance to the centre line is at most the half width, outside the pad.
- **Height.** Along the centre line the strip goes evenly from the building's level at the anchor to the natural height of the landing. Each strip column takes the height of the nearest point of the line, rounded, and never lower than the natural surface of its own water, so the strip is dry on top.

The join is all or nothing. If any strip column has water deeper than `terrain.shoreJoinDepth` (2), or lies in a building's or kept piece's box, no strip is made. A strip column is a whole column of ground from the lake bed up. Dry columns along the line are not part of the strip and follow section 6.

Reasoning: three blocks is the width of a village path trunk, and a causeway of that width reads as a path to the door and not as reclaimed land. The search distance is kept below every structure's reach, so each chunk the strip touches already knows the building.

### 9.4 Buildings on a cliff over water

A building at the top of a cliff over a lake is strayed if part of its pad is over the water. Its wet pad columns become footings from the lake bed to its level, which may be tens of blocks. Beyond the skirt the lake is untouched, so the footing stands as a wall or pier in the water. This is what the user chose. The dry columns beside it follow sections 6 and 6.8 and build the cliff out under the building.

### 9.5 What is never touched

- A wet column that is neither a footing column nor a strip column, whatever box it is in.
- Any water under, in or around a piece meant for water.
- Lakes, rivers, seas, swamp pools and shores beyond a strayed building's own pad and its one strip.
- Ground at the water line is never cut (section 7.5). It may be raised by a blend, which fills no water.
- Water that a structure places itself (a pond, a well) is not natural water and is outside this pass.

A pond that lies inside a blend zone keeps its water. The dry ground around it may be raised by the blend, so it can end up lying a little lower than its banks.

## 10. Reach and cost

### 10.1 Reach

The furthest a structure can change a column, measured from the ground floor of one of its buildings, is the larger of:

- 3.5 plus the larger of `terrain.slopeRadius` and `terrain.wideSlopeRadius` (with the defaults: 23.5 blocks; with both settings at their highest: 35.5), and
- `terrain.shoreJoinDistance` plus 3.

Structure references are widened by this many blocks, rounded up, so every chunk that a structure can change hears about it. The widening no longer depends on the structure's size.

### 10.2 The reference limit

The game only lets a chunk refer to a structure whose start chunk is within 8 chunks of it. A column further than 128 blocks from the start chunk along x or z may therefore not know the structure at all. (The implementer confirms this figure in the 26.4 source before relying on it.)

For every site, the allowed reach is 128 minus the furthest its ground floor extends from the start chunk along either axis. The site's fade length is cut down to fit (section 5.5), once per structure, so its fade is complete before the limit and not chopped off at it. The layout keeps village pieces within 100 blocks of the start chunk, which leaves at least 28, enough for the default wide radius. A site with an allowed reach below its margin width plus 2 gets its pad only.

### 10.3 Cost

- **Per structure, once:** the tests of section 5 and 9.1. They read the natural columns under each ground floor, in each ring and, for a building in water, within the join distance: a few hundred columns per building at most.
- **Per chunk:** one pass over the structure's sites to keep those whose influence rectangle (the rectangle around the ground floor, grown by margin width plus fade length plus 1) touches the chunk.
- **Per column:** for each kept site, one rectangle test, and only if the column is inside the rectangle, a distance to the site's ground-floor rectangles and one cosine. In a village a column typically has two to six sites near it. One noise value per column, shared by all sites.
- **Natural heights:** a column within 8 blocks of any pad, in any box, or within 2 blocks of a wet column that a rule looks at, uses its exact natural column. Further out the natural height may be interpolated from a grid with a spacing of 4 blocks aligned to world coordinates, as long as the choice between exact and interpolated is made per column from distances and never per chunk. If timing allows, exact heights everywhere in a planned chunk are preferred.
- **Density:** only blocks between the lowest and highest y that any column of the chunk's plan changes are looked at, as today.

The cost is to be measured on the test village with the built-in timer and compared with the figures in the plan (plans 2.8 ms each, natural heights 1.5 ms per batch), not assumed.

## 11. Sunken structures

Ocean ruins, shipwrecks and structures classed as submerged pick their height while they are placed, or live under water by design. The terrain pass makes nothing for them. They are settled by the foundations pass, right after they are placed, and that pass keeps its present rules:

- **Which pieces settle.** A piece of an underwater kind whose floor (the keel, for a ship) lies at least 6 blocks below the natural water surface, in water at least 3 deep. `foundations.sunkenStructures` switches this off.
- **A wreck riding at the water line** draws less than that. It counts as afloat and is left alone with all its water. Masts and decks that stand up from a deep wreck change nothing.
- **What is filled.** Only the water trapped directly under the piece's own floor blocks, with the seabed blocks learned nearby.
- **The mound.** Sand standing only under the floor would be a wall or a line exactly as wide as the keel. Around every settled column the seabed is therefore heaped up. For a settled column whose trapped water is k blocks deep, the heap's height at a distance r is k times the fade curve of section 6.2 at r divided by the heap's radius, and the radius is 1.5 times k, at least 2 and at most 12. The mound is the highest of all these heaps in each column. So a keel one block off the sea floor still gets a rounded heap four blocks across, and a long thin keel gets a ridge with sloping sides, never a wall.
- **Limits.** The mound only replaces water. It never replaces a block of the structure, always leaves at least 3 blocks of water above it, is not made where the water is naturally shallower than that, and never enters the box of a piece meant for water. The water around, inside and above the structure stays.
- **Land and village pieces never settle.** A village house dipping into a pond is handled by section 9, not here.

This pass works on the chunk being decorated and reads the blocks the structure just wrote there, because the structure's height is not known earlier. Heights of the sea floor come from the natural columns wherever they are enough, so neighbouring chunks agree on the mound.

## 12. What the rest of the mod must do for this

- **Profiles** (`StructureProfiles`): decide buildings, kept pieces and small parts by sections 2, 5.2 and 9.1 in place of the single centre column test; hand every building's box, ground floor, level and flags to the shaping; widen references by the reach of section 10.1.
- **The game's own structure shaping:** for every piece of a structure Groundwork shapes, the game's shaping is dropped in every column Groundwork plans. Its supporting half is kept for a village building only in pad columns Groundwork may not make ground in (wet columns without a footing), and never inside another building's box.
- **Fluids** (`NoiseChunkMixin`): today a block that a plan made solid is turned back into water wherever the terrain would have had water. Footing columns and shore join columns are marked in the plan, and in those the ground stays. In every other column the behaviour is unchanged.
- **Foundations pass** (`FoundationRepair`): it still fills air under ground-floor columns after placement, for caves carved later. Under a strayed building with footings it may also fill through water in footing columns. It never fills inside another building's box.
- **Village layout** (`VillageLayout`): its estimate of the ground under small parts, and of how far a floor's level carries before a bank starts, must use the margin and blend of this document. The target surface is to be a plain function of pieces, settings, natural heights and noise that the layout and the unit tests can call without a chunk.
- **Paths and roads:** paths are laid on whatever surface results, as today, and never on a shore join's sides or in water.
- **Documentation:** `README.md`, `docs/DESIGN.md` and `CHANGELOG.md` describe the old shaping and are to be rewritten with the implementation. The new keys go into the default config document for new installs only.

## 13. Settings

Existing config files keep loading and are never rewritten. A missing key takes its default. A value that is not one of the listed words takes the default with one warning.

### 13.1 Existing settings

| Key | Default | Range | Meaning in this shaping |
| --- | --- | --- | --- |
| `terrain.enabled` | true | | The whole terrain pass |
| `terrain.slopeRadius` | 16 | 4 to 32 | The longest ordinary fade; half of it is the shortest fade of a single structure |
| `terrain.wideSlopeRadius` | 20 | 4 to 32 | The longest fade of a building with a wide base and of a big step |
| `terrain.outlineRoughness` | 1.0 | 0 to 1 | How uneven the outer edge of the shaped ground is: 0 gives a smooth edge, 1 lets the fade end up to 0.3 sooner in places. Read from `slopeIrregularity` in configs written by 0.4.0 or earlier |
| `terrain.cutHills` | true | | Whether the blend may lower ground. Clearing inside a building's own box is always done |
| `terrain.maxFillHeight` | 24 | 0 to 64 | The seat limit of a single structure's building: one standing higher than this above its ground is left as built. 0 switches all raising off |
| `terrain.maxUnderfillDepth` | 48 | 0 to 64 | How deep caves under a pad are filled; with `maxFillHeight`, the seat limit of a village building |
| `terrain.villages` | true | | Whether villages are shaped |
| `terrain.villageRadius` | 6 | 2 to 16 | The shortest fade around a village building |
| `terrain.villageSpacing` | 1.3 | 1.0 to 1.6 | Layout only |
| `terrain.villageMaxLift` | 6 | 0 to 32 | Layout only; the shaping relies on it (section 4.2) |
| `terrain.blendUndersides` | false | | Loaded and not read |

Per-structure overrides keep their meaning: `terrain` (shape it or not), `cutHills`, `slopeRadius` (replaces both radii for that structure), `baseOffset` (added to every level), `slopeCurve` (section 6.2) and `role`. A role of `floating` or `submerged` makes every piece meant for water; `land` and `village` make the structure a land structure, and each piece is still tested by section 9.1; `skip` leaves it alone.

### 13.2 New settings

| Key | Default | Range | Meaning |
| --- | --- | --- | --- |
| `terrain.bigStep` | 8 | 3 to 32 | The tallest bare face left beside a building's pad before the ground around is built up, and the edge difference from which a building gets the wide fade |
| `terrain.waterFootings` | `footprint` | `footprint`, `never` | Whether a strayed building gets ground in the water under its pad |
| `terrain.waterFootingDepth` | 8 | 0 to 16 | The deepest water a footing is built in; 0 is the same as `never` |
| `terrain.shoreJoin` | `fallback` | `fallback`, `never` | Whether a strayed building left standing in shallow water is joined to the shore |
| `terrain.shoreJoinDistance` | 6 | 1 to 8 | How far the shore may be; also how near dry land must be for a building wholly in water to count as strayed |
| `terrain.shoreJoinDepth` | 2 | 1 to 4 | The deepest water a join strip crosses |
| `terrain.cliffHeight` | 4 | 0 to 16 | The sheer natural drop from one column to the next that is kept as a cliff (change 24); 0 keeps none |

### 13.3 Fixed starting values, not settings

Margin width 1 to 3 from the shorter side over 6. Ring width 1.5. Edge difference at the 90th percentile. Fade length 2.5 per block of edge difference. Amplitude limit of edge difference plus 2, at least 3. Rough outline share 0.3, noise spacings 8 and 3. Soft grade 1, hard grade 2. Solid ground under a cut 5. Two blocks kept under an upper building. Seated at a quarter of the ground floor. Pocket at half the box, 1 block above its top. Small part below 16 columns. Shallow water for a strayed building 3. Join half width 1 or 2. Each is to be tuned on the test village and on three vanilla plains villages before it is changed into a setting or left fixed.

## 14. Edge cases

- **Caves under a pad.** Section 7.4 fills them down to `terrain.maxUnderfillDepth`. A cave mouth in a blend zone is not filled by the terrain pass; a raise there starts at the natural floor of the column.
- **Caves under a cut.** Section 7.5 keeps 5 blocks solid.
- **Two structures of different kinds overlapping.** All sites the chunk knows go into the same formulas, whichever structure they belong to, and all boxes are respected, so a village house and a neighbouring outpost blend into each other as two village houses would. Per-structure values (radii, curve, cutting, seat limit) stay with each site. A structure that picks its height while placing has no known boxes and cannot be protected; it is handled by the foundations pass only.
- **A structure Groundwork does not shape** (excluded, skipped role, buries itself) keeps the game's own shaping, and its pieces are neither buildings nor kept pieces.
- **Steep cliffs.** A building at the top is built under by whole columns and gets the wide fade and the support bank of section 6.8. A building at the foot keeps the cliff: the blend trims it within the amplitude limit and the box is cleared. A building set into the cliff is a pocket.
- **A building half over a cliff with a small edge difference** (the drop is under it, not beside it): its pad columns are solid down to the foot of the cliff, and the support height builds the bank around them.
- **Chunk borders.** Every value is a function of world coordinates and structure data, so a surface crosses a border without a seam. No value is normalised per chunk. A village half generated before an update can show one seam between old and new chunks.
- **World height.** A building whose level is within 1 block of the bottom or top of the world is not shaped. Targets are kept inside the world. Cave filling and whole columns stop at the bottom of the world.
- **Taller relief (Tectonic).** All numbers are differences, so they hold on any terrain. Fills and clearings are deeper, which widens the y range a chunk's plan covers; the density pass is still limited to that range.
- **Dimensions without ground or sea.** Void worlds and excluded dimensions are skipped as today.
- **Streams carved later (Streams Reflowing).** Only natural columns from the terrain generator count as water. A stream does not exist yet when the terrain is shaped, so nothing here can dam one on purpose; a shore join near a river corridor is the case to look at in testing.
- **Lava** counts as water for every rule in section 9 except that no footing or strip is ever made in it.
- **Swamps and mangroves.** Ground at the water line is never cut, so no new pools appear.
- **A site with no ring columns** (surrounded by water or boxes) has edge difference 0 and the shortest fade.
- **Touching buildings at different levels** are separate sites. The step between them stands where their pads meet, and the lower one's box rule keeps the higher one's ground out.
- **Settings changed with `/groundwork reload`** apply to chunks generated afterwards.

## 15. Properties to unit test

Each sentence is to hold for the plain target-surface function with made-up natural heights, with no game classes.

Fade and bank:

1. The fade curve is 1 at 0, one half at 0.5 and 0 at 1, and never rises between them.
2. With curve 2 the weight at 0.5 is 0.25; with curve 0.5 it is 0.75; for every curve from 0.5 to 2 the weight is 1 at 0 and 0 at 1.
3. The bank value is 0 at excess distance 0, at least grade times excess distance everywhere, and has no limit at or beyond the fade length.
4. The noise value of a column is the same whichever chunk asks, lies between 0 and 1, and with outline roughness 0 the local fade length equals the fade length.

Single building:

5. The worked example of section 6.10 gives the stated values.
6. On flat ground at the building's own level no column is touched.
7. Every pad column has exactly the level, whatever the natural heights are.
8. Around a building standing level with flat ground, a natural bump one block high within the inner third of the blend zone is removed, so no rim one block high stands beside the building.
9. On flat ground the surface never rises with distance from a raised building and never falls with distance from a sunk one.
10. No column further from the ground floor than the reach is touched, for any settings in their ranges.
11. The fade length grows with the edge difference, is never below the shortest value or above the longest, and a site with a wide base or one at the big step uses the wide radius.
12. No column is moved further than the amplitude limit by the blend alone.
13. With cutting off, no column outside a box ends lower than its natural height.
14. With `maxFillHeight` 0, no column is raised.
15. The margin width is 1 for a shorter side of 7, 2 for 9 and for 13, 3 for 15 and for 40.

Several buildings:

16. Between two buildings at the same level on flat ground at that level, nothing is touched.
17. Midway between two equal buildings at different levels, the blended level is the average of the two.
18. Added ground beside a lower building never exceeds its level plus the excess distance by more than the bank value allows, unless the support height of a neighbour lifts it, and then never its hard limit.
19. With a step between close neighbours no taller than `bigStep`, the ground rises from the lower building no faster than its soft limit allows, and the rest of the step is one face beside the higher building's pad or margin.
20. With a step taller than `bigStep` and room for it under the lower building's hard limit, the column next to the higher building's margin is exactly `bigStep` below its level.
21. The combined weight is never above 1 and equals the single weight when one site is near.

Boxes:

22. Two boxes side by side with a 9-block step leave no column of the lower box above the lower level.
23. A margin never enters another building's box.
24. Where two boxes overlap, nothing is added over the lower building.
25. Clearing under a higher building's pad stops two blocks below that building's level.
26. An open building's box columns are cleared to the natural surface; a pocket's only to the top of its box.
27. A building is a pocket exactly when at least half of its box columns have natural ground more than 1 block above the box.
28. No ground is raised into a kept piece's box.
29. Every raise is solid in every block from the natural floor to the target, so no planned fill has air or water under it.
30. A pad column is solid from the level to the natural floor for a drop of 100 blocks.

Water:

31. Each row of the test in section 9.1 classes its example correctly: a tower with most of its floor on land, a tower in water 2 deep 4 blocks off shore, a hut on posts, a boat hull, a solid house in water 5 deep, a solid house 10 blocks from any shore, a structure with a `floating` override.
32. A footing never leaves the ground floor and the one block around it.
33. A building with one ground-floor column over water deeper than `waterFootingDepth` gets no footing.
34. With `waterFootings` set to `never`, no wet column is changed.
35. A wet column that is no footing and no strip column has no change, inside or outside any box.
36. A join strip is 3 or 5 wide, never wider than the building, lies within `shoreJoinDistance` of the ground floor, and is dry on top.
37. A strip with one column deeper than `shoreJoinDepth` is not made at all.
38. A building with one dry pad column gets no strip.
39. No cut ends below sea level or below the water surface of a wet neighbour.
40. A piece meant for water has no changed column under or inside its box.

Determinism and bounds:

41. The same column asked through two different chunks, and through chunks listed in a different order, gives the same target.
42. The per-structure values come out the same when computed twice from the same pieces and natural heights.
43. A site whose ground floor lies 100 blocks from its start chunk has a fade that ends within 128 blocks of it.
44. A 0.3.0 config file loads unchanged, and the new settings take their defaults.

Sunken structures:

45. A heap under a single settled column 1 block off the sea floor covers more than that one column.
46. A mound never replaces anything but water and always leaves 3 blocks of water above it.
47. A hull whose keel is less than 6 blocks under the surface gets no mound.

## 16. What a test run should show

On the test village with `/gwqa pieces`:

- No ground-floor column of a seated building has air under it, except over a lower building's box.
- No natural ground is left inside an open building's box above its level.
- No added ground hangs over any box.
- Natural water blocks are replaced only under strayed buildings and in at most one strip each, and none for any piece meant for water.
- The ground one block outside each pad is at the level for more buildings than before, and for none fewer.

## Changes during implementation

Written with the code on 2026-12-13. Each point is something the sections above leave open, say differently, or get wrong on the test village, and what was built instead.

1. **Box columns outside the pad (7.1).** A column inside a building's box but beyond its pad takes that building's level with full weight, instead of being blended like any other column. That is what keeps a neighbour's margin and yard out of the box, and it clears the whole box of a house set into a slope.
2. **Standing on another piece (2, 7.2).** Narrowed to: the other piece starts lower, this piece's level is no higher than one block above the other's top, and at least half of this piece's ground floor lies over the other's box. A house that only reaches over a lower neighbour's edge stands on its own ground.
3. **Cuts with `cutHills` off (7.5, properties 7 and 13).** Skirt columns outside the building's own box are not cut. Inside its own box the ground is always cleared.
4. **`maxFillHeight` 0.** Nothing is raised anywhere. A building dug into the ground can still be seated and have its box cleared.
5. **Landing of the shore join (9.3).** Of several dry columns equally near, the one nearest the middle of the ground floor is taken, not the one with the smallest z. With the smallest z the strip left from a corner of the building.
6. **Property 31, the floating role.** The automatic role lives with the game classes (`StructureProfiles`) and has no unit test. The strayed test it uses is the tested one.
7. **Property 6, "untouched".** It means the surface is unchanged. A pad column whose natural ground is already at the level still has the caves under it filled.
8. **Water guard (7.5).** The water line is taken as sea level less one, and the natural water surface of the eight columns around a cut.
9. **The game's own shaping (12).** It is dropped for every piece Groundwork reads and shapes, for small parts, and for kept pieces with natural water under their box, in every chunk that knows the structure, whether or not that chunk plans a column. It is kept for pieces Groundwork cannot read (a piece without a single template; the pillager outpost tower on the vanilla stack is one) and for kept pieces on dry land (a piece standing on another). Dropping it there left those pieces with no ground at all.
10. **Thin ground under an upper pad (7.3).** Where less than two blocks would be left between a lower building's cleared space and the pad above, the space is cleared in full and no sliver is left.
11. **Lava.** A natural column does not say whether its fluid is water or lava. Footings and strips are planned for any wet column; the fluid mixin keeps lava block by block, so no ground replaces it.
12. **Sunken mound and boxes (11).** "Never enters the box of a piece meant for water" is built as: the mound never enters the box of any other piece of the same structure that has a template. A sunken structure has no shaping profile, so there is no meant-for-water test to ask.
13. **Foundations under water (12).** The foundations pass does not fill through water in footing columns. The terrain pass makes a footing column solid from the lake bed up; a cave carved under a footing afterwards is left as it is.
14. **Fittings and the layout.** A column whose only block on the ground row or the row above is a fitting (trapdoor, sign, fence, fence gate, wall, flower pot, button, pressure plate, banner, candle, ladder or vine, carpet, rail, bars, chain, lantern) is not ground floor for the shaping. The village layout still counts those columns when it looks for a spot, so a window box is kept clear of water and of the neighbours as before. Without this the layout of the test village changed and one library was left on the lake cliff.
15. **The issue 3 tower is in deep water.** The plan took the water under it to be 1 to 2 deep and 4 blocks from the shore. Read from the natural columns it is 2 to 16 deep under the ground floor, with the nearest dry column 6 blocks away. By 9.1 (no dry ground-floor column and water deeper than 3) it is meant for water, so it gets no footing and no join, and the limits of 9.2 (8 deep) and 9.3 (2 deep) would refuse it as well. It was left exactly as generated, with its water. Joining it would need the rules changed, which was not done; point 17 moves it instead.
16. **Posts on dry land (9.1).** "Stands on posts" makes a piece meant for water only when natural water lies under its box or in the block around it. A piece on posts with dry ground all round (a tent, a market stall) is a building like any other: its posts get their pads and its box is cleared to its level. With the rule as written, the tents of the pillager outposts on the vanilla stack were left with nothing, and twice as many of their floor cells hung in the air as before (12.3% against 6.6%).
17. **Moving ashore comes first (4.2, 9.3).** The user's answer for a building in the water was "move it ashore, or, if that isnt possible, join". The layout's search for a dry spot went 24 blocks and wanted the shore dry for two blocks around the building, and it found nothing for the issue 3 tower: the only free ground near it is a shelf at the water's edge. The layout now makes one more try for a village building with a solid ground floor that still has natural water under that floor once every group has its place. It looks up to 48 blocks away for the nearest spot by the usual rules and, if there is none, takes the nearest spot that is dry under the whole ground floor, at the water's edge or not. The spot must be clear of every other piece and inside the layout's 100 blocks from the start chunk (10.2), and the building's level is set within `terrain.villageMaxLift` of the ground there like any other. 48 is twice the old reach; pieces generate within about 80 blocks of the centre, so the 100-block limit lets a building at the edge go that far inwards or along the shore and no more than 20 outwards. Boats, piers and huts on posts are never moved. The group around the village's start piece, which the layout otherwise keeps where it was generated, is moved in the same way when it stands over water; on the vanilla stack that group was the one left in the sea. Section 9 is unchanged and now only meets a village building for which this search found nothing; the pieces of a single structure cannot be moved and are judged by section 9 as before. A building moved to the water's edge can have wet columns in its skirt, and is then a strayed building with footings there under the limits of 9.2.
18. **A base down to the bed (9.1, 9.2, 13.2, properties 31 and 33).** Asked what a single structure in water deeper than 8 should get, the user chose "base down to the bed". Depth and distance no longer decide anything:
    - **Strayed (9.1).** The last test of 9.1 is gone. A piece with a solid ground floor at or above the water is a land building however deep the water under it and however far the shore, so it is strayed and not meant for water. The other four tests stand: a floating or submerged role (automatic or from the config), a boat hull, raft, loose wood, water in the floor or a boat on board, posts with water under or beside the box, and a floor under the water. Those pieces keep all their water as before. The automatic role "built on the water surface" follows, as 9.1 says: a structure whose main piece is now strayed is a land structure.
    - **Footings (9.2).** A strayed building gets them in every wet column of its pad, the ground floor and the one block around it, each a whole column from the bed to its level. There is no depth limit, no building is refused because one column is deep, and no skirt column is left out. So the base is always the full pad, never a wall one block thick. Lava is still kept block by block (point 11), kept pieces' boxes and other buildings' boxes are still not entered, and movable village buildings are still moved ashore first (point 17); the base is for what is left.
    - **Swamp huts.** The user's list of what keeps its water names the swamp hut. Vanilla's hut has no template and was never shaped. Vanilla Structure Update rebuilds it as one jigsaw piece 18 by 16 with a solid floor, which is a land building by every test of 9.1; before this point it already got footings in water up to 8 deep, and with the depth limit gone it would have got them in any swamp pool. The structure `minecraft:swamp_hut` is therefore marked as keeping its water: its buildings get no footing and no shore join, and are shaped on dry ground as before. A `role` set for it in the config takes the mark away.
    - **Seated (5.2).** Over a wet column the seat test measures down to the water's surface, not to the bed. A building at the surface of water deeper than `terrain.maxFillHeight` was not raised on purpose, and with the bed as the measure it would have been left as built in exactly the water this point is about.
    - **Settings (13.2).** `terrain.waterFootings` `never` still switches every footing off, and with it every shore join. `terrain.waterFootingDepth` is loaded and not read, like `terrain.blendUndersides`: it limited the depth and nothing is left for it to limit. Its value 0 used to mean `never` and no longer does. It is no longer written into a new config file.
    - **Shore join (9.3).** Unchanged. It is still only made through water no deeper than `terrain.shoreJoinDepth`, so a building in deep water gets its base and no strip.
    - **Carved after the terrain (replaces point 13).** "The bed" is the natural bed the terrain pass knows. An underwater canyon or cave is carved later in the same chunk pass, through the new ground like any other, and on the first test run the base of an outpost's cage stood 8 blocks deep over a trench carved 6 blocks further down. The foundations pass therefore mends bases (`CarvedBase`): in every wet pad column of a building with footings it turns the water between the building's level and the first ground at or below the natural bed back into ground, following a trench down to its floor. Only plain water in the base's own columns is replaced; it stops at lava, never enters another building's or a kept piece's box, leaves what the structure itself placed, and does not follow a flooded cave that lies under an intact bed. It runs in the chunks where the structure placed blocks.
19. **A plug over a ravine (12, 14).** The foundations pass fills a gap under a floor cell from the ground up when ground lies within `foundations.maxDepth` (24), and plugs a cave mouth. A cell over an opening deeper than that which is no cave mouth, a ravine carved straight down under the building after the terrain was shaped, was left hanging. Asked whether it should get a short plug, the user said "yes". It now gets a lip of ground:
    - 3 blocks thick under the cell when carrying ground is one or two cells away, 2 blocks when it is three cells away, and nothing further out. Two lips from opposite sides close an opening up to six cells wide; over a wider one the middle stays open, because ground there would be a slab hanging in the air.
    - Carrying ground is a neighbouring floor cell that stands on ground or over a gap the pass fills, or a column beside the building that is solid at the height of the plug. The way from a cell to its ground runs side to side over hanging floor cells only, each of which gets a plug itself, so every plug touches the next one or the ground.
    - Never where water, lava or another building's box lies under the cell within the pass's reach, never under a lone post, and the blocks are the body of the local ground (`docs/DESIGN.md`, "Grounding") with sandstone, stone or the local rock in place of sand and gravel, as for a cave mouth.
    - Determinism: a cell is classed from the blocks under it in a way that gives the same answer before and after the pass has filled or plugged it (a plug, 2 or 3 blocks with nothing under them, is never taken for carrying ground; a gap the pass fills counts as ground either way). So a chunk decides the same whether or not its neighbour was finished first.
20. **A step between close neighbours is shared out (6.4 to 6.6, properties 17 to 20).** Written on 2026-12-30, after the user said of 0.4.0: "platforms are not build down and/or blended properly". In test villages the fault was always the same: two houses a few blocks apart at different levels, and the higher one on a square block of ground with a sheer face. Three rules of section 6 produced it together. A margin column belonged outright to the site whose ground floor was nearest, and on a tie to the lower one, so the lower house's level held right up to the higher house's pad. The soft limit let added ground climb only one block per block away from the lower house's margin. And the share of each site came from its fade weight, which is nearly the same for two sites that are both close. What is built now:
    - **Say.** Each site has a say in a column: one over the column's distance beyond the site's pad (never less than a quarter of a block), less one over the distance at which the site's reach ends. The level and the amplitude limit of a column are the means of the sites' values weighted by their say. A column just outside one pad and three blocks from another is therefore nearly at the first pad's level, the middle of the gap is the average, and far from both the nearer still counts for more. With one site in reach nothing changes.
    - **Margins.** A margin no longer owns its columns outright. Its columns still take the full weight (no natural ground shows through in a margin), at the mixed level. Around a house with no neighbour in reach the margin is level as before.
    - **Never wall a building in.** The soft limit is gone. What remains is the hard limit, now measured from the pad: added ground climbs away from the last column of a pad at two blocks per block at most, and what is then left of a step stands as a face on the higher building's side, as section 6.6 already said for big steps.
    - **Properties.** 17 holds. 18 holds with the hard limit read as above. 19 is replaced by: between two pads with three columns between their ground floors and levels two apart, the column between is one block from each; with a step of six over five columns no riser is taller than two. 20 is replaced by: no face between the two pads is taller than `bigStep`, and a building alone above a drop still gets its bank.
    - **The layout side.** The village layout now leaves at least three blocks between the boxes of two buildings that the pack did not join, and lets neighbours differ by one block per block of that room past the first, so the shaping is asked for a slope it has the room to make. See "Village layout" in DESIGN.md.
21. **Made ground at a shore (6, 9).** Written on 2026-12-30, in the second round of the ironing pass. Surveys showed that most sheer faces of made ground stood at water: the fade of a raised building ran to the last dry column and ended there as a wall of earth, because wet columns are never changed.
    - **The shore limit.** In a dry column outside every pad, a target more than one block above the natural floor is held to the lowest, over the natural wet columns within 8 blocks, of that water's surface plus the grade times the distance. The grade is 1, or the asked height above that water divided by 8 where that is more, so the limit equals the asked height where the 8 blocks end and the slope has no face at that line. Applied after the big step (section 8, new step 6). A column of a banked site's own bank is exempt down to the bank's height.
    - **The bank (replaces the wall of 9.4 for a building partly on land).** A raising site with footings allowed, a reach of at least 11, at least one dry pad column and natural water 2 to 24 below its level within 9.5 blocks of its ground floor is banked: bank grade 1, or (level less water surface) divided by 8 where that is more. A wet column outside pads and boxes, not in or beside a kept box, gets a whole column of ground up to the bank's height where that is above its bed: the level less the grade times the distance beyond the pad down to the water line, and from there 2 down per block. Not where a dry column on the straight line to the nearest floor column has natural ground at or above the bank's height less 1.
    - **Determinism.** Both read natural columns only, so every chunk gets the same answer; property test `aColumnOfABankGetsTheSameAnswerWhicheverChunkAsks`.
    - **Open-water buildings** keep the straight base of 9.2: a sloped base there is an open question for the user.
    - **Cliffs.** A site more than 24 above the water is not banked and keeps 9.4 as the user chose it. 16 was tried first and left a house 17 above a lake with a face of 13 at its pad's edge, because the shore limit still holds the dry columns beside it down.
22. **The surface of a cut (12).** The game lays the biome's surface in a column only above a level it derives from the preliminary surface. In a column the plan cut, that level is lowered to 8 below the cut top, so deep cuts are not left as stone.
23. **The layout side, second round.** A stack's natural floor is read again at its final spot as the median of every dry column under its ground floor, and `terrain.villageMaxLift` is held against that. In the evening of neighbours' floors, a pair's pull is scaled by 4 over the gap plus 1 (never above 1). A floor on dry ground exactly one below the sea level is never set below that ground.
24. **Natural cliffs are kept (6, 8, 9; new property).** Written on 2026-12-30, in the third round, after the owner said of the second: "there are a couple cases where the ground seems overly smoothed now ... some of the cliffs facing the river ... overly smooth into the river", and proposed: "if there is ground that drops off a cliff more than 3 blocks from the edge of the structures bounding box, do not smooth that land".
    - **A cliff.** Between two consecutive columns of a line, the natural surface (water at its surface) drops by `terrain.cliffHeight` (4) or more, and the two columns after are still that much below the top. Only a drop going away from the building counts. Drops spread over two or more columns are slopes: counting them was tried and gave a different answer along every line, and ragged ground with it.
    - **Beyond a cliff.** For a site and a column outside its pads, the line runs from the ground-floor column nearest the column, moved up to 4 columns in towards the middle of its rectangle, to the column, stepping one column at a time along the longer axis. A cliff on it counts at the plain height when its foot is more than 3 blocks from the nearest member's box seen from above, and at twice the height when nearer or under the box. A column beyond a cliff gets nothing from that site in section 6 (level, weight, say, amplitude), no support of section 8 and no bank of change 21. The site's hard limit of 6.5 still applies there, so a neighbour's ground is not heaped up against the building. Pad columns are not affected.
    - **Thinning beside cut-off land.** For a column not beyond a cliff, the columns at Chebyshev distance 1 to 5 are looked at ring by ring. If one of them is beyond a cliff for the site and no cliff lies on the line from the column to it, the site's weight, say, support height above the natural floor and bank height above the bed are multiplied by distance / 6. Without this, ground made beside the "shadow" of a cliff ended in a wall along the shadow's side, where the terrain has no edge.
    - **The clifftop.** If one of those columns is beyond a cliff and a cliff does lie between, the column is on the clifftop: the site's support there is at most 3 + 2 × (distance − 1) above the natural floor, and its amplitude for a raise is cut to the same. Without this a support bank stood 8 or more blocks high on top of a 5-block cliff.
    - **The shore limit** (change 21) is infinite for a column when a cliff lies on the line from it to the water column that sets the limit.
    - **Not changed:** a rising cliff, a slope, and a shore without a cliff. Tests: `CliffTest`.
25. **Buildings in the water and deep water (9; replaces "Open-water buildings" of change 21).** The owner chose a hybrid for bases in open water: a slope near the surface, sheer below.
    - A site is banked when any member has a footing and its level is at or above the lowest water within reach (and at most 24 above), with a rim: the bank's distance is measured from the pad edge plus the site's margin width, and for these sites the distance of each wet column is reduced by 2 × (outline noise − 0.25) first. A site without a footing keeps change 21 (2 to 24 above, no rim).
    - A bank height more than 4 below the water's surface is no bank: the column stays water. This holds for every bank.
    - A wet column whose water surface equals the site's level gets a bank only for a site with a rim.
26. **The layout side, third round.** Three additions to the village layout, each after everything that was there. (a) More room on steep ground, as described in DESIGN.md: constants `TERRACE` 3, `TERRACE_REACH` 8, `MOST_ROOM` 12, `ROOM_MOVES` 12. (b) Land in sight: `LAND_IN_SIGHT` 64, shore margin 0. (c) A wider shore: `WIDEN_REACH` 32, `WIDEN_DISTANCE_COST` 4; a stack over water there is fixed at the median top of the columns under its ground floor, water included, and at least one above the highest water under it.
27. **A wider shore only for an island (26c).** Change 26 set a crowded group into the water at any shore. In the owner's test village, which stands on a mainland lake shore, that put a house two blocks out into the lake and the animal pen 30 blocks along the shore on made ground. The owner's answer had been for island villages only ("widen the island or merge with nearby land"), so the shore is now widened only when the village stands on an island too small for it:
    - **The village's land** is the dry land its centre stands on. It is read on the layout's coarse grid, a point every 4 blocks, wet as the layout reads it everywhere else (water at the surface, or ground more than one block under the sea line). Starting from the grid points under the centre group's box and up to 4 blocks beside it, where the centre stands after the whole village has come ashore, the land is followed from each dry point to its dry neighbours to the north, south, east and west, and never outside the square the village's buildings may stand in (100 blocks around the start chunk, the reach of every move in the layout). Each point counts as 16 blocks.
    - **The room the village needs** is the sum, over the groups meant for land, of the group's box widened by `BUILDING_GAP` (3) in each direction: its own ground and half the gap to each neighbour.
    - **An island too small** is land of more than 0 and less than `ISLAND_ROOM` (1.5) times that room. Buildings do not pack a shoreline without waste (the two-block shore margin, the shape of the coast), so land with just the room on paper is still too small. The count stops as soon as it reaches that much, so a mainland village reads no more land than decides it.
    - **Mainland shore:** never widened. A group that no land in reach has room for stays where it was generated, as after the second round, even when that leaves it against a neighbour. The steps before the wider shore (the nearest spot, ashore, out of the crowd, other land in sight) and more room on steep ground are unchanged and apply on every shore.
    - **Peninsula:** it counts by the land in reach. A peninsula with a mainland behind it inside the square is mainland. A spit so long and narrow that the land joined to the centre inside the square is too small for the village is treated as an island: the village cannot use land beyond its reach.
    - **A centre with no dry grid point under it** stands on no island, and no shore is widened.
    - The answer depends only on the natural heights and the generated pieces, like the rest of the layout, and is worked out once per village and only when a group comes to this last step. Measured: the owner's village has 27,088 blocks of land in reach for 8,868 of room (3.1 times), the island village at 700, -3140 has 2,496 for 2,892 (0.9 times). Tests: `VillageIslandTest`.
28. **The wide fade is 20 by default (5.3, 10.1, 13.1).** `terrain.wideSlopeRadius` was 24 until the survey of 2026-12-30, which tried 16, 18, 20, 22, 24, 28 and 32 on one seed (322 buildings): the longer the wide fade, the more made ground stood as a sheer face and the more natural cliff columns were changed, and under 20 made ground was left bare much more often. The figures are in [CLEANROOM-2026-12.md](CLEANROOM-2026-12.md), part 3. With the defaults a structure now reaches 23.5 blocks, not 27.5. A config file that names the setting keeps its value.
