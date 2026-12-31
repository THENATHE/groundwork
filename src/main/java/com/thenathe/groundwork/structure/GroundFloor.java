package com.thenathe.groundwork.structure;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The part of a template that stands on the ground: every column whose lowest solid block is in the ground or on
 * the first row above it. That takes in a wall that starts one row above a few foundation blocks, and leaves out
 * whatever starts higher: eaves, balconies, window boxes, upper floors and the floor of a hut between its posts.
 *
 * <p>Fittings do not count as that lowest block: a trapdoor, a sign, a fence, a flower pot and the like hang on a
 * building or stand on its floor, they do not carry it. So a window box made of trapdoors on the first row is an
 * overhang, while a column with a real block under its fittings keeps its place on the ground floor. Fence and wall
 * blocks stacked straight under a real block are the exception: that is a post, and the ground is built for it.
 *
 * <p>Which row the ground reaches depends on how a piece is placed (a jigsaw piece may declare its ground level), so
 * every question takes the ground row: the template row that the terrain's top block shares.
 */
public final class GroundFloor {
    public static final GroundFloor EMPTY = new GroundFloor(0, 0, new int[0], 0);
    /** A column with no solid block at all. */
    public static final int NO_BLOCK = Integer.MAX_VALUE;

    /** Cells in template space, x from minX to maxX and z from minZ to maxZ. */
    public record Rectangle(int minX, int minZ, int maxX, int maxZ) {
    }

    private final int sizeX;
    private final int sizeZ;
    private final int[] lowestSolid;
    private final int occupiedColumns;
    private GroundFloor withFittings = this;
    private final ConcurrentHashMap<Integer, List<Rectangle>> rectangles = new ConcurrentHashMap<>();

    /** @param lowestSolid the row of the lowest solid block of each column, indexed x + z * sizeX, or {@link #NO_BLOCK} */
    public GroundFloor(int sizeX, int sizeZ, int[] lowestSolid) {
        this(sizeX, sizeZ, lowestSolid, (int) Arrays.stream(lowestSolid).filter(row -> row != NO_BLOCK).count());
    }

    private GroundFloor(int sizeX, int sizeZ, int[] lowestSolid, int occupiedColumns) {
        this.sizeX = sizeX;
        this.sizeZ = sizeZ;
        this.lowestSolid = lowestSolid;
        this.occupiedColumns = occupiedColumns;
    }

    /** Collects a template's solid blocks one by one. */
    public static final class Builder {
        private final int sizeX;
        private final int sizeZ;
        private final int[] lowestSolid;
        private final int[] lowestOfAny;
        private final boolean[] occupied;
        private final Map<Integer, BitSet> posts = new HashMap<>();

        public Builder(int sizeX, int sizeZ) {
            this.sizeX = sizeX;
            this.sizeZ = sizeZ;
            this.lowestSolid = new int[sizeX * sizeZ];
            this.lowestOfAny = new int[sizeX * sizeZ];
            this.occupied = new boolean[sizeX * sizeZ];
            Arrays.fill(this.lowestSolid, NO_BLOCK);
            Arrays.fill(this.lowestOfAny, NO_BLOCK);
        }

        /** @param fitting true for a block that hangs on or stands in a building without carrying it */
        public Builder block(int x, int row, int z, boolean fitting) {
            int cell = x + z * this.sizeX;
            this.occupied[cell] = true;
            this.lowestOfAny[cell] = Math.min(this.lowestOfAny[cell], row);
            if (!fitting) {
                this.lowestSolid[cell] = Math.min(this.lowestSolid[cell], row);
            }
            return this;
        }

        /**
         * A fence or wall block. On its own it is a fitting; a run of them straight under a real block is a post
         * that carries it, and stands on the ground like one.
         */
        public Builder post(int x, int row, int z) {
            this.block(x, row, z, true);
            this.posts.computeIfAbsent(x + z * this.sizeX, cell -> new BitSet()).set(row);
            return this;
        }

