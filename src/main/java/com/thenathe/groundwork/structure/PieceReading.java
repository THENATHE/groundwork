package com.thenathe.groundwork.structure;

import com.thenathe.groundwork.structure.PieceAnatomy.Base;
import com.thenathe.groundwork.structure.PieceAnatomy.Kind;
import com.thenathe.groundwork.structure.PieceAnatomy.Measures;
import com.thenathe.groundwork.structure.PieceAnatomy.FloorRun;
import com.thenathe.groundwork.structure.PieceAnatomy.Trait;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Works a piece's anatomy out from its grid of traits. Every number here was chosen on the vanilla templates of
 * Minecraft 26.4 as {@code /gwqa templates} prints them; docs/CLEANROOM-2026-12.md has the figures.
 */
final class PieceReading {
    /**
     * A piece whose carrying columns fit in less than five by five is too small to walk into: a lamp post, a statue,
     * a cage or a stall, and no building. Vanilla's largest ornament spans four by five (an outpost tent) and its
     * smallest houses five by five (desert) and five by six (the snow hut, which stands on only 22 columns).
     */
    static final int SMALLEST_BUILDING_AREA = 25;
    /** Nor is it a building with fewer columns than half of that floor, however far apart they stand: posts, an arch. */
    static final int FEWEST_BUILDING_COLUMNS = 13;
    /** How far above the rest row the lower body reaches: under the eaves of every vanilla house. */
    static final int LOWER_BODY_ROWS = 3;
    /**
     * A piece that rests on less than this share of its lower body widens upwards like a hull or stands on legs.
     * Vanilla's wrecks reach at most 0.34 and its houses at least 0.57; this is the middle of the gap.
     */
    static final double OPEN_BASE = 0.45;
    /** At or above this share the piece rests on a floor of its own. Between the two its base is partial. */
    static final double SOLID_BASE = 0.75;
    /** Two sides of the smallest room: enough wall to call a piece walled. */
    static final int WALLED_COLUMNS = 8;
    /** A solid base of twelve by twelve: wider than the ordinary slope is long, so it gets the wide one. */
    static final int WIDE_BASE_COLUMNS = 144;
    /**
     * Tenths of a piece's carrying blocks that must be wood for an open base to mean a hull or a hut on legs.
     * Vanilla's wrecks are wood but for a block in a hundred. The open-based pieces that are not built for water
     * (bridges and walls of blackstone, fossils) have no wood at all, so anywhere between would do; nine leaves room
     * for ballast, a hearth or an anchor stone.
     */
    static final int WOODEN_PARTS = 9;
    /** A row takes part in a hull's flare when at least one in this many of the lower body's columns begin on it. */
    static final int FLARE_PARTS = 10;
    /**
     * A hull widens over at least this many of the lower body's four rows. Every vanilla wreck does over three or
     * four, upright, on its side or keel up; a floor on legs or on footing stones begins on one row, two with the
     * legs themselves.
     */
    static final int HULL_FLARE_ROWS = 3;
    /** Legs lift a floor at least this far above what they stand on; one row is a footing or a step, not a leg. */
    static final int SHORTEST_LEGS = 2;
    /** A deck: no more than this many rows of carrying blocks from bottom to top. */
    static final int DECK_ROWS = 2;
    /** Worked blocks may make up one part in this many of loose growth before it stops being debris (a lantern on a log). */
    static final int DEBRIS_PURITY = 16;

    private static final int NONE = Integer.MAX_VALUE;

    private PieceReading() {
    }

