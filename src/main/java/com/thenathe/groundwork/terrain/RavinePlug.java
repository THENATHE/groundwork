package com.thenathe.groundwork.terrain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The plug under a floor cell that hangs over a ravine: an opening with no ground within the foundations' reach,
 * carved under the building after the terrain was shaped. A column down to the ravine floor would be a pillar, and
 * ground under the one cell alone a floating slab. The plug is a lip instead: a few blocks under the cell, made only
 * where solid ground is close enough to carry it, and thinner the further out it reaches.
 *
 * <p>Whether a cell gets one is decided from what lies under the cells around it, some of them in neighbouring
 * chunks that may or may not have had their own foundations filled yet. So a cell is classed the same before and
 * after the foundations pass has been at it: a plug is never mistaken for the ground that carries a plug, and a
 * gap that the pass fills counts as ground either way. Chunks therefore agree whatever order they generate in.
 */
public final class RavinePlug {
    /** How thick the plug is beside the ground that carries it; as deep as the soil a cave mouth is plugged with. */
    public static final int THICKNESS = 3;
    /** How many cells out from solid ground a plug reaches. Two lips meeting close an opening six cells wide. */
    public static final int REACH = 3;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private RavinePlug() {
    }

    /** One block under a floor. */
    public enum Below {
        OPEN,
        GROUND,
        /** Water, lava or another building's space: nothing is ever plugged over or into it. */
        BARRED
    }

    /** What lies under a floor cell, by depth: 1 is the block right under the floor. */
    public interface Column {
        Below at(int depth);
    }

    public enum Kind {
        /** Ground that can carry a plug: the cell stands on it, or the foundations pass fills the gap down to it. */
        CARRIES,
        /** Nothing under the cell within reach but, at most, a lip no thicker than a plug. */
        HANGS,
        /** Over water, lava or another building, or no floor cell at all: no plug, and none passes through. */
        NEITHER
    }

    /**
     * Classes a floor cell from the blocks under it, down to the foundations' reach.
     *
     * @param maxDepth how far down the foundations pass looks for ground under a floor
     */
    public static Kind kind(Column column, int maxDepth) {
        int reach = maxDepth + 1;
        int gap = 0;
        while (gap < reach && column.at(gap + 1) == Below.OPEN) {
            gap++;
        }
        if (gap == reach) {
            return Kind.HANGS;
        }
        if (column.at(gap + 1) == Below.BARRED) {
            return Kind.NEITHER;
        }
        int ground = 0;
        while (gap + ground < reach && column.at(gap + ground + 1) == Below.GROUND) {
            ground++;
        }
        if (gap + ground > THICKNESS) {
            return Kind.CARRIES;
        }
        // Once any gap is filled this is ground no thicker than a plug. With nothing under it, it may be one.
        for (int depth = gap + ground + 1; depth <= reach; depth++) {
            if (column.at(depth) != Below.OPEN) {
                return Kind.CARRIES;
            }
        }
        return Kind.HANGS;
    }

    /** The kinds of the cells of one ground floor, and of the columns beside it. */
    public interface Floor {
        Kind at(int x, int z);
    }

    /**
     * How many blocks of plug a hanging cell gets: {@link #THICKNESS} one or two cells from carrying ground, one
     * block less at three, and 0 further out. The way to the ground runs over hanging cells only, side to side, so
     * every plug touches the next one or the ground itself.
     */
    public static int thickness(int x, int z, Floor floor) {
        int distance = distanceToGround(x, z, floor);
        if (distance > REACH) {
            return 0;
        }
        return distance < REACH ? THICKNESS : THICKNESS - 1;
    }

    private static int distanceToGround(int x, int z, Floor floor) {
        Set<Long> seen = new HashSet<>();
        List<int[]> ring = List.of(new int[]{x, z});
        seen.add(key(x, z));
        for (int distance = 1; distance <= REACH; distance++) {
            List<int[]> next = new ArrayList<>();
            for (int[] cell : ring) {
                for (int[] side : SIDES) {
                    int sideX = cell[0] + side[0];
                    int sideZ = cell[1] + side[1];
                    Kind kind = floor.at(sideX, sideZ);
                    if (kind == Kind.CARRIES) {
                        return distance;
                    }
                    if (kind == Kind.HANGS && seen.add(key(sideX, sideZ))) {
                        next.add(new int[]{sideX, sideZ});
                    }
                }
            }
            ring = next;
        }
        return Integer.MAX_VALUE;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | (z & 0xFFFFFFFFL);
    }
}