        public GroundFloor build() {
            this.posts.forEach((cell, rows) -> {
                int lowest = this.lowestSolid[cell];
                while (lowest != NO_BLOCK && lowest > 0 && rows.get(lowest - 1)) {
                    lowest--;
                }
                this.lowestSolid[cell] = lowest;
            });
            int occupiedColumns = 0;
            for (boolean column : this.occupied) {
                if (column) {
                    occupiedColumns++;
                }
            }
            GroundFloor floor = new GroundFloor(this.sizeX, this.sizeZ, this.lowestSolid, occupiedColumns);
            floor.withFittings = new GroundFloor(this.sizeX, this.sizeZ, this.lowestOfAny, occupiedColumns);
            return floor;
        }
    }

    /**
     * The same floor with fittings counted as part of it: everything of the building that reaches the ground row,
     * window boxes and fences included. The village layout keeps all of that clear of water and of other buildings.
     */
    public GroundFloor withFittings() {
        return this.withFittings;
    }

    /** How many columns have any solid block, fittings included. */
    public int occupiedColumns() {
        return this.occupiedColumns;
    }

    public boolean contains(int x, int z, int groundRow) {
        return this.lowestRow(x, z) <= (long) groundRow + 1;
    }

    /** The row of a column's lowest solid block, or {@link #NO_BLOCK} outside the template and in empty columns. */
    public int lowestRow(int x, int z) {
        return x >= 0 && z >= 0 && x < this.sizeX && z < this.sizeZ ? this.lowestSolid[x + z * this.sizeX] : NO_BLOCK;
    }

    public int count(int groundRow) {
        int count = 0;
        for (int row : this.lowestSolid) {
            if (row <= (long) groundRow + 1) {
                count++;
            }
        }
        return count;
    }

    /**
     * How many of a cell's four neighbours stand on the ground too. A cell with fewer than two is a post, a mast tip
     * or the end of a thin beam; filling under it would leave a lone pillar of ground.
     */
    public int neighbours(int x, int z, int groundRow) {
        int count = 0;
        if (this.contains(x - 1, z, groundRow)) {
            count++;
        }
        if (this.contains(x + 1, z, groundRow)) {
            count++;
        }
        if (this.contains(x, z - 1, groundRow)) {
            count++;
        }
        if (this.contains(x, z + 1, groundRow)) {
            count++;
        }
        return count;
    }

    /**
     * The ground floor as rectangles that cover every cell once. Rows of cells with the same extent on neighbouring
     * z are joined, so a plain rectangular floor is one rectangle however many rows it has.
     */
    public List<Rectangle> rectangles(int groundRow) {
        return this.rectangles.computeIfAbsent(groundRow, this::cover);
    }

    private List<Rectangle> cover(int groundRow) {
        List<Rectangle> finished = new ArrayList<>();
        List<Rectangle> growing = new ArrayList<>();
        for (int z = 0; z < this.sizeZ; z++) {
            List<Rectangle> row = new ArrayList<>();
            int start = -1;
            for (int x = 0; x <= this.sizeX; x++) {
                boolean cell = x < this.sizeX && this.contains(x, z, groundRow);
                if (cell && start < 0) {
                    start = x;
                } else if (!cell && start >= 0) {
                    row.add(extend(growing, start, x - 1, z));
                    start = -1;
                }
            }
            // Whatever did not carry on into this row is complete.
            finished.addAll(growing);
            growing = row;
        }
        finished.addAll(growing);
        return List.copyOf(finished);
    }

    /** The run as a rectangle: the one from the row before grown by a row when it has the same extent, else a new one. */
    private static Rectangle extend(List<Rectangle> growing, int minX, int maxX, int z) {
        for (int i = 0; i < growing.size(); i++) {
            Rectangle above = growing.get(i);
            if (above.minX() == minX && above.maxX() == maxX) {
                growing.remove(i);
                return new Rectangle(minX, above.minZ(), maxX, z);
            }
        }
        return new Rectangle(minX, z, maxX, z);
    }
}
