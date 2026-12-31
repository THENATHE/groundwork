package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Made ground beside natural water: it comes down to the shore, or runs into the lake as a bank, and never stands as a face. */
class ShoreBankTest {
    private static final Land.Settings SETTINGS = Land.settings();
    private static final int BED = Land.WATER_LINE - 4;

    /** A lake west of x = 0 and flat land one block above the water east of it. */
    private static final NaturalGround LOW_SHORE = Land.withWater((x, z) -> x < 0 ? BED : Land.WATER_LINE + 1);

    /** What a player sees of a column: its ground, or the water standing over it. */
    private static int visible(TerrainShape terrain, NaturalGround ground, int x, int z) {
        ColumnShape column = terrain.column(x, z);
        return Math.max(column.top(), ground.at(x, z).surface());
    }

    @Test
    void groundRaisedNearALakeComesDownToTheShore() {
        // A house seven above the water, twelve blocks inland: its fade would still stand three high at the shore.
        PieceShape house = Land.house(0, 12, 0, 9, 9, Land.WATER_LINE + 7);
        StructureShape structure = Land.structure(true, SETTINGS, LOW_SHORE, house);
        assertFalse(structure.sites().getFirst().banked());
        TerrainShape terrain = Land.terrain(LOW_SHORE, structure);
        boolean raised = false;
        for (int[] column : Land.columns(-12, -12, 10, 20)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            if (column[0] < 0) {
                assertFalse(shaped.changesBlocks(), "water changed at " + column[0] + ", " + column[1]);
                continue;
            }
            // One block for every block from the water, and half a block for rounding. A single block of made
            // ground is no face and is left as it is.
            double allowed = Math.max(Land.WATER_LINE + 2, Land.WATER_LINE + column[0] + 1.5);
            assertTrue(shaped.top() <= allowed, "too high by the water at " + column[0] + ", " + column[1]);
            raised |= shaped.raised();
        }
        assertTrue(raised);
        assertTrue(terrain.surface(0, 4) <= Land.WATER_LINE + 2);
    }

    @Test
    void groundRaisedHighNearALakeHasNoFaceWhereTheWaterStopsCounting() {
        // The land dips to the lake in a hollow, and the house stands across the hollow's top, fourteen above the
        // water. Its pad and margin ask for far more height than one block per block from the shore gives.
        NaturalGround hollow = Land.withWater((x, z) -> x < 0 ? BED : Land.WATER_LINE + 1 + Math.min(13, x / 2));
        PieceShape house = Land.house(0, 13, 0, 9, 9, Land.WATER_LINE + 14);
        TerrainShape terrain = Land.terrain(hollow, Land.structure(true, SETTINGS, hollow, house));
        for (int z = -4; z <= 12; z++) {
            for (int x = 0; x < 12; x++) {
                int step = terrain.surface(x + 1, z) - terrain.surface(x, z);
                assertTrue(step <= 3, "a face of " + step + " at " + x + ", " + z);
            }
        }
        assertTrue(terrain.surface(1, 4) <= Land.WATER_LINE + 4);
    }

    @Test
    void aHouseOnAShoreGetsABankIntoTheLake() {
        // Its pad ends one column from the water and its floor is six above it.
        PieceShape house = Land.house(0, 2, 0, 9, 9, Land.WATER_LINE + 6);
        StructureShape structure = Land.structure(true, SETTINGS, LOW_SHORE, house);
        Site site = structure.sites().getFirst();
        assertTrue(site.banked());
        assertEquals(Land.WATER_LINE, site.waterline());
        assertEquals(1.0, site.bankGrade());
        TerrainShape terrain = Land.terrain(LOW_SHORE, structure);
        for (int z = 0; z <= 8; z++) {
            for (int x = 1; x > -14; x--) {
                int here = visible(terrain, LOW_SHORE, x, z);
                int further = visible(terrain, LOW_SHORE, x - 1, z);
                assertTrue(here - further <= 1 && here >= further, "a face of " + (here - further) + " at " + x + ", " + z);
                // Under the water the bank falls two for one until it meets the bed.
                int bank = terrain.column(x, z).top();
                int bankFurther = terrain.column(x - 1, z).top();
                assertTrue(bank - bankFurther <= 2 || bankFurther == BED, "an underwater face at " + x + ", " + z);
            }
        }
        // The lake loses no more than the bank needs: six columns to the water line, two more to the bed.
        for (int[] column : Land.columns(-30, -30, -1, 40)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            double beyondPad = site.distance(column[0], column[1]) - 1.5;
            if (beyondPad > 8.0) {
                assertFalse(shaped.changesBlocks(), "water changed at " + column[0] + ", " + column[1]);
            } else if (shaped.changesBlocks()) {
                assertTrue(shaped.replacesWater());
            }
        }
        assertTrue(terrain.column(-3, 4).replacesWater());
    }

    @Test
    void aHouseHighOverTheWaterGetsASteeperBankNotAWiderOne() {
        PieceShape house = Land.house(0, 2, 0, 9, 9, Land.WATER_LINE + 16);
        NaturalGround ground = Land.withWater((x, z) -> x < 0 ? BED : Land.WATER_LINE + 16);
        // The ground under the house ends in a drop the terrain did not make: the house hangs over the lake's edge.
        NaturalGround overhang = Land.withWater((x, z) -> x < 6 ? BED : Land.WATER_LINE + 16);
        assertFalse(Land.terrain(ground, Land.structure(true, SETTINGS, ground, house)).column(-1, 4).changesBlocks());
        StructureShape structure = Land.structure(true, SETTINGS, overhang, house);
        Site site = structure.sites().getFirst();
        assertEquals(2.0, site.bankGrade());
        TerrainShape terrain = Land.terrain(overhang, structure);
        assertEquals(Land.WATER_LINE + 16, terrain.surface(1, 4));
        for (int x = 0; x > -9; x--) {
            int step = visible(terrain, overhang, x, 4) - visible(terrain, overhang, x - 1, 4);
            assertTrue(step >= 0 && step <= 3, "a face of " + step + " at " + x);
        }
        assertFalse(terrain.column(-12, 4).changesBlocks());
    }

