package com.thenathe.groundwork.terrain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The target surface: what the ground around a set of structures should be, column by column.
 *
 * <p>It is a plain function of the structures' shapes, the natural columns and one noise value per column, all in
 * world coordinates. It reads no blocks, and all it keeps is the natural water of the tiles it asked about, so a
 * column gets the same answer whichever chunk asks, and the village layout and the unit tests can ask without a
 * chunk at all. One object is used from one thread.
 *
 * <p>In one column the rules apply in a fixed order, and a rule further up is never undone by one further down:
 * natural water, then the boxes of buildings and kept pieces, then a building's pad, then the margin and the blend
 * between buildings, then the built-up ground beside a big step, then the shore and the final limits.
 */
public final class TerrainShape {
    /** A fade is shortened by up to this share where the outline noise is high and the outline is at its roughest. */
    private static final double ROUGH_OUTLINE_SHARE = 0.3;
    /** The bank built up beside a big step falls away from the building at one block per block. */
    private static final double SUPPORT_GRADE = 1.0;
    /**
     * No building is walled in by ground made for a neighbour: added ground climbs away from the last column of a
     * building's pad at two per block at most. Steeper is a wall in all but name, and what is then left of a step
     * stands as a face on the higher building's side.
     */
    private static final double HARD_GRADE = 2.0;
    /** The say of a building right at its pad's edge, where the distance beyond the pad would be nothing. */
    private static final double NEAREST_PAD = 0.25;
    /** Soil is about four blocks deep; one more keeps a cave roof from opening into a pit beside a house. */
    private static final int SOLID_UNDER_CUT = 5;
    /** The top blocks of natural ground left under an upper building's floor when the space below is cleared. */
    private static final int KEPT_UNDER_UPPER = 2;
    /** How far from a ground-floor column the pad reaches: the ring of eight neighbours. */
    private static final double PAD_REACH = 1.5;
    /** The amplitude limit of a building that has no site of its own. */
    private static final double LEAST_AMPLITUDE = 3.0;
    /**
     * Made ground climbs away from natural water at one block per block at most, so it meets a shore as a slope a
     * player can walk up and never as a wall standing in the lake.
     */
    private static final double SHORE_GRADE = 1.0;
    /** Water further off than this has no say: by then the ground may stand as high as any building asks. */
    private static final int SHORE_REACH = StructureShape.BANK_REACH;
    /** Under the water a bank falls twice as fast, so no more of the lake is filled than its slope needs. */
    private static final double UNDERWATER_GRADE = 2.0;
    /** How far under the water's surface a bank is carried on. Where the bed lies deeper the lake is left as it is. */
    private static final int BANK_DEEPEST = 4;
    /** How much the level ground around a building in the water varies in width: from half a block less to this much more. */
    private static final double RIM_UNEVEN = 2.0;
    /** A cliff farther than this from a building's box is kept at the plain cliff height; a nearer one has to be taller. */
    private static final double CLIFF_CLEAR = 3.0;
    /** How many times the cliff height a cliff right beside or under a building has to be before it is kept. */
    private static final int NEAR_CLIFF_FACTOR = 2;
    /** How far in under a ground floor a cliff is still looked for: a building may stand out over the edge. */
    private static final int CLIFF_BEHIND = 4;
    /**
     * How far beside the land below a cliff a building's ground is thinned out. The cliff itself is an edge the
     * terrain made; where the ground beside it carries on level, what was made must run out and not end in a wall.
     */
    private static final int CLIFF_TAPER = 5;
    /** The most a building raises the column at the top edge of a cliff, and how much more for every block back from it. */
    private static final double CLIFFTOP_RAISE = 3.0;
    private static final double CLIFFTOP_GRADE = 2.0;
    private static final byte OPEN = 1;
    private static final byte BEYOND = 2;

    private final List<Building> buildings;
    private final List<Site> sites;
    private final List<Box> keptBoxes;
    private final NaturalGround ground;
    private final OutlineNoise noise;
    private final StructureShape.World world;
    /** The natural water of the tiles asked for so far; null for a tile without any. */
    private final Map<Long, int[]> waterTiles = new HashMap<>();
    private final Map<Long, int[]> surfaceTiles = new HashMap<>();
    /** For every site, which columns of its reach lie beyond a cliff, as far as that has been asked. */
    private final Map<Site, byte[]> beyondCliffs = new IdentityHashMap<>();
    private long lastSurfaceKey;
    private int[] lastSurfaceTile;

