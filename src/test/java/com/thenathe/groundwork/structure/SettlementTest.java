package com.thenathe.groundwork.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.terrain.Rect;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SettlementTest {
    /** A house of the given size with its corner at x, z. */
    private static Rect house(int x, int z, int width, int depth) {
        return new Rect(x, z, x + width - 1, z + depth - 1);
    }

    /** Rooms of nine by nine built wall to wall in a block of the given size. */
    private static List<Rect> keep(int roomsAcross, int roomsDeep) {
        List<Rect> rooms = new ArrayList<>();
        for (int row = 0; row < roomsDeep; row++) {
            for (int column = 0; column < roomsAcross; column++) {
                rooms.add(house(column * 9, row * 9, 9, 9));
            }
        }
        return rooms;
    }

    @Test
    void housesAlongAStreetAreASettlement() {
        List<Rect> houses = new ArrayList<>();
        for (int plot = 0; plot < 6; plot++) {
            houses.add(house(plot * 12, 0, 8, 7));
            houses.add(house(plot * 12, 12, 9, 8));
        }
        assertEquals(12, Settlement.countStandingFree(houses));
        assertTrue(Settlement.isOne(houses));
    }

    @Test
    void roomsBuiltWallToWallAreOneBuilding() {
        List<Rect> castle = keep(6, 5);
        assertEquals(0, Settlement.countStandingFree(castle));
        assertFalse(Settlement.isOne(castle));
    }

    @Test
    void aCastleWithTwoOutbuildingsIsStillACastle() {
        List<Rect> castle = keep(6, 5);
        castle.add(house(80, 0, 7, 7));
        castle.add(house(-30, 10, 7, 7));
        assertEquals(2, Settlement.countStandingFree(castle));
        assertFalse(Settlement.isOne(castle));
    }

    @Test
    void aFewHutsBesideAGreatHallAreNotASettlement() {
        // Three free buildings would do, but they are three among thirty-three.
        List<Rect> hall = keep(6, 5);
        hall.add(house(80, 0, 7, 7));
        hall.add(house(80, 20, 7, 7));
        hall.add(house(-30, 10, 7, 7));
        assertEquals(3, Settlement.countStandingFree(hall));
        assertFalse(Settlement.isOne(hall));
    }

    @Test
    void oneBuildingOrTwoTentsAreNotASettlement() {
        assertFalse(Settlement.isOne(List.of()));
        assertFalse(Settlement.isOne(List.of(house(0, 0, 15, 15))));
        assertFalse(Settlement.isOne(List.of(house(0, 0, 6, 6), house(6, 0, 6, 6))));
        assertFalse(Settlement.isOne(List.of(house(0, 0, 6, 6), house(20, 0, 6, 6))));
    }

    @Test
    void threeHousesApartAreTheSmallestSettlement() {
        List<Rect> hamlet = List.of(house(0, 0, 7, 7), house(12, 0, 7, 7), house(6, 14, 7, 7));
        assertTrue(Settlement.isOne(hamlet));
    }

    @Test
    void aTownOfTerracesWithSomeFreeHousesIsASettlement() {
        // The desert village at its densest: ten houses in two terraces and four standing free.
        List<Rect> town = new ArrayList<>();
        for (int plot = 0; plot < 5; plot++) {
            town.add(house(plot * 8, 0, 8, 8));
            town.add(house(plot * 8, 20, 8, 8));
        }
        town.add(house(50, 0, 7, 7));
        town.add(house(50, 20, 7, 7));
        town.add(house(-12, 0, 7, 7));
        town.add(house(-12, 20, 7, 7));
        assertEquals(4, Settlement.countStandingFree(town));
        assertTrue(Settlement.isOne(town));
    }

    @Test
    void aSingleColumnBetweenTwoHousesKeepsThemApart() {
        Rect one = house(0, 0, 5, 5);
        assertEquals(0, Settlement.countStandingFree(List.of(one, house(5, 0, 5, 5))));
        assertEquals(0, Settlement.countStandingFree(List.of(one, house(5, 5, 5, 5))));
        assertEquals(0, Settlement.countStandingFree(List.of(one, house(2, 2, 5, 5))));
        assertEquals(2, Settlement.countStandingFree(List.of(one, house(6, 0, 5, 5))));
        assertEquals(2, Settlement.countStandingFree(List.of(one, house(6, 6, 5, 5))));
    }

    @Test
    void theMeasuredExtremesFallOnTheirOwnSides() {
        // The sparsest village measured: 4 free of 14. The fullest other structure: an end city, 2 free of 47.
        assertTrue(4 >= Settlement.FEWEST_STANDING_FREE && 4 * Settlement.ONE_IN >= 14);
        assertFalse(2 >= Settlement.FEWEST_STANDING_FREE && 2 * Settlement.ONE_IN >= 47);
    }
}