    @Test
    void aHouseOnACliffFarAboveTheWaterGetsNoBank() {
        PieceShape house = Land.house(0, 2, 0, 9, 9, Land.WATER_LINE + 25);
        NaturalGround overhang = Land.withWater((x, z) -> x < 6 ? BED : Land.WATER_LINE + 25);
        StructureShape structure = Land.structure(true, SETTINGS, overhang, house);
        assertFalse(structure.sites().getFirst().banked());
        // Its floor still gets the base down to the bed, and the lake beside the base stays.
        TerrainShape terrain = Land.terrain(overhang, structure);
        assertTrue(terrain.column(3, 4).replacesWater());
        assertFalse(terrain.column(-2, 4).changesBlocks());
    }

    @Test
    void aLakeUnderACliffTheTerrainMadeIsLeftAlone() {
        // The land itself stands six above the lake; the house on it adds nothing at the edge.
        NaturalGround cliff = Land.withWater((x, z) -> x < 0 ? BED : Land.WATER_LINE + 6);
        PieceShape house = Land.house(0, 3, 0, 9, 9, Land.WATER_LINE + 6);
        TerrainShape terrain = Land.terrain(cliff, Land.structure(true, SETTINGS, cliff, house));
        for (int[] column : Land.columns(-20, -20, -1, 30)) {
            assertFalse(terrain.column(column[0], column[1]).changesBlocks(), "water changed at " + column[0] + ", " + column[1]);
        }
    }

    @Test
    void aBuildingInShallowOpenWaterStandsOnARiseThatSlopesToTheBed() {
        NaturalGround lake = Land.withWater((x, z) -> x < 30 ? BED : Land.WATER_LINE + 1);
        PieceShape tower = Land.house(0, 0, 0, 7, 7, Land.WATER_LINE + 4);
        StructureShape structure = Land.structure(true, SETTINGS, lake, tower);
        Building building = structure.buildings().getFirst();
        assertTrue(building.footings());
        assertTrue(structure.sites().getFirst().banked());
        TerrainShape terrain = Land.terrain(lake, structure);
        // Out from the middle of each wall the ground falls a block at a time to the water and then to the bed.
        for (int x = -2; x >= -12; x--) {
            int here = visible(terrain, lake, x, 3);
            int further = visible(terrain, lake, x - 1, 3);
            assertTrue(here - further >= 0 && here - further <= 2, "a face of " + (here - further) + " at " + x);
        }
        assertEquals(Land.WATER_LINE, visible(terrain, lake, -8, 3));
        assertFalse(terrain.column(-12, 3).changesBlocks());
    }

    @Test
    void aBuildingInDeepOpenWaterGetsARiseAtTheSurfaceAndAStraightBaseBelow() {
        int deepBed = Land.WATER_LINE - 20;
        NaturalGround lake = Land.withWater((x, z) -> x < 60 ? deepBed : Land.WATER_LINE + 1);
        PieceShape tower = Land.house(0, 0, 0, 7, 7, Land.WATER_LINE + 4);
        StructureShape structure = Land.structure(true, SETTINGS, lake, tower);
        Building building = structure.buildings().getFirst();
        TerrainShape terrain = Land.terrain(lake, structure);
        int widest = 0;
        for (int[] column : Land.columns(-20, -20, 26, 26)) {
            ColumnShape shape = terrain.column(column[0], column[1]);
            if (!shape.changesBlocks()) {
                continue;
            }
            // Whatever is made stands on the bed, and nothing made lies deeper than four under the surface.
            assertTrue(shape.top() >= Land.WATER_LINE - 4, "the lake filled at " + column[0] + ", " + column[1]);
            if (!building.onPad(column[0], column[1])) {
                widest = Math.max(widest, Math.max(-column[0], column[0] - 6));
            }
        }
        // A doorstep, four blocks down to the water at one a block, then two more columns under it.
        assertTrue(widest >= 5 && widest <= 9, "the rise reaches " + widest + " from the walls");
        assertTrue(terrain.surface(-5, 3) > Land.WATER_LINE && terrain.surface(-5, 3) < Land.WATER_LINE + 4);
    }

    @Test
    void aColumnOfABankGetsTheSameAnswerWhicheverChunkAsks() {
        PieceShape house = Land.house(0, 2, 0, 9, 9, Land.WATER_LINE + 6);
        TerrainShape whole = Land.terrain(LOW_SHORE, Land.structure(true, SETTINGS, LOW_SHORE, house));
        for (int chunkX = -2; chunkX <= 1; chunkX++) {
            for (int chunkZ = -2; chunkZ <= 1; chunkZ++) {
                Rect chunk = new Rect(chunkX * 16, chunkZ * 16, chunkX * 16 + 15, chunkZ * 16 + 15);
                TerrainShape here = whole.near(chunk);
                for (int[] column : Land.columns(chunk.minX(), chunk.minZ(), chunk.maxX(), chunk.maxZ())) {
                    assertEquals(whole.column(column[0], column[1]), here.column(column[0], column[1]));
                }
            }
        }
    }
}