    private TerrainShape(List<Building> buildings, List<Site> sites, List<Box> keptBoxes, NaturalGround ground, OutlineNoise noise,
                         StructureShape.World world) {
        this.buildings = buildings;
        this.sites = sites;
        this.keptBoxes = keptBoxes;
        this.ground = ground;
        this.noise = noise;
        this.world = world;
    }

    public static TerrainShape of(Collection<StructureShape> structures, NaturalGround ground, OutlineNoise noise, StructureShape.World world) {
        List<Building> buildings = new ArrayList<>();
        List<Site> sites = new ArrayList<>();
        List<Box> keptBoxes = new ArrayList<>();
        for (StructureShape structure : structures) {
            buildings.addAll(structure.buildings());
            sites.addAll(structure.sites());
            keptBoxes.addAll(structure.keptBoxes());
        }
        // One order for every chunk, so sums and ties come out the same wherever a column is asked from.
        buildings.sort(Building::compareOrder);
        sites.sort((a, b) -> a.first().compareOrder(b.first()));
        return new TerrainShape(buildings, sites, keptBoxes, ground, noise, world);
    }

    /** The same shape with only what can matter inside an area, in the same order. */
    public TerrainShape near(Rect area) {
        List<Building> buildings = new ArrayList<>();
        for (Building building : this.buildings) {
            boolean joined = building.shoreJoin() != null && building.shoreJoin().bounds().intersects(area);
            if (joined || building.box().area().intersects(area) || building.floorBounds().grown(1).intersects(area)) {
                buildings.add(building);
            }
        }
        List<Site> sites = new ArrayList<>();
        for (Site site : this.sites) {
            if (site.reach().intersects(area)) {
                sites.add(site);
            }
        }
        List<Box> keptBoxes = new ArrayList<>();
        for (Box box : this.keptBoxes) {
            if (box.area().grown(1).intersects(area)) {
                keptBoxes.add(box);
            }
        }
        return new TerrainShape(buildings, sites, keptBoxes, this.ground, this.noise, this.world);
    }

    /** True when no column can be changed. */
    public boolean isEmpty() {
        return this.buildings.isEmpty() && this.sites.isEmpty();
    }

    /** The y of the top solid block the shaping leaves in a column. */
    public int surface(int x, int z) {
        return this.column(x, z).top();
    }

