package com.thenathe.groundwork.terrain;

import java.util.Arrays;

/** The terrain as the generator would make it with no structure shaping at all, one column at a time. */
public interface NaturalGround {
    NaturalHeights.Column at(int x, int z);

    /** A hint that every column of an area is about to be read, so they can be worked out together. */
    default void expect(Rect area) {
    }

    /** The side of a tile of {@link #waterOf}. */
    int WATER_TILE = 16;
    /** A column of a water tile that is not wet. */
    int DRY = Integer.MIN_VALUE;

    /**
     * The natural water of one tile: the surface of every wet column, row by row from the tile's lowest corner, and
     * {@link #DRY} for the others. Null when the tile has no water at all. Asking the same thing of every column
     * around a shore is what this is for, so an implementation may remember the answer.
     *
     * @param tileX the tile's lowest x, a multiple of {@link #WATER_TILE}
     * @param tileZ the tile's lowest z, likewise
     */
    default int[] waterOf(int tileX, int tileZ) {
        this.expect(new Rect(tileX, tileZ, tileX + WATER_TILE - 1, tileZ + WATER_TILE - 1));
        int[] surfaces = null;
        for (int z = 0; z < WATER_TILE; z++) {
            for (int x = 0; x < WATER_TILE; x++) {
                NaturalHeights.Column column = this.at(tileX + x, tileZ + z);
                if (!column.isWet()) {
                    continue;
                }
                if (surfaces == null) {
                    surfaces = new int[WATER_TILE * WATER_TILE];
                    Arrays.fill(surfaces, DRY);
                }
                surfaces[z * WATER_TILE + x] = column.surface();
            }
        }
        return surfaces;
    }

    /**
     * The natural surface of every column of one tile, water surface where it is wet, row by row from the tile's
     * lowest corner. Looking for cliffs walks the same lines over and over, so an implementation may remember the
     * answer as it does for {@link #waterOf}.
     *
     * @param tileX the tile's lowest x, a multiple of {@link #WATER_TILE}
     * @param tileZ the tile's lowest z, likewise
     */
    default int[] surfacesOf(int tileX, int tileZ) {
        this.expect(new Rect(tileX, tileZ, tileX + WATER_TILE - 1, tileZ + WATER_TILE - 1));
        int[] surfaces = new int[WATER_TILE * WATER_TILE];
        for (int z = 0; z < WATER_TILE; z++) {
            for (int x = 0; x < WATER_TILE; x++) {
                surfaces[z * WATER_TILE + x] = this.at(tileX + x, tileZ + z).surface();
            }
        }
        return surfaces;
    }
}
