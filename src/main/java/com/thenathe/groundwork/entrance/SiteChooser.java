package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.terrain.Box;
import com.thenathe.groundwork.terrain.NaturalGround;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.Rect;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Chooses where an entrance's surface building stands and how its passage reaches the underground structure.
 *
 * <p>Uses only the structure's piece boxes and the natural ground, so the answer is the same on every thread and
 * before any terrain exists. No game classes are used here; the unit tests call it directly.
 *
 * <p>The search has two steps, because an exact ground height is costly to read. Every spot is first judged on the
 * generator's rough surface level, which is cheap. Only the best few are then read exactly, column by column, and
 * the first that holds is taken.
 */
public final class SiteChooser {
    /** How far from the structure a spot is looked for before water makes the search widen. */
    public static final int NEAR_RADIUS = 40;
    private static final int NEAR_STEP = 4;
    private static final int WIDE_STEP = 8;
    /** The well's landing room must stay clear of the structure's side. */
    private static final int MIN_APPROACH = 8;
    /** Natural water this close to the building's walls refuses a spot. */
    private static final int SHORE_MARGIN = 2;
    /** The arrival point lies this far outside the side of the first piece. */
    private static final int ARRIVAL_GAP = 2;
    /** Exact columns are read along each side of a building: at least this many, and no further apart than the spacing. */
    private static final int EXACT_COLUMNS_PER_SIDE = 4;
    private static final int EXACT_SPACING = 7;
    private static final int MAX_EXACT_CHECKS = 6;
    /** Spots that turn out to be water are cheap to turn down, so more of them may be looked at. */
    private static final int MAX_WET_CHECKS = 24;
    /**
     * The rough level comes in steps of eight rows, so a spot is only called water on it when it is clearly under
     * the sea. Low ground between the two is looked at exactly, after the spots that are surely dry.
     */
    private static final int ROUGH_SLACK = 12;
    private static final double MAYBE_WET_COST = 40.0;
    /** The join works in one chunk; a side whose chunk holds less of the first piece than this is a poor place to arrive. */
    private static final int JOIN_DEPTH = 6;
    private static final double THIN_JOIN_COST = 30.0;
    /** A sliver is only run through when the piece goes on for at least this many columns behind it. */
    private static final int MIN_BEYOND_SLIVER = 3;
    /** Ground that differs by no more than this under a building is even enough to stop looking. */
    private static final int EVEN_RELIEF = 5;
    private static final double RELIEF_COST = 4.0;
    private static final double DISTANCE_COST = 0.25;
    private static final double HEIGHT_COST = 0.1;
    /** A spot whose way down cuts through another piece of the structure is only taken when no other exists. */
    private static final double CROSSING_COST = 1000.0;
    /**
     * A well through another piece counts as this many crossings. A passage through a room is a doorway in two of its
     * walls; a well through one puts the stair among whatever stands in the room, and a pot or a spawner is left where
     * it is, so a spot whose well comes down beside the rooms is taken whenever there is one.
     */
    private static final int WELL_CROSSING = 4;

    private SiteChooser() {
    }

    public enum OceanMode { SKIP, SHIFT, ISLAND }

    public enum Outcome {
        PLACED("placed"),
        SHIFTED("shifted to land"),
        ISLAND("placed on an island"),
        SKIPPED_WATER("skipped: no dry spot in reach"),
        SKIPPED_SHALLOW("skipped: the structure is at the surface already"),
        SKIPPED_NO_SITE("skipped: no free spot"),
        SKIPPED_NO_WAY_IN("skipped: nothing of the structure lies beside its first room"),
        LEFT_OUT("left out by the oneIn setting");

        private final String description;

        Outcome(String description) {
            this.description = description;
        }

        public String description() {
            return this.description;
        }
    }

    /**
     * @param first         the box of the structure's first piece, its starting room
     * @param pieces        the boxes of all its pieces, the first included
     * @param building      the surface building's columns relative to the well's centre
     * @param allowed       the columns the building may use so that every chunk it touches hears about it
     * @param shiftDistance how far the search widens for dry land in {@link OceanMode#SHIFT}
     * @param minDepth      the first piece must lie at least this far under the ground of the spot
     */
    public record Request(Box first, List<Box> pieces, Rect building, Rect allowed, int seaLevel, OceanMode ocean, int shiftDistance, int minDepth) {
    }

    /**
     * @param ground the row of the natural ground's top block under the building (one above the water's top row on an island)
     */
    public record Site(int wellX, int wellZ, int ground, Side arrival, int endX, int endZ, int walkY) {
        public Rect building(Rect relative) {
            return new Rect(this.wellX + relative.minX(), this.wellZ + relative.minZ(), this.wellX + relative.maxX(), this.wellZ + relative.maxZ());
        }