    public ColumnShape column(int x, int z) {
        NaturalHeights.Column natural = this.ground.at(x, z);
        Building pad = this.padAt(x, z);
        if (natural.isWet()) {
            return this.wetColumn(x, z, natural, pad);
        }
        int floor = natural.floor();

        // The owner of the column: the lowest building whose box covers it. A pocket only owns the space of its box
        // where the hill really lies over it; where it does not, it is open to the sky like any building.
        Building owner = null;
        Building pocket = null;
        for (Building building : this.buildings) {
            if (!building.box().covers(x, z)) {
                continue;
            }
            if (building.pocket() && floor > building.box().maxY() + 1) {
                pocket = pocket == null ? building : pocket;
            } else if (owner == null) {
                owner = building;
            }
        }
        if (pad != null && pad == pocket) {
            pad = null;
        }
        Building upper = owner == null ? null : this.padAbove(x, z, owner);
        if (upper != null && floor >= upper.level()) {
            return this.upperOverLower(x, z, floor, upper, owner);
        }
        if (pad != null && pad == upper) {
            // Nothing is added over the lower building: this part of the upper one reaches over it.
            pad = null;
        }

        double target;
        boolean mayRaise;
        boolean mayCut;
        if (pad != null) {
            target = pad.level();
            mayRaise = pad.structure().raises();
            // Clearing a building's own box is what the game's shaping would have done for it, cuts or no cuts.
            mayCut = pad.structure().traits().cutHills() || pad.box().covers(x, z);
        } else {
            Blend blend = this.blend(x, z, floor, owner);
            target = blend.target;
            mayRaise = blend.mayRaise;
            mayCut = blend.mayCut;
        }
        if ((target > floor && !mayRaise) || (target < floor && !mayCut)) {
            target = floor;
        }
        if (owner != null) {
            // No ground of any building stands above the owner's level inside its box, natural ground included.
            target = Math.min(target, owner.level());
        }
        if (target > floor) {
            target = Math.max(floor, Math.min(target, this.keptCeilingAt(x, z)));
        }
        if (target < floor) {
            if (pocket != null) {
                target = Math.max(target, pocket.box().maxY() + KEPT_UNDER_UPPER);
            }
            target = Math.min(floor, Math.max(target, this.waterGuard(x, z)));
        }
        int top = (int) Math.floor(Math.clamp(target, this.world.minY() + 1, this.world.maxY() - 1) + 0.5);

        int solidFrom = ColumnShape.NOTHING;
        int clearTo = ColumnShape.NOTHING;
        if (pad != null && top == pad.level() && mayRaise) {
            // A whole column under the pad, however deep the drop, and on down through any cave.
            solidFrom = Math.min(floor + 1, top - pad.structure().settings().maxUnderfillDepth());
        } else if (top > floor) {
            solidFrom = floor + 1;
        } else if (top < floor) {
            solidFrom = top - SOLID_UNDER_CUT;
        }
        if (top < floor) {
            clearTo = natural.surface();
        }
        if (pocket == null) {
            return this.finished(floor, top, solidFrom, clearTo, ColumnShape.NOTHING, ColumnShape.NOTHING, ColumnShape.NOTHING);
        }
        // The pocket's space under the hill. Under another building's floor it stops two blocks short.
        int roomTo = pocket.box().maxY();
        if (pad != null && pad.level() > pocket.level()) {
            roomTo = Math.min(roomTo, pad.level() - KEPT_UNDER_UPPER);
        }
        int floorDepth = pocket.onPad(x, z) ? pocket.structure().settings().maxUnderfillDepth() : SOLID_UNDER_CUT;
        return this.finished(floor, top, solidFrom, clearTo, pocket.level() + 1, roomTo, pocket.level() - floorDepth);
    }

    private ColumnShape finished(int floor, int top, int solidFrom, int clearTo, int roomFrom, int roomTo, int roomFloorFrom) {
        if (roomFrom != ColumnShape.NOTHING && roomTo < roomFrom) {
            roomFrom = ColumnShape.NOTHING;
            roomTo = ColumnShape.NOTHING;
            roomFloorFrom = ColumnShape.NOTHING;
        }
        if (solidFrom != ColumnShape.NOTHING) {
            // Ground made for the surface never fills the room under it, and nothing reaches below the world.
            int lowest = roomTo != ColumnShape.NOTHING ? Math.max(roomTo + 1, this.world.minY()) : this.world.minY();
            solidFrom = Math.max(solidFrom, lowest);
        }
        if (roomFloorFrom != ColumnShape.NOTHING) {
            roomFloorFrom = Math.max(roomFloorFrom, this.world.minY());
        }
        return new ColumnShape(floor, top, solidFrom, clearTo, roomFrom, roomTo, roomFloorFrom, false, false);
    }

    /**
     * Natural water is left exactly as it is, with two exceptions: the footing under a strayed building's pad and
     * the one strip that joins an island building to the shore.
     */
    private ColumnShape wetColumn(int x, int z, NaturalHeights.Column natural, @Nullable Building pad) {
        int floor = natural.floor();
        if (pad != null) {
            boolean ownSpace = !this.inAnotherBox(pad, x, z);
            if (pad.footings() && ownSpace && pad.level() > floor && this.keptCeilingAt(x, z) >= pad.level()) {
                return footing(floor, pad.level());
            }
            return ownSpace && pad.structure().traits().village() ? ColumnShape.gameSupport(floor) : ColumnShape.untouched(floor);
        }
        for (Building building : this.buildings) {
            Integer top = building.shoreJoin() == null ? null : building.shoreJoin().topAt(x, z);
            if (top != null && top > floor && !this.inAnotherBox(null, x, z) && this.keptCeilingAt(x, z) >= top) {
                return footing(floor, top);
            }
        }
        int bank = this.bankTop(x, z, natural);
        if (bank > floor && !this.inAnotherBox(null, x, z) && !this.besideKeptBox(x, z)) {
            return footing(floor, bank);
        }
        return ColumnShape.untouched(floor);
    }

