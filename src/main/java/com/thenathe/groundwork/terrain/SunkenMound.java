package com.thenathe.groundwork.terrain;

import java.util.List;

/**
 * The seabed heaped up around a structure that has settled on the sea floor. Sand standing only under its floor
 * would be a wall exactly as wide as the keel; each settled column gets a rounded heap instead, and the mound is the
 * highest of those heaps in every column.
 */
public final class SunkenMound {
    /** A floor this far under the water surface has sunk; a hull afloat draws less. */
    public static final int SUNKEN_DEPTH = 6;
    /** Water left above the mound, and the shallowest water a mound is made in. */
    public static final int WATER_ABOVE = 3;
    private static final double RADIUS_PER_BLOCK = 1.5;
    private static final double LEAST_RADIUS = 2.0;
    public static final int WIDEST_RADIUS = 12;

    /** Returned for a column the mound does not reach. */
    public static final int NONE = Integer.MIN_VALUE;

    private SunkenMound() {
    }

    /**
     * One column under the structure's floor whose trapped water was filled.
     *
     * @param top   the highest filled block, right under the floor
     * @param depth how many blocks of water were trapped there
     */
    public record Settled(int x, int z, int top, int depth) {
    }

    /** Whether a floor lies deep enough, in enough water, for the piece to count as sunk. */
    public static boolean hasSunk(int floorY, int waterSurface, int waterDepth) {
        return waterDepth >= WATER_ABOVE && floorY <= waterSurface - SUNKEN_DEPTH;
    }

    public static double radius(int depth) {
        return Math.clamp(RADIUS_PER_BLOCK * depth, LEAST_RADIUS, WIDEST_RADIUS);
    }

    /** The mound's highest block in a column, before the water above it is considered. */
    public static int top(int x, int z, List<Settled> settled) {
        int top = NONE;
        for (Settled column : settled) {
            double distance = Math.hypot(x - column.x(), z - column.z());
            double radius = radius(column.depth());
            if (distance >= radius) {
                continue;
            }
            long height = Math.round(column.depth() * FadeCurve.fade(distance / radius));
            if (height > 0) {
                top = Math.max(top, column.top() - column.depth() + (int) height);
            }
        }
        return top;
    }

    /**
     * The mound's top kept well under water: it never builds a beach or shallows beside a wreck at the shore, and
     * water that is naturally shallow is left alone.
     */
    public static int underWater(int top, int waterSurface, int waterDepth) {
        if (top == NONE || waterDepth < WATER_ABOVE) {
            return NONE;
        }
        return Math.min(top, waterSurface - WATER_ABOVE);
    }
}