        Site at(int level) {
            return new Site(this.wellX, this.wellZ, level, this.arrival, this.endX, this.endZ, this.walkY);
        }
    }

    public record Choice(Outcome outcome, @Nullable Site site) {
    }

    /** The generator's rough idea of the surface: the row of the top block, lower than the sea level under open water. */
    public interface RoughGround {
        int level(int x, int z);
    }

    /** Tells whether another structure could come to stand where the building would. */
    public interface Neighbours {
        boolean crowded(Rect building);
    }

    private record Candidate(Site site, double cost, int distance, int crossings) {
    }

    /** One search: the rough levels read so far and what turned spots down. */
    private static final class Search {
        final Request request;
        final RoughGround rough;
        final NaturalGround exact;
        final Neighbours neighbours;
        final Long2IntOpenHashMap levels = new Long2IntOpenHashMap();
        int wet;
        int shallow;

        Search(Request request, RoughGround rough, NaturalGround exact, Neighbours neighbours) {
            this.request = request;
            this.rough = rough;
            this.exact = exact;
            this.neighbours = neighbours;
            this.levels.defaultReturnValue(Integer.MIN_VALUE);
        }

        int roughLevel(int x, int z) {
            long key = (long) x << 32 | (z & 0xFFFFFFFFL);
            int level = this.levels.get(key);
            if (level == Integer.MIN_VALUE) {
                level = this.rough.level(x, z);
                this.levels.put(key, level);
            }
            return level;
        }
    }

    public static Choice choose(Request request, RoughGround rough, NaturalGround exact, Neighbours neighbours) {
        Search search = new Search(request, rough, exact, neighbours);
        Site site = firstThatHolds(search, candidates(search, 0, NEAR_RADIUS, NEAR_STEP, false), false);
        if (site != null) {
            return new Choice(Outcome.PLACED, site);
        }
        if (search.wet == 0) {
            return new Choice(search.shallow > 0 ? Outcome.SKIPPED_SHALLOW : Outcome.SKIPPED_NO_SITE, null);
        }
        switch (request.ocean()) {
            case SHIFT -> {
                site = firstThatHolds(search, candidates(search, NEAR_RADIUS, request.shiftDistance(), WIDE_STEP, false), false);
                return site != null ? new Choice(Outcome.SHIFTED, site) : new Choice(Outcome.SKIPPED_WATER, null);
            }
            case ISLAND -> {
                List<Candidate> onWater = candidates(search, 0, NEAR_RADIUS, NEAR_STEP, true);
                // The nearest water, but water whose way down misses the structure's other rooms before water that does not.
                onWater.sort(Comparator.comparingInt(Candidate::crossings).thenComparingInt(Candidate::distance).thenComparingDouble(Candidate::cost));
                site = firstThatHolds(search, onWater, true);
                if (site != null) {
                    // The island stands one row out of the water.
                    return new Choice(Outcome.ISLAND, site.at(site.ground() + 1));
                }
                // No stretch of open water to raise an island in, as on a coast too steep to build on: land further off will do.
                site = firstThatHolds(search, candidates(search, NEAR_RADIUS, request.shiftDistance(), WIDE_STEP, false), false);
                return site != null ? new Choice(Outcome.SHIFTED, site) : new Choice(Outcome.SKIPPED_WATER, null);
            }
            default -> {
                return new Choice(Outcome.SKIPPED_WATER, null);
            }
        }
    }

    /**
     * The arrival point on one side of the first piece: outside the middle of that side, inside the side's chunk.
     * Where that chunk holds only a sliver of the piece, the point lies in the piece's first column of the next
     * chunk instead, so the passage runs through the sliver and the join has the piece's inside to work with.
     */
    static int[] arrivalPoint(Box first, Side side) {
        int faceX = side == Side.EAST ? first.maxX() : side == Side.WEST ? first.minX() : (first.minX() + first.maxX()) >> 1;
        int faceZ = side == Side.SOUTH ? first.maxZ() : side == Side.NORTH ? first.minZ() : (first.minZ() + first.maxZ()) >> 1;
        int through = sliver(first, side);
        if (through > 0) {
            return new int[] {faceX - through * side.dx(), faceZ - through * side.dz()};
        }
        int x = Math.clamp(faceX + ARRIVAL_GAP * side.dx(), faceX & ~15, faceX | 15);
        int z = Math.clamp(faceZ + ARRIVAL_GAP * side.dz(), faceZ & ~15, faceZ | 15);
        return new int[] {x, z};
    }

    /** How many columns of the first piece the passage runs through before its arrival point; mostly none. */
    static int sliver(Box first, Side side) {
        int depth = joinDepth(first, side);
        int span = side.alongX() ? first.maxX() - first.minX() + 1 : first.maxZ() - first.minZ() + 1;
        return depth < JOIN_DEPTH && span - depth >= MIN_BEYOND_SLIVER ? depth : 0;
    }