    /**
     * The top of the bank in a water column beside a building on the shore or in the water, or less than the bed
     * where there is none. A bank falls from the edge of the pad to the water line, and from there on at twice the
     * grade to the bed or to four blocks under the surface, whichever comes first, so the ground a building stands
     * on ends in a slope into the lake and not in a face over it, and deep water keeps its depth.
     */
    private int bankTop(int x, int z, NaturalHeights.Column natural) {
        double top = Double.NEGATIVE_INFINITY;
        for (Site site : this.sites) {
            // A floor level with the water has a bank only in open water, where its doorstep is the island.
            boolean awash = site.level() < natural.surface() || site.level() == natural.surface() && site.bankRim() == 0;
            if (!site.banked() || !site.reach().contains(x, z) || awash) {
                continue;
            }
            // The doorstep of a building in the water is wider in places and narrower in others, like a shore.
            double unevenRim = site.bankRim() > 0 ? RIM_UNEVEN * (this.noise.at(x, z) - 0.25) : 0.0;
            double height = bankAt(site, site.distance(x, z) - unevenRim, natural.surface());
            if (height <= Math.max(top, natural.floor()) || this.behindNaturalShore(site, x, z)) {
                continue;
            }
            height = natural.floor() + (height - natural.floor()) * this.cliffSay(site, x, z).share();
            if (height < natural.surface() - BANK_DEEPEST) {
                // Deep water is not filled in: the bank stops as a ledge a little under the surface.
                continue;
            }
            if (height > Math.max(top, natural.floor())) {
                top = height;
            }
        }
        return top == Double.NEGATIVE_INFINITY ? ColumnShape.NOTHING : (int) Math.floor(top + 0.5);
    }

    /**
     * True when natural ground as high as the bank stands between a water column and the building: a cliff the
     * terrain made itself. The lake below it is left alone; a bank is only for a shore the shaping built up.
     */
    private boolean behindNaturalShore(Site site, int x, int z) {
        int[] nearest = site.nearestFloorColumn(x, z);
        int steps = Math.max(Math.abs(nearest[0] - x), Math.abs(nearest[1] - z));
        for (int step = 1; step < steps; step++) {
            int betweenX = x + Math.round((nearest[0] - x) * step / (float) steps);
            int betweenZ = z + Math.round((nearest[1] - z) * step / (float) steps);
            NaturalHeights.Column between = this.ground.at(betweenX, betweenZ);
            double distance = site.distance(betweenX, betweenZ);
            if (distance <= PAD_REACH) {
                return false;
            }
            if (!between.isWet() && between.floor() >= bankAt(site, distance, between.surface()) - 1.0) {
                return true;
            }
        }
        return false;
    }

    /**
     * What natural cliffs leave of a site's shaping in a column.
     *
     * @param share nothing beyond a cliff, all of it away from one, and a part that grows with the distance beside
     *              the land a cliff cuts off, so that what was made runs out there and does not end in a wall
     * @param raise the most the site may raise the column: little at the top edge of a cliff and more for every
     *              block back from it, so that the ground on a clifftop is not heaped up into a wall above the face
     */
    private record CliffSay(double share, double raise) {
        static final CliffSay ALL = new CliffSay(1.0, Double.POSITIVE_INFINITY);
        static final CliffSay NOTHING = new CliffSay(0.0, 0.0);
    }

