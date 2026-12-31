package com.thenathe.groundwork.grounding;

import com.thenathe.groundwork.PositionMix;

/**
 * A repeatable number from 0 to 255 for every block position, the same over an irregular patch of ground a few
 * blocks across. A mix of ground blocks picked with it comes out as patches, the way coarse dirt or podzol lies in
 * a forest, and not as single scattered blocks.
 *
 * <p>The patches are the cells of a jittered grid: every four by four square of columns holds one point somewhere
 * inside it, and a column belongs to the nearest point. It is a function of the seed and the position alone.
 */
final class PatchNoise {
    /** Side of a grid square. Sixteen columns to a patch on average: a house's yard shows several, none is a speck. */
    private static final int SQUARE = 4;
    /** Patches change every this many blocks of height, so a tall fill is not striped from top to bottom. */
    private static final int LAYER = 3;

    private PatchNoise() {
    }

    static int roll(long seed, int x, int y, int z) {
        // The same patch gives another number on every layer, so it does not keep one block all the way up.
        long layered = PositionMix.stirred(patchNumber(seed, x, z) + Math.floorDiv(y, LAYER));
        return (int) (layered >>> 56);
    }

    /** The number of the patch a column lies in: that of the nearest point among its own square's and its neighbours'. */
    static long patchNumber(long seed, int x, int z) {
        int cellX = Math.floorDiv(x, SQUARE);
        int cellZ = Math.floorDiv(z, SQUARE);
        long nearest = 0L;
        int nearestDistance = Integer.MAX_VALUE;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                long point = squareNumber(seed, cellX + dx, cellZ + dz);
                int pointX = (cellX + dx) * SQUARE + (int) (point & 3);
                int pointZ = (cellZ + dz) * SQUARE + (int) (point >>> 2 & 3);
                int distance = (pointX - x) * (pointX - x) + (pointZ - z) * (pointZ - z);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = point;
                }
            }
        }
        return nearest;
    }

    /**
     * A well-mixed number for one grid square of one world. The seed takes in the square's two coordinates one
     * after the other, and the game's own mixer (the one it seeds its random sources with) is run after each, so
     * squares that differ in either coordinate, or worlds that differ in their seed, share nothing.
     */
    static long squareNumber(long seed, int cellX, int cellZ) {
        return PositionMix.of(seed, cellX, cellZ);
    }
}
