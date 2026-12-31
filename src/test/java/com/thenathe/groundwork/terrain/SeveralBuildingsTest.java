package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SeveralBuildingsTest {
    private static final Land.Settings EVEN = Land.settings().roughness(0.0);

    @Test
    void betweenTwoBuildingsAtGroundLevelNothingChanges() {
        NaturalGround ground = Land.flat(70);
        TerrainShape terrain = Land.terrain(ground, Land.structure(true, Land.settings(), ground,
                Land.house(0, 0, 0, 9, 9, 70), Land.house(1, 16, 0, 9, 9, 70)));
        for (int[] column : Land.columns(-30, -30, 55, 38)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            assertFalse(shaped.raised() || shaped.cut(), "column " + column[0] + ", " + column[1]);
        }
    }

    @Test
    void midwayBetweenTwoLevelsTheYardIsTheirAverage() {
        // Floors at 70 and 74 with their ground floors 12 apart; the ground between is at 72 with a bump at the middle.
        NaturalGround ground = Land.dry((x, z) -> x == 14 && z == 4 ? 74 : 72);
        TerrainShape terrain = Land.terrain(ground, Land.structure(false, EVEN, ground,
                Land.house(0, 0, 0, 9, 9, 70), Land.house(1, 20, 0, 9, 9, 74)));
        assertEquals(72, terrain.surface(14, 4));
        assertEquals(70, terrain.surface(9, 4));
        assertEquals(74, terrain.surface(19, 4));
    }

    @Test
    void twoHousesNeverCountForMoreThanOne() {
        // Two floors at 70 on ground at 64: the yard between them is raised towards 70 and never past it.
        NaturalGround ground = Land.flat(64);
        PieceShape west = Land.house(0, 0, 0, 9, 9, 70);
        TerrainShape pair = Land.terrain(ground, Land.structure(true, EVEN, ground, west, Land.house(1, 14, 0, 9, 9, 70)));
        for (int[] column : Land.columns(-30, -30, 55, 38)) {
            int top = pair.surface(column[0], column[1]);
            assertTrue(top >= 64 && top <= 70, "column " + column[0] + ", " + column[1] + " at " + top);
        }
        assertEquals(70, pair.surface(11, 4));
        // With only one site near, its weight is the whole weight: a far neighbour changes nothing.
        TerrainShape alone = Land.terrain(ground, Land.structure(true, EVEN, ground, west));
        TerrainShape withFarNeighbour = Land.terrain(ground, Land.structure(true, EVEN, ground, west, Land.house(1, 90, 0, 9, 9, 70)));
        for (int[] column : Land.columns(-30, -30, 38, 38)) {
            assertEquals(alone.surface(column[0], column[1]), withFarNeighbour.surface(column[0], column[1]));
        }
    }

    /** The most ground a neighbour may add at a column beside a building: two per block from its pad's last column. */
    private static double wallLimit(Site site, int x, int z) {
        return site.level() + FadeCurve.bank(2.0, site.distance(x, z) - 1.0, site.marginWidth() - 0.5 + site.fadeLength());
    }

    @Test
    void aStepBetweenCloseNeighboursIsSharedOut() {
        // A floor at ground level and a neighbour six blocks higher with five columns between their floors: too
        // little room for a gentle slope. The ground runs from one pad to the other in even steps, with no single
        // face taking the whole difference.
        NaturalGround ground = Land.flat(64);
        StructureShape structure = Land.structure(true, EVEN, ground, Land.house(0, 0, 0, 9, 9, 64), Land.house(1, 14, 0, 9, 9, 70));
        TerrainShape terrain = Land.terrain(ground, structure);
        assertEquals(64, terrain.surface(9, 4));
        assertEquals(70, terrain.surface(13, 4));
        for (int x = 8; x < 14; x++) {
            int riser = terrain.surface(x + 1, 4) - terrain.surface(x, 4);
            assertTrue(riser >= 0 && riser <= 2, "a riser of " + riser + " at " + x);
        }
        // Three columns between the floors, the least the village layout leaves, and a step of two: one block at a time.
        StructureShape close = Land.structure(true, EVEN, Land.flat(65), Land.house(0, 0, 0, 9, 9, 64), Land.house(1, 12, 0, 9, 9, 66));
        TerrainShape closeTerrain = Land.terrain(Land.flat(65), close);
        assertEquals(64, closeTerrain.surface(9, 4));
        assertEquals(65, closeTerrain.surface(10, 4));
        assertEquals(66, closeTerrain.surface(11, 4));
    }

    @Test
    void addedGroundNeverWallsTheLowerBuildingIn() {
        // A floor at ground level and a neighbour 22 higher with ten columns between their floors. The ground
        // between climbs from the lower pad at two per block at most, and no single face is taller than the big step.
        NaturalGround ground = Land.flat(64);
        StructureShape structure = Land.structure(false, EVEN, ground, Land.house(0, 0, 0, 9, 9, 64), Land.house(1, 19, 0, 9, 9, 86));
        Site lower = structure.buildingOf(0).site();
        TerrainShape terrain = Land.terrain(ground, structure);
        for (int[] column : Land.columns(-20, -20, 18, 28)) {
            assertTrue(terrain.surface(column[0], column[1]) <= Math.floor(wallLimit(lower, column[0], column[1]) + 0.5), "column " + column[0] + ", " + column[1]);
        }
        for (int x = 8; x < 19; x++) {
            int riser = terrain.surface(x + 1, 4) - terrain.surface(x, 4);
            assertTrue(riser >= 0 && riser <= 8, "a riser of " + riser + " at " + x);
        }
        // Wall to wall with a step of 22 there is no room at all: the lower pad stays whole and the face stands
        // beside the higher one.
        StructureShape tight = Land.structure(false, EVEN, ground, Land.house(0, 0, 0, 9, 9, 64), Land.house(1, 12, 0, 9, 9, 86));
        TerrainShape tightTerrain = Land.terrain(ground, tight);
        assertEquals(64, tightTerrain.surface(9, 4));
        assertTrue(tightTerrain.surface(10, 4) <= 66);
        assertEquals(86, tightTerrain.surface(11, 4));
    }

    @Test
    void besideADropTallerThanTheBigStepTheGroundIsBuiltUp() {
        // Alone on a pedestal's height of drop, the building gets a bank around it and no bare pier.
        NaturalGround ground = Land.flat(64);
        TerrainShape lone = Land.terrain(ground, Land.structure(false, EVEN, ground, Land.house(0, 0, 0, 9, 9, 86)));
        for (int x = 9; x < 40; x++) {
            assertTrue(lone.surface(x, 4) - lone.surface(x + 1, 4) <= 8);
        }
    }

    @Test
    void touchingBuildingsAtOneLevelAreOneSite() {
        NaturalGround ground = Land.flat(64);
        StructureShape joined = Land.structure(false, EVEN, ground, Land.house(0, 0, 0, 9, 9, 66), Land.house(1, 9, 0, 6, 9, 66));
        assertEquals(1, joined.sites().size());
        assertEquals(new Rect(0, 0, 14, 8), joined.sites().getFirst().floorBounds());
        StructureShape stepped = Land.structure(false, EVEN, ground, Land.house(0, 0, 0, 9, 9, 66), Land.house(1, 9, 0, 6, 9, 67));
        assertEquals(2, stepped.sites().size());
    }
}