    private CliffSay cliffSay(Site site, int x, int z) {
        int cliff = site.structure().settings().cliffHeight();
        if (cliff <= 0) {
            return CliffSay.ALL;
        }
        if (this.beyondCliff(site, x, z, cliff)) {
            return CliffSay.NOTHING;
        }
        double raise = Double.POSITIVE_INFINITY;
        for (int distance = 1; distance <= CLIFF_TAPER; distance++) {
            boolean beside = false;
            boolean above = false;
            for (int along = -distance; along <= distance; along++) {
                for (int side = 0; side < 4; side++) {
                    if (side >= 2 && Math.abs(along) == distance) {
                        continue;
                    }
                    int otherX = side == 0 || side == 1 ? x + along : side == 2 ? x - distance : x + distance;
                    int otherZ = side == 0 ? z - distance : side == 1 ? z + distance : z + along;
                    if (!this.beyondCliff(site, otherX, otherZ, cliff)) {
                        continue;
                    }
                    // Land that can only be reached down a sheer drop is not beside the column: the cliff is the edge.
                    if (this.cliffBetween(x, z, otherX, otherZ, cliff, null)) {
                        above = true;
                    } else {
                        beside = true;
                    }
                }
            }
            if (above && raise == Double.POSITIVE_INFINITY) {
                raise = CLIFFTOP_RAISE + CLIFFTOP_GRADE * (distance - 1);
            }
            if (beside) {
                return new CliffSay(distance / (CLIFF_TAPER + 1.0), raise);
            }
        }
        return raise == Double.POSITIVE_INFINITY ? CliffSay.ALL : new CliffSay(1.0, raise);
    }

    /**
     * True when a natural cliff lies between a site's building and a column, so that the column is the land or the
     * water below it. The line runs from a little way in under the ground floor, since a building may stand out
     * over the edge. A cliff more than three blocks out counts at the plain height; one beside or under the
     * building, where the pad has to be built down anyway, only at twice that.
     */
    private boolean beyondCliff(Site site, int x, int z, int cliff) {
        Rect reach = site.reach();
        if (!reach.contains(x, z)) {
            return false;
        }
        int width = reach.maxX() - reach.minX() + 1;
        byte[] known = this.beyondCliffs.computeIfAbsent(site, asked -> new byte[width * (reach.maxZ() - reach.minZ() + 1)]);
        int index = (z - reach.minZ()) * width + x - reach.minX();
        if (known[index] == 0) {
            int[] from = site.floorColumnBehind(x, z, CLIFF_BEHIND);
            known[index] = this.cliffBetween(from[0], from[1], x, z, cliff, site) ? BEYOND : OPEN;
        }
        return known[index] == BEYOND;
    }

    /**
     * True when the natural surface drops as a cliff somewhere on the straight line from one column to another:
     * by the cliff height from one column to the next, and stays down for two columns more. A slope, however
     * steep, is no cliff: it reads differently along every line, and ground shaped by it would come out ragged.
     * Only drops on the way out count, so a house dug into the foot of a cliff still has its cut, and a hole one
     * column wide hides nothing behind it.
     *
     * @param site the site whose nearness makes a cliff count only at twice the height, or null for none
     */
    private boolean cliffBetween(int fromX, int fromZ, int toX, int toZ, int cliff, @Nullable Site site) {
        int steps = Math.max(Math.abs(toX - fromX), Math.abs(toZ - fromZ));
        if (steps == 0) {
            return false;
        }
        float stepX = (toX - fromX) / (float) steps;
        float stepZ = (toZ - fromZ) / (float) steps;
        // Two columns past the last one are read as well, to see that a drop at it stays down.
        int[] surfaces = new int[steps + 3];
        for (int step = 0; step < surfaces.length; step++) {
            surfaces[step] = this.surfaceAt(fromX + Math.round(stepX * step), fromZ + Math.round(stepZ * step));
        }
        for (int step = 1; step <= steps; step++) {
            int top = surfaces[step - 1];
            int drop = top - surfaces[step];
            if (drop < cliff) {
                continue;
            }
            int needed = cliff;
            if (site != null && site.boxDistance(fromX + Math.round(stepX * step), fromZ + Math.round(stepZ * step)) <= CLIFF_CLEAR) {
                needed = cliff * NEAR_CLIFF_FACTOR;
            }
            if (drop >= needed && top - surfaces[step + 1] >= needed && top - surfaces[step + 2] >= needed) {
                return true;
            }
        }
        return false;
    }

