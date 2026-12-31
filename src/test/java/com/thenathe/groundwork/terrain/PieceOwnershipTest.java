package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PieceOwnershipTest {
    private static final Land.Settings SETTINGS = Land.settings();

    @Test
    void aNeighbourNineBlocksHigherLeavesTheLowerBoxClear() {
        // A hillside rising one block per block; two houses side by side, their floors nine blocks apart.
        NaturalGround hill = Land.dry((x, z) -> 64 + x);
        PieceShape lower = Land.house(0, 0, 0, 9, 9, 66);
        PieceShape higher = Land.house(1, 9, 0, 9, 9, 75);
        TerrainShape terrain = Land.terrain(hill, Land.structure(true, SETTINGS, hill, lower, higher));
        for (int[] column : Land.columns(0, 0, 8, 8)) {
            assertTrue(terrain.surface(column[0], column[1]) <= 66, "column " + column[0] + ", " + column[1]);
        }
        for (int[] column : Land.columns(10, 1, 16, 7)) {
            assertEquals(75, terrain.surface(column[0], column[1]));
        }
    }

    @Test
    void aMarginNeverEntersAnotherBuildingsBox() {
        // Level ground at 73. The lower house's margin would reach under the eaves of the higher one.
        NaturalGround ground = Land.flat(73);
        PieceShape lower = Land.house(0, 0, 0, 9, 9, 66);
        PieceShape higher = Land.houseWithEaves(1, 13, 0, 9, 9, 73, 3);
        StructureShape structure = Land.structure(true, SETTINGS, ground, lower, higher);
        TerrainShape terrain = Land.terrain(ground, structure);
        assertEquals(0.0, structure.buildingOf(0).site().excess(10, 4), "the column is within the lower margin");
        assertTrue(higher.box().covers(10, 4));
        assertEquals(73, terrain.surface(10, 4));
        assertEquals(66, terrain.surface(9, 4));
        // And the other way round: under the lower one's eaves, the higher one's margin adds nothing.
        PieceShape lowerWithEaves = Land.houseWithEaves(0, 0, 0, 9, 9, 66, 3);
        PieceShape higherPlain = Land.house(1, 14, 0, 9, 9, 73);
        NaturalGround low = Land.flat(66);
        TerrainShape other = Land.terrain(low, Land.structure(true, SETTINGS, low, lowerWithEaves, higherPlain));
        for (int[] column : Land.columns(-3, -3, 11, 11)) {
            assertTrue(other.surface(column[0], column[1]) <= 66, "column " + column[0] + ", " + column[1]);
        }
    }

    @Test
    void whereBoxesOverlapNothingIsAddedOverTheLowerBuilding() {
        // The higher house reaches two rows over the lower one; the ground there is below the higher floor.
        NaturalGround ground = Land.dry((x, z) -> x < 9 ? 66 : 74);
        PieceShape lower = Land.house(0, 0, 0, 9, 9, 66);
        PieceShape higher = Land.house(1, 7, 0, 9, 9, 76);
        StructureShape structure = Land.structure(true, SETTINGS, ground, lower, higher);
        assertEquals(2, structure.buildings().size());
        TerrainShape terrain = Land.terrain(ground, structure);
        for (int[] column : Land.columns(0, 0, 8, 8)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            assertEquals(66, shaped.top(), "column " + column[0] + ", " + column[1]);
            assertFalse(shaped.hasRoom());
        }
        assertEquals(76, terrain.surface(10, 4));
    }

    @Test
    void clearingUnderAHigherFloorStopsTwoBlocksBelowIt() {
        // The same pair set into a hill that stands above both floors.
        NaturalGround hill = Land.flat(74);
        PieceShape lower = Land.house(0, 0, 0, 9, 9, 66);
        PieceShape higher = Land.house(1, 7, 0, 9, 9, 72);
        TerrainShape terrain = Land.terrain(hill, Land.structure(true, SETTINGS, hill, lower, higher));
        ColumnShape shared = terrain.column(8, 4);
        assertEquals(72, shared.top());
        assertEquals(74, shared.clearTo());
        assertEquals(67, shared.roomFrom());
        assertEquals(70, shared.roomTo());
        assertTrue(shared.solidAt(71) && shared.solidAt(72) && shared.solidAt(66));
        assertTrue(shared.clearAt(70) && shared.clearAt(67) && shared.clearAt(73));
        // Beside the higher house the lower one's box is cleared to the sky.
        ColumnShape open = terrain.column(2, 4);
        assertEquals(66, open.top());
        assertEquals(74, open.clearTo());
        assertFalse(open.hasRoom());
    }

    @Test
    void anOpenBoxIsClearedToTheSkyAndAPocketToItsOwnTop() {
        PieceShape house = Land.houseWithEaves(0, 0, 0, 9, 9, 66, 1);
        // A hill a few blocks over the floor at one end: an open building.
        NaturalGround slope = Land.dry((x, z) -> 64 + Math.max(0, x));
        StructureShape open = Land.structure(true, SETTINGS, slope, house);
        assertFalse(open.buildings().getFirst().pocket());
        TerrainShape cleared = Land.terrain(slope, open);
        for (int[] column : Land.columns(-1, -1, 9, 9)) {
            ColumnShape shaped = cleared.column(column[0], column[1]);
            assertTrue(shaped.top() <= 66);
            if (shaped.natural() > 66) {
                assertEquals(shaped.natural(), shaped.clearTo());
            }
        }
        // Deep inside a hill: a pocket. Its box is cleared, the hill above and around it stays.
        NaturalGround mountain = Land.flat(100);
        StructureShape set = Land.structure(true, SETTINGS, mountain, house);
        assertTrue(set.buildings().getFirst().pocket());
        assertTrue(set.sites().isEmpty());
        TerrainShape pocket = Land.terrain(mountain, set);
        for (int[] column : Land.columns(-12, -12, 20, 20)) {
            ColumnShape shaped = pocket.column(column[0], column[1]);
            assertEquals(100, shaped.top(), "the hill keeps its surface");
            assertEquals(house.box().covers(column[0], column[1]), shaped.hasRoom());
            if (shaped.hasRoom()) {
                assertEquals(67, shaped.roomFrom());
                assertEquals(house.box().maxY(), shaped.roomTo());
                assertTrue(shaped.solidAt(66));
            }
        }
    }

    @Test
    void aPocketNeedsTheHillOverHalfOfItsBox() {
        PieceShape house = Land.house(0, 0, 0, 10, 8, 66);
        int aboveTheBox = house.box().maxY() + 2;
        // The hill covers the columns west of the line; the rest stands at the floor.
        for (int covered = 0; covered <= 10; covered++) {
            int line = covered;
            NaturalGround ground = Land.dry((x, z) -> x < line ? aboveTheBox : 66);
            StructureShape structure = Land.structure(true, SETTINGS, ground, house);
            assertEquals(covered >= 5, structure.buildings().getFirst().pocket(), covered + " of 10 rows covered");
        }
        // One block above the top of the box is not enough.
        NaturalGround shallow = Land.flat(house.box().maxY() + 1);
        assertFalse(Land.structure(true, SETTINGS, shallow, house).buildings().getFirst().pocket());
    }

    @Test
    void noGroundIsRaisedIntoAKeptPiece() {
        // A beached boat on its keel beside a house whose floor is eight blocks above the ground.
        NaturalGround ground = Land.flat(64);
        Rect post = new Rect(12, 0, 12, 0);
        PieceShape hut = new PieceShape(1, new Box(12, 67, 0, 18, 74, 8), List.of(post), 63, 66, true, true, false);
        PieceShape house = Land.house(0, 0, 0, 9, 9, 72);
        StructureShape structure = Land.structure(true, SETTINGS, ground, house, hut);
        assertEquals(1, structure.buildings().size());
        assertEquals(List.of(hut.box()), structure.keptBoxes());
        TerrainShape terrain = Land.terrain(ground, structure);
        boolean raisedBeside = false;
        for (int[] column : Land.columns(12, 0, 18, 8)) {
            assertTrue(terrain.surface(column[0], column[1]) <= 66, "column " + column[0] + ", " + column[1]);
        }
        for (int[] column : Land.columns(9, 10, 20, 12)) {
            raisedBeside |= terrain.surface(column[0], column[1]) > 66;
        }
        assertTrue(raisedBeside, "the bank does rise beside the hut");
    }

    @Test
    void aPieceStandingOnAnotherIsNotABuilding() {
        NaturalGround ground = Land.flat(64);
        PieceShape terrace = Land.house(0, 0, 0, 20, 20, 64);
        PieceShape onTop = Land.house(1, 4, 4, 9, 9, 73);
        StructureShape structure = Land.structure(false, SETTINGS, ground, terrace, onTop);
        assertEquals(1, structure.buildings().size());
        assertEquals(0, structure.buildings().getFirst().piece().index());
        // A house that only reaches over a lower neighbour's edge stands on its own ground.
        PieceShape besideIt = Land.house(1, 18, 0, 9, 9, 73);
        assertEquals(2, Land.structure(false, SETTINGS, Land.flat(70), terrace, besideIt).buildings().size());
    }

    @Test
    void everyRaiseIsAWholeColumn() {
        NaturalGround rough = Land.dry((x, z) -> 60 + Math.floorMod(x * 5 + z * 11, 7));
        TerrainShape terrain = Land.terrain(rough, Land.structure(true, SETTINGS, rough,
                Land.house(0, 0, 0, 9, 9, 70), Land.house(1, 15, 3, 7, 7, 66)));
        int raised = 0;
        for (int[] column : Land.columns(-30, -30, 50, 40)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            if (!shaped.raised()) {
                continue;
            }
            raised++;
            assertTrue(shaped.solidFrom() <= shaped.natural() + 1, "air under the fill at " + column[0] + ", " + column[1]);
            for (int y = shaped.natural() + 1; y <= shaped.top(); y++) {
                assertTrue(shaped.solidAt(y));
            }
        }
        assertTrue(raised > 100);
    }

    @Test
    void aPadGoesDownToTheGroundHoweverDeepTheDrop() {
        // The east third of the floor hangs over a drop of 100 blocks.
        NaturalGround cliff = Land.dry((x, z) -> x < 6 ? 170 : 70);
        TerrainShape terrain = Land.terrain(cliff, Land.structure(true, SETTINGS, cliff, Land.house(0, 0, 0, 9, 9, 170)));
        for (int[] column : Land.columns(6, 0, 9, 8)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            assertEquals(170, shaped.top());
            assertEquals(71, shaped.solidFrom());
        }
        // On its own ground the pad still fills caves, as deep as maxUnderfillDepth.
        assertEquals(170 - 48, terrain.column(2, 4).solidFrom());
    }
}