    /** How many columns of the first piece, counted inwards from a side, lie in the chunk the passage arrives in. */
    static int joinDepth(Box first, Side side) {
        return switch (side) {
            case WEST -> Math.min(first.maxX(), first.minX() | 15) - first.minX() + 1;
            case EAST -> first.maxX() - Math.max(first.minX(), first.maxX() & ~15) + 1;
            case NORTH -> Math.min(first.maxZ(), first.minZ() | 15) - first.minZ() + 1;
            case SOUTH -> first.maxZ() - Math.max(first.minZ(), first.maxZ() & ~15) + 1;
        };
    }

    /** Every spot that fits the structure and the rough look at its ground, cheapest first. */
    private static List<Candidate> candidates(Search search, int fromRadius, int toRadius, int step, boolean onWater) {
        Request request = search.request;
        int walkY = request.first().minY() + 1;
        List<Candidate> found = new ArrayList<>();
        for (Side side : Side.values()) {
            int[] end = arrivalPoint(request.first(), side);
            double sideCost = joinDepth(request.first(), side) < JOIN_DEPTH ? THIN_JOIN_COST : 0.0;
            Side across = side.clockwise();
            for (int along = MIN_APPROACH + sliver(request.first(), side); along <= toRadius; along += step) {
                for (int sideways = -toRadius; sideways <= toRadius; sideways += step) {
                    if (along <= fromRadius && Math.abs(sideways) <= fromRadius) {
                        continue;
                    }
                    int wellX = end[0] + along * side.dx() + sideways * across.dx();
                    int wellZ = end[1] + along * side.dz() + sideways * across.dz();
                    Site site = new Site(wellX, wellZ, 0, side, end[0], end[1], walkY);
                    Rect building = site.building(request.building());
                    if (!inside(building, request.allowed())) {
                        continue;
                    }
                    int crossings = crossings(request, site);
                    if (crossings < 0) {
                        continue;
                    }
                    Candidate candidate = judgeRoughly(search, site, building, step, onWater, along + Math.abs(sideways), crossings);
                    if (candidate != null) {
                        found.add(new Candidate(candidate.site(), candidate.cost() + sideCost, candidate.distance(), crossings));
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(Candidate::cost));
        return found;
    }

    /** The cheap look at a spot's ground: its level, how uneven it is, and whether it is water. */
    private static @Nullable Candidate judgeRoughly(Search search, Site site, Rect building, int step, boolean onWater, int distance, int crossings) {
        Request request = search.request;
        Rect area = building.grown(SHORE_MARGIN);
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        boolean wet = false;
        for (int z = Math.floorDiv(area.minZ(), step) * step; z < area.maxZ() + step; z += step) {
            for (int x = Math.floorDiv(area.minX(), step) * step; x < area.maxX() + step; x += step) {
                int level = search.roughLevel(x, z);
                wet |= level < request.seaLevel() - 1 - ROUGH_SLACK;
                lowest = Math.min(lowest, level);
                highest = Math.max(highest, level);
            }
        }
        if (wet != onWater) {
            search.wet += wet ? 1 : 0;
            return null;
        }
        int level = onWater ? request.seaLevel() - 1 : (lowest + highest) / 2;
        if (tooShallow(request, site, level)) {
            search.shallow++;
            return null;
        }
        double cost = (highest - lowest) * RELIEF_COST + distance * DISTANCE_COST + Math.max(0, level - request.seaLevel()) * HEIGHT_COST
                + crossings * CROSSING_COST + (!onWater && lowest < request.seaLevel() - 1 ? MAYBE_WET_COST : 0.0);
        return new Candidate(site, cost, distance, crossings);
    }

    private static boolean tooShallow(Request request, Site site, int level) {
        return level - request.first().maxY() < request.minDepth() || level - site.walkY() < ShaftRoute.MIN_DROP;
    }

    /**
     * The exact look, only at the best spots: real columns for water and level, and the neighbourhood for structures.
     * The rough level smooths the ground over a chunk, so a spot that turns out uneven is passed over for the next;
     * when none of those looked at is even, the most even of them is taken.
     */
    private static @Nullable Site firstThatHolds(Search search, List<Candidate> candidates, boolean onWater) {
        int checks = 0;
        int wetChecks = 0;
        Settled best = null;
        for (Candidate candidate : candidates) {
            Rect building = candidate.site().building(search.request.building());
            if (search.neighbours.crowded(building)) {
                continue;
            }
            if (checks >= MAX_EXACT_CHECKS || wetChecks >= MAX_WET_CHECKS) {
                break;
            }
            int wetBefore = search.wet;
            Settled settled = settle(search, candidate.site(), building, onWater);
            if (search.wet > wetBefore) {
                wetChecks++;
            } else {
                checks++;
            }
            if (settled != null && settled.relief() <= EVEN_RELIEF) {
                return settled.site();
            }
            if (settled != null && (best == null || settled.relief() < best.relief())) {
                best = settled;
            }
        }
        return best == null ? null : best.site();
    }

    private record Settled(Site site, int relief) {
    }

    private static @Nullable Settled settle(Search search, Site site, Rect building, boolean onWater) {
        Rect area = building.grown(SHORE_MARGIN);
        int spanX = area.maxX() - area.minX();
        int spanZ = area.maxZ() - area.minZ();
        // The columns run from edge to edge, so water against the far wall of a castle is seen as well.
        int perSide = Math.max(EXACT_COLUMNS_PER_SIDE, Math.ceilDiv(Math.max(spanX, spanZ), EXACT_SPACING) + 1);
        int[] levels = new int[perSide * perSide];
        int count = 0;
        if (!onWater) {
            // Five single columns first: most spots that are water after all show it here, before the rest are read.
            int middleX = (area.minX() + area.maxX()) >> 1;
            int middleZ = (area.minZ() + area.maxZ()) >> 1;
            int[][] probes = {{middleX, middleZ}, {area.minX(), area.minZ()}, {area.maxX(), area.minZ()}, {area.minX(), area.maxZ()},
                    {area.maxX(), area.maxZ()}};
            for (int[] probe : probes) {
                if (search.exact.at(probe[0], probe[1]).isWet()) {
                    search.wet++;
                    return null;
                }
            }
        }
        for (int row = 0; row < perSide; row++) {
            for (int inRow = 0; inRow < perSide; inRow++) {
                NaturalHeights.Column column = search.exact.at(area.minX() + spanX * inRow / (perSide - 1), area.minZ() + spanZ * row / (perSide - 1));
                if (column.isWet() && !onWater) {
                    search.wet++;
                    return null;
                }
                levels[count++] = onWater ? column.surface() : column.floor();
            }
        }
        Arrays.sort(levels, 0, count);
        int level = levels[count / 2];
        if (tooShallow(search.request, site, level)) {
            search.shallow++;
            return null;
        }
        return new Settled(site.at(level), levels[count - 1] - levels[0]);
    }

    /**
     * How many other pieces of the structure the way down would cut through, a well through one counting several
     * times; -1 when it would pass through the first piece itself anywhere but at its end.
     */
    private static int crossings(Request request, Site site) {
        ShaftRoute route = new ShaftRoute(site.wellX(), site.wellZ(), Integer.MAX_VALUE, Side.NORTH, site.walkY(), site.arrival(),
                site.endX(), site.endZ());
        Box well = route.wellBox();
        Box firstLeg = route.firstLegBox();
        Box secondLeg = route.secondLegBox();
        // The last stretch may touch the first piece: that is where it is going.
        Box beforeTheEnd = shortened(secondLeg, site.arrival(), sliver(request.first(), site.arrival()) + ARRIVAL_GAP + 2);
        int crossings = 0;
        for (Box piece : request.pieces()) {
            if (piece.equals(request.first())) {
                if (intersects(piece, well) || intersects(piece, firstLeg) || intersects(piece, beforeTheEnd)) {
                    return -1;
                }
            } else if (intersects(piece, well)) {
                crossings += WELL_CROSSING;
            } else if (intersects(piece, firstLeg) || intersects(piece, secondLeg)) {
                crossings++;
            }
        }
        return crossings;
    }

    /** A leg's box without the blocks nearest the structure. */
    private static Box shortened(Box leg, Side arrival, int by) {
        return switch (arrival) {
            case EAST -> new Box(leg.minX() + by, leg.minY(), leg.minZ(), leg.maxX(), leg.maxY(), leg.maxZ());
            case WEST -> new Box(leg.minX(), leg.minY(), leg.minZ(), leg.maxX() - by, leg.maxY(), leg.maxZ());
            case SOUTH -> new Box(leg.minX(), leg.minY(), leg.minZ() + by, leg.maxX(), leg.maxY(), leg.maxZ());
            case NORTH -> new Box(leg.minX(), leg.minY(), leg.minZ(), leg.maxX(), leg.maxY(), leg.maxZ() - by);
        };
    }

    private static boolean intersects(Box a, Box b) {
        return a.minX() <= b.maxX() && b.minX() <= a.maxX() && a.minY() <= b.maxY() && b.minY() <= a.maxY()
                && a.minZ() <= b.maxZ() && b.minZ() <= a.maxZ();
    }

    private static boolean inside(Rect inner, Rect outer) {
        return inner.minX() >= outer.minX() && inner.maxX() <= outer.maxX() && inner.minZ() >= outer.minZ() && inner.maxZ() <= outer.maxZ();
    }
}
