# Groundwork API: surface parts

Version 2. For other mods that want to know where an underground structure can be reached from the surface, and where a village's paths and the ground around it will be: the travel network and generated roads of Milestones are the first reader.

| Version | What it added |
| --- | --- |
| 1 | `SurfacePart` and the four reading methods of `SurfaceParts`. |
| 2 | `SurfaceParts.planned` with `PlannedPart`, `VillageGround` and `ShapedGround`: the same questions, answered before the chunks exist. Everything of version 1 works as it did. |

The API is read-only and one-directional. Groundwork never calls the reader, registers no callbacks for it and knows nothing about it. It reports only the above-ground parts Groundwork itself adds (the surface entrances of trial chambers, mineshafts and strongholds, see [ENTRANCES.md](ENTRANCES.md)), not ordinary surface structures.

## Finding the API

Everything is in the package `com.thenathe.groundwork.api`. Nothing outside that package is API.

A reader that does not want a hard dependency checks first:

```java
Object version = FabricLoader.getInstance().getObjectShare().get("groundwork:surface_parts_api");
boolean available = version instanceof Integer number && number >= 1; // 2 for what version 2 added
```

The entry is put there while Groundwork initialises, so read it at or after server start, not in your own initialiser. When it is missing (no Groundwork, or a Groundwork older than this API), use only structures that are on the surface. `SurfaceParts.API_VERSION` holds the same number for readers that compile against the classes.

The version number rises by one whenever something is added. Nothing in a version is removed or changes meaning without the number rising, and such a change will be called out in `CHANGELOG.md`.

## The data

```java
public record SurfacePart(
        Identifier kind,
        Identifier structure,
        ChunkPos structureStart,
        BlockPos structureAnchor,
        BoundingBox bounds,
        BlockPos door,
        Direction doorFacing,
        Identifier design) {

    public BlockPos approach();
}
```

| Field | Meaning |
| --- | --- |
| `kind` | The entrance structure: `groundwork:entrance/trial_chambers`, `groundwork:entrance/mineshaft` or `groundwork:entrance/stronghold` (or one a data pack adds) |
| `structure` | The id of the underground structure the part belongs to, for example `minecraft:stronghold` |
| `structureStart` | The chunk the underground structure's start is stored in. Together with `structure` it names that structure start: `level.structureManager()` or the chunk's starts give you the start itself |
| `structureAnchor` | The centre of the underground structure's first piece (its starting room), at the bottom of that piece: where the way down leads |
| `bounds` | The box of the surface building, both corners included. The well and passage under it are not part of it |
| `door` | The lower block of the doorway. A player stands in this block when walking through the door |
| `doorFacing` | The horizontal direction that points out of the building through the door |
| `design` | The template that was placed, for example `groundwork:entrance/stronghold/castle` |

`approach()` is `door.relative(doorFacing)`: the block just outside the door, where a road should end. Its y is the door's y, which is the level Groundwork shapes the ground to. With Groundwork's terrain pass switched off the natural ground there can be a little higher or lower.

All positions are world block positions in the level the part was asked for. The record is immutable and holds no reference into the world.

## Reading

```java
public final class SurfaceParts {
    public static final int API_VERSION = 2;

    public static List<SurfacePart> all(ServerLevel level);
    public static List<SurfacePart> within(ServerLevel level, BoundingBox area);
    public static Optional<SurfacePart> of(ServerLevel level, Identifier structure, ChunkPos structureStart);
    public static long revision(ServerLevel level);

    // since version 2
    public static List<PlannedPart> planned(ServerLevel level, ChunkPos first, ChunkPos last, Predicate<Identifier> kinds);
}
```

- `all` returns every surface part known in that level.
- `within` returns the parts whose `bounds` overlap the area in x and z. The area's y range is ignored.
- `of` returns the part of one underground structure start, or empty when it has none (not an entrance kind, skipped for water or depth, switched off, or not known yet).
- `revision` is a number that grows whenever a part is added in that level. Keep the last value you saw and read again only when it has changed.

The lists are immutable snapshots in no particular order. The first four methods answer from memory: they never load or generate a chunk and are cheap enough to call every tick, though `revision` is the intended way to poll. Call them on the server thread.

## When a part becomes known

A part is known from the moment the game creates the underground structure's start, which happens when a chunk within 8 chunks of it is first generated. That is before the building's own chunk has terrain, so a part can be listed while its blocks do not exist yet. Its position is final from then on: the building will be placed exactly there when its chunks generate.

Parts are remembered across restarts in a file of their own in the dimension's data folder (`data/groundwork_surface_parts.dat`), and are read again from each chunk that loads. Only structures whose starts were created with a Groundwork that has this API are listed: entrances cannot appear in chunks generated before, so nothing is missing for them.

