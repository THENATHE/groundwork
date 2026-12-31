package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.terrain.NaturalHeights.Column;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.jspecify.annotations.Nullable;

/**
 * The columns of one world worked out last, kept by the tile in a table of fixed size.
 *
 * <p>Nearly everything reads whole tiles, and a tile with one column missing has to be evaluated again as a whole. So
 * columns are dropped by the tile as well, never one by one.
 *
 * <p>It is safe from any thread and takes no lock. A column is a single int and always gets the same value, so the
 * worst another thread can see is a column that looks unknown and is worked out again. The same goes for two areas
 * that want the same places in the table: the later one takes them.
 */
final class HeightTable {
    static final int TILE = 16;
    /**
     * Tiles along each side of an area that fits without any two of them wanting the same place: 2 by 2 km, room for
     * several villages and the roads between them being planned at once. A full table takes some 17 MB.
     */
    static final int SIDE = 128;
    /** Not a column: its surface would lie far below any world. */
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private final AtomicReferenceArray<Tile> tiles = new AtomicReferenceArray<>(SIDE * SIDE);

    /** @param minY the world's height range is part of the key, since a column is cut off where it ends */
    private record Tile(int tileX, int tileZ, int minY, int height, int[] columns) {
        boolean isOf(int x, int z, int minY, int height) {
            return this.tileX == Math.floorDiv(x, TILE) && this.tileZ == Math.floorDiv(z, TILE) && this.minY == minY && this.height == height;
        }
    }

    @Nullable Column get(int x, int z, int minY, int height) {
        Tile tile = this.tiles.get(place(x, z));
        if (tile == null || !tile.isOf(x, z, minY, height)) {
            return null;
        }
        int column = tile.columns[index(x, z)];
        return column == UNKNOWN ? null : new Column(column >> 16, (short) column);
    }

    void put(int x, int z, int minY, int height, Column column) {
        int place = place(x, z);
        Tile tile = this.tiles.get(place);
        if (tile == null || !tile.isOf(x, z, minY, height)) {
            int[] columns = new int[TILE * TILE];
            Arrays.fill(columns, UNKNOWN);
            tile = new Tile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE), minY, height, columns);
            this.tiles.set(place, tile);
        }
        // World heights stay within 12 bits, so both fit in one int.
        tile.columns[index(x, z)] = column.surface() << 16 | column.floor() & 0xFFFF;
    }

    private static int place(int x, int z) {
        return Math.floorMod(Math.floorDiv(x, TILE), SIDE) * SIDE + Math.floorMod(Math.floorDiv(z, TILE), SIDE);
    }

    private static int index(int x, int z) {
        return Math.floorMod(z, TILE) * TILE + Math.floorMod(x, TILE);
    }
}