    /** The natural surface of a column, water surface where it is wet, read a tile at a time. */
    private int surfaceAt(int x, int z) {
        int tile = NaturalGround.WATER_TILE;
        int tileX = x & -tile;
        int tileZ = z & -tile;
        long key = (long) tileX << 32 | (tileZ & 0xFFFFFFFFL);
        if (this.lastSurfaceTile == null || key != this.lastSurfaceKey) {
            int[] surfaces = this.surfaceTiles.get(key);
            if (surfaces == null) {
                surfaces = this.ground.surfacesOf(tileX, tileZ);
                this.surfaceTiles.put(key, surfaces);
            }
            this.lastSurfaceKey = key;
            this.lastSurfaceTile = surfaces;
        }
        return this.lastSurfaceTile[(z - tileZ) * tile + x - tileX];
    }

    /** The height of a site's bank at a distance from its ground floor, over water with the given surface. */
    private static double bankAt(Site site, double distance, int waterSurface) {
        double beyondPad = Math.max(0.0, distance - PAD_REACH - site.bankRim());
        double toTheWater = (site.level() - waterSurface) / site.bankGrade();
        if (beyondPad <= toTheWater) {
            return site.level() - site.bankGrade() * beyondPad;
        }
        return waterSurface - UNDERWATER_GRADE * (beyondPad - toTheWater);
    }

    /**
     * The highest that made ground may stand in a dry column because of the natural water near it: the water's
     * surface and one block more for every block of distance. Ground that is asked to stand more than the reach
     * above the water climbs faster instead, by as much as brings it to the asked height where the reach ends, so
     * the slope from the shore runs into the ground behind it and never stops at a face. Infinite where no water
     * is within reach, and on top of a cliff over the water: that ground is no shore, and what is made on it ends
     * at the cliff's edge.
     *
     * @param asked the height the column would get without the water
     * @param cliff the height of a natural cliff that is kept, or 0 for none
     */
    private double shoreLimit(int x, int z, double asked, int cliff) {
        int tile = NaturalGround.WATER_TILE;
        double limit = Double.POSITIVE_INFINITY;
        int limitingX = 0;
        int limitingZ = 0;
        for (int tileZ = (z - SHORE_REACH) & -tile; tileZ <= z + SHORE_REACH; tileZ += tile) {
            for (int tileX = (x - SHORE_REACH) & -tile; tileX <= x + SHORE_REACH; tileX += tile) {
                int[] water = this.waterOf(tileX, tileZ);
                if (water == null) {
                    continue;
                }
                for (int nearZ = Math.max(tileZ, z - SHORE_REACH); nearZ <= Math.min(tileZ + tile - 1, z + SHORE_REACH); nearZ++) {
                    for (int nearX = Math.max(tileX, x - SHORE_REACH); nearX <= Math.min(tileX + tile - 1, x + SHORE_REACH); nearX++) {
                        int surface = water[(nearZ - tileZ) * tile + nearX - tileX];
                        int squared = (nearX - x) * (nearX - x) + (nearZ - z) * (nearZ - z);
                        if (surface == NaturalGround.DRY || squared > SHORE_REACH * SHORE_REACH) {
                            continue;
                        }
                        double grade = Math.max(SHORE_GRADE, (asked - surface) / SHORE_REACH);
                        double here = surface + grade * Math.sqrt(squared);
                        if (here < limit) {
                            limit = here;
                            limitingX = nearX;
                            limitingZ = nearZ;
                        }
                    }
                }
            }
        }
        if (limit < asked && cliff > 0 && this.cliffBetween(x, z, limitingX, limitingZ, cliff, null)) {
            return Double.POSITIVE_INFINITY;
        }
        return limit;
    }

    /** The natural water of a tile, or null where it has none; asked of the ground once per tile. */
    private int[] waterOf(int tileX, int tileZ) {
        long key = (long) tileX << 32 | (tileZ & 0xFFFFFFFFL);
        if (!this.waterTiles.containsKey(key)) {
            this.waterTiles.put(key, this.ground.waterOf(tileX, tileZ));
        }
        return this.waterTiles.get(key);
    }

    /** A whole column of ground from the lake bed up, in place of the water. */
    private static ColumnShape footing(int floor, int top) {
        return new ColumnShape(floor, top, floor + 1, ColumnShape.NOTHING, ColumnShape.NOTHING, ColumnShape.NOTHING, ColumnShape.NOTHING, true, false);
    }

