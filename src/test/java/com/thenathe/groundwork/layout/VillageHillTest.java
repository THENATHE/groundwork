package com.thenathe.groundwork.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VillageHillTest {
    /** Houses on a grid, 20 blocks apart, on ground rising {@code slope} blocks per block eastwards from height 70. */
    private static VillageHill gentleSlope(double slope) {
        VillageHill hill = new VillageHill();
        for (int x = -40; x <= 40; x += 20) {
            for (int z = -40; z <= 40; z += 20) {
                hill.add(x, z, 70 + slope * x, 100);
            }
        }
        return hill;
    }

    @Test
    void followsAnEvenSlope() {
        VillageHill hill = gentleSlope(0.3);
        hill.settle();
        assertEquals(70.0, hill.at(0, 0), 0.01);
        assertEquals(76.0, hill.at(20, 10), 0.01);
        assertEquals(64.0, hill.at(-20, -30), 0.01);
    }

    @Test
    void oneHouseOnASpireDoesNotLiftItsNeighbours() {
        VillageHill hill = gentleSlope(0.0);
        hill.add(0, 0, 90, 100);
        hill.settle();
        // The spire house itself is held near its neighbours' ground, 20 blocks below it.
        assertTrue(hill.at(0, 0) < 74.0, "hill at the spire: " + hill.at(0, 0));
        assertEquals(70.0, hill.at(20, 20), 1.0);
    }

    @Test
    void flattensAVerySteepHill() {
        VillageHill hill = gentleSlope(1.0);
        hill.settle();
        double rise = hill.at(10, 0) - hill.at(0, 0);
        assertTrue(rise < 9.0, "rose " + rise + " over 10 blocks");
    }

    @Test
    void knowsNothingFarFromEveryHouse() {
        VillageHill hill = new VillageHill();
        assertTrue(Double.isNaN(hill.at(0, 0)));
        hill.add(0, 0, 80, 50);
        hill.settle();
        assertEquals(80.0, hill.at(5, 5), 0.01);
    }
}
