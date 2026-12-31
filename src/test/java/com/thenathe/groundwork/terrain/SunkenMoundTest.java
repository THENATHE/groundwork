package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SunkenMoundTest {
    private static final int WATER_SURFACE = 62;

    @Test
    void aHeapUnderOneColumnJustOffTheSeaFloorCoversItsNeighbours() {
        List<SunkenMound.Settled> settled = List.of(new SunkenMound.Settled(0, 0, 40, 1));

        assertEquals(40, SunkenMound.top(0, 0, settled));
        assertEquals(40, SunkenMound.top(1, 0, settled));
        assertEquals(40, SunkenMound.top(0, -1, settled));
        assertEquals(SunkenMound.NONE, SunkenMound.top(2, 0, settled));
    }

    @Test
    void aHeapIsRoundedAndNeverHigherThanTheFloorItSupports() {
        List<SunkenMound.Settled> settled = List.of(new SunkenMound.Settled(0, 0, 45, 6));

        int previous = SunkenMound.top(0, 0, settled);
        assertEquals(45, previous);
        for (int distance = 1; distance < 9; distance++) {
            int top = SunkenMound.top(distance, 0, settled);
            assertTrue(top <= previous, "the heap falls away from the floor");
            assertTrue(previous - top <= 2, "no wall at distance " + distance);
            previous = top;
        }
        assertEquals(SunkenMound.NONE, SunkenMound.top(9, 0, settled));
    }

    @Test
    void aLongKeelGetsARidgeWithSlopingSides() {
        List<SunkenMound.Settled> keel = List.of(new SunkenMound.Settled(0, 0, 44, 4), new SunkenMound.Settled(1, 0, 44, 4),
                new SunkenMound.Settled(2, 0, 44, 4));

        assertEquals(44, SunkenMound.top(1, 0, keel));
        assertTrue(SunkenMound.top(1, 2, keel) < 44);
        assertTrue(SunkenMound.top(1, 2, keel) > 40);
        assertTrue(SunkenMound.top(1, 4, keel) <= SunkenMound.top(1, 2, keel));
    }

    @Test
    void aMoundAlwaysLeavesThreeBlocksOfWaterAboveIt() {
        assertEquals(WATER_SURFACE - 3, SunkenMound.underWater(WATER_SURFACE - 1, WATER_SURFACE, 10));
        assertEquals(50, SunkenMound.underWater(50, WATER_SURFACE, 10));
        assertEquals(SunkenMound.NONE, SunkenMound.underWater(60, WATER_SURFACE, 2));
        assertEquals(SunkenMound.NONE, SunkenMound.underWater(SunkenMound.NONE, WATER_SURFACE, 10));
    }

    @Test
    void aHullAfloatGetsNoMound() {
        assertFalse(SunkenMound.hasSunk(WATER_SURFACE - 5, WATER_SURFACE, 20));
        assertTrue(SunkenMound.hasSunk(WATER_SURFACE - 6, WATER_SURFACE, 20));
        assertFalse(SunkenMound.hasSunk(WATER_SURFACE - 6, WATER_SURFACE, 2));
    }
}