    static PieceAnatomy read(int sizeX, int sizeY, int sizeZ, Trait[] traits, int boats) {
        GroundFloor.Builder floor = new GroundFloor.Builder(sizeX, sizeZ);
        int[] lowest = new int[sizeX * sizeZ];
        Arrays.fill(lowest, NONE);
        // Where each column first stands on anything: its lowest carrying block, or a post under that.
        int[] footing = new int[sizeX * sizeZ];
        Arrays.fill(footing, NONE);
        int worked = 0;
        int growth = 0;
        int earth = 0;
        int top = -1;
        int carrying = 0;
        int wood = 0;
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    Trait trait = traits[(y * sizeZ + z) * sizeX + x];
                    if (trait == null || trait == Trait.NOTHING) {
                        continue;
                    }
                    worked += trait.isWorked() ? 1 : 0;
                    growth += trait.isGrowth() ? 1 : 0;
                    earth += trait == Trait.EARTH ? 1 : 0;
                    if (trait.carries()) {
                        floor.block(x, y, z, false);
                        lowest[z * sizeX + x] = Math.min(lowest[z * sizeX + x], y);
                        footing[z * sizeX + x] = Math.min(footing[z * sizeX + x], y);
                        carrying++;
                        wood += trait.isWood() ? 1 : 0;
                        top = y;
                    } else if (trait == Trait.POST) {
                        floor.post(x, y, z);
                        footing[z * sizeX + x] = Math.min(footing[z * sizeX + x], y);
                    } else if (trait == Trait.FITTING) {
                        floor.block(x, y, z, true);
                    }
                }
            }
        }
        int footprint = 0;
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int cell = 0; cell < lowest.length; cell++) {
            if (lowest[cell] != NONE) {
                footprint++;
                minX = Math.min(minX, cell % sizeX);
                maxX = Math.max(maxX, cell % sizeX);
                minZ = Math.min(minZ, cell / sizeX);
                maxZ = Math.max(maxZ, cell / sizeX);
            }
        }
        GroundFloor groundFloor = floor.build();
        if (footprint == 0) {
            // Posts, fittings or plants alone: a lamp on a fence post, a flower bed.
            Kind kind = worked > 0 ? Kind.ORNAMENT : Kind.EMPTY;
            return PieceAnatomy.of(kind, Base.OPEN, 0, groundFloor, List.of(), false, false,
                    new Measures(0, 0, 0, 0, 0, 0, worked, growth, earth, 0, 0, 0, 0, 0, 0, boats));
        }
        int restRow = restRow(sizeX, sizeZ, footing);
        int restColumns = 0;
        int lowerBody = 0;
        // How many columns begin on the rest row (or under it) and on each of the lower body's rows above it.
        int[] begun = new int[LOWER_BODY_ROWS + 1];
        for (int row : lowest) {
            restColumns += row <= restRow ? 1 : 0;
            if (row != NONE && row <= restRow + LOWER_BODY_ROWS) {
                lowerBody++;
                begun[Math.max(row - restRow, 0)]++;
            }
        }
        int flareRows = 0;
        int legRows = 0;
        for (int above = 0; above < begun.length; above++) {
            flareRows += begun[above] * FLARE_PARTS >= lowerBody && begun[above] > 0 ? 1 : 0;
            legRows = begun[above] > begun[legRows] ? above : legRows;
        }
        List<FloorRun> runs = restRuns(sizeX, sizeZ, traits, restRow);
        int restCells = 0;
        for (FloorRun run : runs) {
            restCells += run.length();
        }
        Measures measures = new Measures(footprint, maxX - minX + 1, maxZ - minZ + 1, restColumns, lowerBody, restCells, worked, growth, earth,
                wallColumns(sizeX, sizeY, sizeZ, traits, restRow), top - restRow + 1, carrying, wood, flareRows, legRows, boats);
        Base base = measures.restShare() < OPEN_BASE ? Base.OPEN : measures.restShare() < SOLID_BASE ? Base.PARTIAL : Base.SOLID;
        Kind kind = kind(measures, base);
        boolean walled = measures.wallColumns() >= WALLED_COLUMNS;
        boolean wide = kind == Kind.BUILDING && base == Base.SOLID && restColumns >= WIDE_BASE_COLUMNS;
        return PieceAnatomy.of(kind, base, restRow, groundFloor, runs, walled, wide, measures);
    }

    private static Kind kind(Measures measures, Base base) {
        if (measures.growth() > 0 && measures.worked() * DEBRIS_PURITY <= measures.growth()) {
            return Kind.DEBRIS;
        }
        if (measures.spanX() * measures.spanZ() < SMALLEST_BUILDING_AREA || measures.footprint() < FEWEST_BUILDING_COLUMNS) {
            return Kind.ORNAMENT;
        }
        // A wooden hull on its keel, widening row by row; a boat moored at a piece that brings no soil of its own; a
        // deck of nothing but wood, which is a raft or a pier. A house that begins all at once above a few footing
        // stones or on legs has an open base too, and is a house.
        boolean hull = base == Base.OPEN && WOODEN_PARTS * measures.carrying() <= 10 * measures.wood() && measures.flareRows() >= HULL_FLARE_ROWS;
        boolean moored = measures.boats() > 0 && measures.earth() == 0;
        boolean deck = measures.wood() == measures.carrying() && measures.rise() <= DECK_ROWS;
        return hull || moored || deck ? Kind.WATERCRAFT : Kind.BUILDING;
    }

    /**
     * The row a piece rests on: going up from the bottom, the first row by which the columns that have begun reach
     * across at least half of the piece in one direction. A keel does, along the hull, and so do four legs. A few
     * blocks under one corner (a step, a drain, the tip of a bow) do not, and the row above them is tried. Fence
     * posts count here as legs do: a tent pitched on posts rests where the posts end, not where its cloth begins.
     */
    static int restRow(int sizeX, int sizeZ, int[] footing) {
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int bottom = NONE;
        int topmost = 0;
        for (int z = 0; z < sizeZ; z++) {
            for (int x = 0; x < sizeX; x++) {
                int row = footing[z * sizeX + x];
                if (row == NONE) {
                    continue;
                }
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
                bottom = Math.min(bottom, row);
                topmost = Math.max(topmost, row);
            }
        }
        for (int candidate = bottom; candidate < topmost; candidate++) {
            int lowX = Integer.MAX_VALUE;
            int highX = Integer.MIN_VALUE;
            int lowZ = Integer.MAX_VALUE;
            int highZ = Integer.MIN_VALUE;
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    if (footing[z * sizeX + x] <= candidate) {
                        lowX = Math.min(lowX, x);
                        highX = Math.max(highX, x);
                        lowZ = Math.min(lowZ, z);
                        highZ = Math.max(highZ, z);
                    }
                }
            }
            if (2 * (highX - lowX + 1) >= maxX - minX + 1 || 2 * (highZ - lowZ + 1) >= maxZ - minZ + 1) {
                return candidate;
            }
        }
        return topmost;
    }

    private static List<FloorRun> restRuns(int sizeX, int sizeZ, Trait[] traits, int restRow) {
        List<FloorRun> runs = new ArrayList<>();
        for (int z = 0; z < sizeZ; z++) {
            int start = -1;
            for (int x = 0; x <= sizeX; x++) {
                Trait trait = x < sizeX ? traits[(restRow * sizeZ + z) * sizeX + x] : null;
                boolean carries = trait != null && trait.carries();
                if (carries && start < 0) {
                    start = x;
                } else if (!carries && start >= 0) {
                    runs.add(new FloorRun(z, start, x - 1));
                    start = -1;
                }
            }
        }
        return runs;
    }

    private static int wallColumns(int sizeX, int sizeY, int sizeZ, Trait[] traits, int restRow) {
        if (restRow + 2 >= sizeY) {
            return 0;
        }
        int columns = 0;
        for (int cell = 0; cell < sizeX * sizeZ; cell++) {
            Trait first = traits[(restRow + 1) * sizeZ * sizeX + cell];
            Trait second = traits[(restRow + 2) * sizeZ * sizeX + cell];
            if (first != null && first.carries() && second != null && second.carries()) {
                columns++;
            }
        }
        return columns;
    }
}
