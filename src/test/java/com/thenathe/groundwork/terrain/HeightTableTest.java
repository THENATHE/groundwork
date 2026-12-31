package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.thenathe.groundwork.terrain.NaturalHeights.Column;
import org.junit.jupiter.api.Test;

class HeightTableTest {
    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    /** Blocks between two places that want the same tile of the table. */
    private static final int APART = HeightTable.SIDE * HeightTable.TILE;

    private final HeightTable table = new HeightTable();

    private Column get(int x, int z) {
        return this.table.get(x, z, MIN_Y, HEIGHT);
    }

    private void put(int x, int z, int surface, int floor) {
        this.table.put(x, z, MIN_Y, HEIGHT, new Column(surface, floor));
    }

    @Test
    void columnsComeBackAsTheyWerePut() {
        int[][] heights = {{62, 31}, {-65, -65}, {319, 319}, {-1, -2}, {0, -64}, {2031, -2033}};
        for (int index = 0; index < heights.length; index++) {
            this.put(-3 + index, -17, heights[index][0], heights[index][1]);
        }
        for (int index = 0; index < heights.length; index++) {
            assertEquals(new Column(heights[index][0], heights[index][1]), this.get(-3 + index, -17));
        }
        assertNull(this.get(-4, -17));
        assertNull(this.get(-3, -16));
    }

    @Test
    void anAreaAsLargeAsTheTableLosesNothing() {
        for (int x = -APART / 2; x < APART / 2; x += 5) {
            for (int z = -APART / 2; z < APART / 2; z += 7) {
                this.put(x, z, x & 255, z & 63);
            }
        }
        for (int x = -APART / 2; x < APART / 2; x += 5) {
            for (int z = -APART / 2; z < APART / 2; z += 7) {
                assertEquals(new Column(x & 255, z & 63), this.get(x, z));
            }
        }
    }

    @Test
    void aFarTileTakesThePlaceOfTheWholeTile() {
        this.put(3, 4, 70, 70);
        this.put(5, 4, 71, 71);
        this.put(3 + APART, 4, 90, 90);
        assertNull(this.get(3, 4));
        assertNull(this.get(5, 4));
        assertNull(this.get(5 + APART, 4));
        assertEquals(new Column(90, 90), this.get(3 + APART, 4));
    }

    @Test
    void worldsOfAnotherHeightAreKeptApart() {
        this.put(3, 4, 70, 70);
        assertNull(this.table.get(3, 4, MIN_Y, HEIGHT + 16));
        assertNull(this.table.get(3, 4, MIN_Y - 16, HEIGHT));
    }
}