A part is never removed, also not when the building is later destroyed by players, since nothing watches the blocks.

## Before the chunks exist (version 2)

What Groundwork builds depends only on the seed, the generator, the data packs and the config, so it can be asked ahead of generation. These three answer the same on every run, on any thread and in any order, C2ME or not. They load no chunk and change nothing in the world. Read them from your own worker threads, not from the server thread, and keep the answers. All of them can be asked once the level exists.

They answer with the settings and data packs of now. In land that was generated by an older version or with other settings, something else may stand there, or nothing: entrances never appear in old chunks. Leave land alone that already exists, or check with `of`, which only knows what was really made.

### Entrances

```java
List<PlannedPart> parts = SurfaceParts.planned(level, first, last, kind -> kind.equals(wanted));

public record PlannedPart(SurfacePart part, StructureStart start) {}
```

`planned` gives the part of every underground structure whose start lies in the rectangle of chunks from `first` to `last`, both included. `part` is exactly what `of` gives once the start exists. A building can stand up to 7 chunks from the chunk its structure starts in, so for the buildings in an area ask for 7 chunks more on every side.

Kinds the predicate refuses cost nothing. Each structure found costs about 10 to 60 ms, since it is put together the way generation would. Asking again is cheap while it is among the last 2048 of its world, and those left out by `oneIn` cost next to nothing.

`start` is a structure start of the building alone, for `ShapedGround`. It is a copy and must not be put into the world.

### Villages

```java
Optional<VillageGround> village = VillageGround.of(level, start);

public record VillageGround(List<BoundingBox> buildings, List<BoundingBox> paths, List<PathEnd> pathEnds) {
    public record PathEnd(BlockPos pos, Direction out) {}
}
```

Give it the structure start of a village, from a chunk or from `StructureSet.tryGenerateStartInChunk`, which Groundwork lays out just as in generation. It is empty when Groundwork laid no paths there: not a village, a village it left alone, or the layout is switched off. The game's own pieces are right in that case.

| Field | Meaning |
| --- | --- |
| `buildings` | The box of every piece that isn't a path |
| `paths` | Flat strips that together cover exactly the columns of the paths |
| `pathEnds` | Where a road from outside can meet a path. `pos` is where someone standing on the path has their feet, `out` points away from the village, and straight ahead a lane five blocks wide is dry and free of the village. The ends on one side are at least 12 blocks apart, and the path goes on level behind them unless no end of the village does. There can be none |

A road should come in against `out` and end on the block at `pos.relative(out)` or on `pos` itself, at that height.

### The ground

```java
ShapedGround ground = ShapedGround.around(level, starts);
boolean differs = ground.reaches(chunk);
int top = ground.top(x, z);
```

The y of the topmost solid block as Groundwork will shape it around those structures, under any water. Pass every start that can reach the area, villages and planned entrances alike: ground between close neighbours is made for both together. Where `reaches` is false the generator's natural ground stands. Caves and carvers are not known to it. An object is for one thread; make one for each piece of work.

## Listing them in game

`/groundwork entrances` lists the surface parts within 256 blocks of where you stand (kind, structure, door and facing), and `/groundwork entrances <radius>` any other radius up to 4096. It needs operator permission.

## Structure role tags

A mod or data pack that knows what one of its structures is can tell Groundwork with a structure tag, with no code and without the user's config. There is one tag per role, and each means the same as `role` under `structures.overrides` in `config/groundwork.json`:

| Tag | Role | What Groundwork does |
| --- | --- | --- |
| `#groundwork:role/village` | `village` | Laid out and shaped as a village: several separate buildings on shared ground |
| `#groundwork:role/land` | `land` | Shaped as a building on land, whatever the water and height checks would say |
| `#groundwork:role/floating` | `floating` | Built on the water: keeps its water and gets no ground |
| `#groundwork:role/submerged` | `submerged` | Built under water: settled on the bed, everything else stays water |
| `#groundwork:role/skip` | `skip` | Left completely alone |

The files are `data/groundwork/tags/worldgen/structure/role/<role>.json`. Groundwork ships all five empty, so they always exist. Mark entries for structures that may not be installed as optional (`{"id": "othermod:dock", "required": false}`).

Order of authority, strongest first:

1. A `role` in the user's overrides. `"role": "auto"` there sends a tagged structure back to the automatic checks.
2. A role tag. A structure in more than one takes the first of `skip`, `submerged`, `floating`, `village`, `land`.
3. Groundwork's automatic checks: `#minecraft:village`, the settlement test, water and height.

A structure the user excluded (`structures.exclude`) stays excluded whatever it is tagged. A village structure that only lacks the game's own tag is better added to `#minecraft:village`, which every other mod reads too. `/groundwork info` names the tag when a role came from one.