    /**
     * A pad column of an upper building inside the box of a lower one, where the hill between them is thick enough
     * to carry the upper floor. The lower building's space is cleared up to two blocks under that floor.
     */
    private ColumnShape upperOverLower(int x, int z, int floor, Building upper, Building lower) {
        int top = upper.level();
        boolean cutAbove = floor > top && top >= this.waterGuard(x, z);
        if (floor > top && !cutAbove) {
            top = floor;
        }
        int roomTo = upper.level() - KEPT_UNDER_UPPER;
        int floorDepth = lower.onPad(x, z) ? lower.structure().settings().maxUnderfillDepth() : SOLID_UNDER_CUT;
        return this.finished(floor, top, roomTo + 1, cutAbove ? floor : ColumnShape.NOTHING, lower.level() + 1, roomTo, lower.level() - floorDepth);
    }

    private record Blend(double target, boolean mayRaise, boolean mayCut) {
    }

    /** A height a site asks for above the natural floor, cut down to the share of it the column gets. */
    private static double thinned(double height, int floor, double share) {
        return height > floor ? floor + (height - floor) * share : height;
    }

    /**
     * The surface outside every pad. Around one building it is the margin at the building's level and beyond it the
     * fade, carried on top of the natural hills and dips. Where several buildings are near, their levels are mixed,
     * each counting by how near its pad is, so the ground between two pads runs evenly from one level to the other
     * and a step between close neighbours is shared out over the columns between them.
     */
    private Blend blend(int x, int z, int floor, @Nullable Building owner) {
        boolean inMargin = false;
        Site strongest = null;
        double strongestSay = 0.0;
        double untouchedShare = 1.0;
        double says = 0.0;
        double levels = 0.0;
        double amplitudes = 0.0;
        double hardLimit = Double.POSITIVE_INFINITY;
        double support = Double.NEGATIVE_INFINITY;
        double bank = Double.NEGATIVE_INFINITY;
        double outline = Double.NaN;
        int keptCliff = 0;

        for (Site site : this.sites) {
            if (!site.reach().contains(x, z)) {
                continue;
            }
            double distance = site.distance(x, z);
            if (distance - site.marginWidth() - 0.5 >= site.fadeLength() && !site.banked()) {
                continue;
            }
            keptCliff = Math.max(keptCliff, site.structure().settings().cliffHeight());
            CliffSay cliffSay = this.cliffSay(site, x, z);
            double share = cliffSay.share();
            if (site.banked() && share > 0.0) {
                bank = Math.max(bank, thinned(site.level() - site.bankGrade() * Math.max(0.0, distance - PAD_REACH - site.bankRim()), floor, share));
            }
            double excess = Math.max(0.0, distance - site.marginWidth() - 0.5);
            double fadeLength = site.fadeLength();
            if (excess >= fadeLength) {
                continue;
            }
            hardLimit = Math.min(hardLimit, site.level() + FadeCurve.bank(HARD_GRADE, distance - 1.0, site.marginWidth() - 0.5 + fadeLength));
            if (share <= 0.0) {
                // The land below a cliff is not this building's to shape: its ground stops at the edge. A
                // neighbour's ground still may not be heaped up against it there.
                continue;
            }
            if (site.structure().raises()) {
                double bigStep = site.structure().settings().bigStep();
                double asked = thinned(site.level() - bigStep - FadeCurve.bank(SUPPORT_GRADE, Math.max(0.0, excess - 1.0), fadeLength), floor, share);
                support = Math.max(support, Math.min(asked, floor + cliffSay.raise()));
            }
            double localFade = fadeLength;
            if (excess > 0.0) {
                if (Double.isNaN(outline)) {
                    outline = this.noise.at(x, z);
                }
                localFade = fadeLength * (1.0 - ROUGH_OUTLINE_SHARE * site.structure().settings().outlineRoughness() * outline);
                if (excess >= localFade) {
                    continue;
                }
                untouchedShare *= 1.0 - share * FadeCurve.weight(excess / localFade, site.structure().traits().slopeCurve());
            } else if (share < 1.0) {
                untouchedShare *= 1.0 - share;
            } else {
                inMargin = true;
            }
            // A site's say falls with the distance beyond its pad and is nothing where its fade ends. Sites come
            // lowest first, so of two with the same say the lower one decides about cutting and raising.
            double beyondPad = Math.max(NEAREST_PAD, distance - PAD_REACH);
            double farthest = site.marginWidth() + 0.5 - PAD_REACH + localFade;
            double say = share * (1.0 / beyondPad - 1.0 / farthest);
            if (say <= 0.0) {
                continue;
            }
            says += say;
            levels += say * site.level();
            amplitudes += say * (site.level() > floor ? Math.min(site.amplitudeLimit(), cliffSay.raise()) : site.amplitudeLimit());
            if (say > strongestSay) {
                strongest = site;
                strongestSay = say;
            }
        }

        double level;
        double weight;
        double amplitude;
        StructureShape decides;
        if (owner != null) {
            // A building owns the columns of its box: under its eaves the ground is its own, never a neighbour's.
            level = owner.level();
            weight = 1.0;
            amplitude = owner.site() != null ? owner.site().amplitudeLimit() : LEAST_AMPLITUDE;
            decides = owner.structure();
        } else if (strongest != null) {
            level = levels / says;
            weight = inMargin ? 1.0 : 1.0 - untouchedShare;
            amplitude = amplitudes / says;
            decides = strongest.structure();
        } else {
            level = floor;
            weight = 0.0;
            amplitude = 0.0;
            decides = null;
        }
        double target = floor + Math.clamp(level - floor, -amplitude, amplitude) * weight;
        if (target > floor) {
            target = Math.max(floor, Math.min(target, hardLimit));
        }
        boolean supported = owner == null && support > target;
        if (supported) {
            // Beside a drop taller than the big step the ground is built up, as a bank in place of a pier.
            target = Math.max(target, Math.min(support, hardLimit));
        }
        if (target > floor + 1.0) {
            // By the water made ground comes down to the shore, except along a building's own bank into the lake.
            double shore = this.shoreLimit(x, z, target, keptCliff);
            if (shore < target) {
                target = Math.max(floor, Math.max(shore, Math.min(target, bank)));
            }
        }
        if (supported) {
            return new Blend(target, true, decides == null || decides.traits().cutHills());
        }
        return new Blend(target, decides != null && decides.raises(), decides != null && decides.traits().cutHills());
    }

    /** The building on whose pad a column lies: the nearest ground floor, and of equally near ones the lowest. */
    private @Nullable Building padAt(int x, int z) {
        Building nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (Building building : this.buildings) {
            if (!building.onPad(x, z)) {
                continue;
            }
            int distance = building.piece().floorDistanceSquared(x, z);
            if (distance < nearestDistance) {
                nearest = building;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    /** The lowest building above the owner of a column whose pad covers the column too. */
    private @Nullable Building padAbove(int x, int z, Building owner) {
        for (Building building : this.buildings) {
            if (building != owner && building.level() > owner.level() && building.onPad(x, z)) {
                return building;
            }
        }
        return null;
    }

    private boolean inAnotherBox(@Nullable Building self, int x, int z) {
        for (Building building : this.buildings) {
            if (building != self && building.box().covers(x, z)) {
                return true;
            }
        }
        return false;
    }

    /** A boat, a pier or a hut on posts keeps the water under it and in the block around it: no bank reaches there. */
    private boolean besideKeptBox(int x, int z) {
        for (Box box : this.keptBoxes) {
            if (box.area().grown(1).contains(x, z)) {
                return true;
            }
        }
        return false;
    }

    /** No ground is raised above the block below a kept piece's box: a hut on posts keeps its posts, a bridge its span. */
    private double keptCeilingAt(int x, int z) {
        double ceiling = Double.POSITIVE_INFINITY;
        for (Box box : this.keptBoxes) {
            if (box.covers(x, z)) {
                ceiling = Math.min(ceiling, box.minY() - 1);
            }
        }
        return ceiling;
    }

    /**
     * The lowest a cut may take a column's top block: the water line, and the surface of any natural water in the
     * eight columns around. So a cut never lets water in and never makes a place for a pool.
     */
    private int waterGuard(int x, int z) {
        int guard = this.world.seaLevel() - 1;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                NaturalHeights.Column neighbour = this.ground.at(x + dx, z + dz);
                if (neighbour.isWet()) {
                    guard = Math.max(guard, neighbour.surface());
                }
            }
        }
        return guard;
    }
}
