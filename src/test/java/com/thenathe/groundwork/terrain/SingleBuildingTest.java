package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SingleBuildingTest {
    /** The worked example of the specification: a 9 by 9 building at 68 on flat ground at 64. */
    private static final PieceShape RAISED = Land.house(0, 0, 0, 9, 9, 68);

    private static TerrainShape around(NaturalGround ground, Land.Settings settings, boolean village, PieceShape piece) {
        return Land.terrain(ground, Land.structure(village, settings, ground, piece));
    }

    @Test
    void theWorkedExampleGivesItsValues() {
        NaturalGround ground = Land.flat(64);
        StructureShape structure = Land.structure(false, Land.settings().roughness(0.0), ground, RAISED);
        Site site = structure.sites().getFirst();
        assertEquals(2, site.marginWidth());
        assertEquals(4.0, site.edgeDifference());
        assertEquals(6.0, site.amplitudeLimit());
        assertEquals(10.0, site.fadeLength());

        TerrainShape terrain = Land.terrain(ground, structure);
        // Pad and margin: every column within 2.5 of the ground floor.
        assertEquals(68, terrain.surface(4, 4));
        assertEquals(68, terrain.surface(10, 4));
        assertEquals(68, terrain.surface(10, 9));
        // Half way down the fade, on either side of an excess distance of 5.
        assertEquals(66, terrain.surface(15, 4));
        assertEquals(66, terrain.surface(16, 4));
        // At the end of the fade and beyond, the column is not touched.
        assertFalse(terrain.column(21, 4).changesBlocks());
        assertFalse(terrain.column(40, 4).changesBlocks());
        // Along a line away from the building the surface never rises and never steps by more than a block.
        for (int x = 8; x < 40; x++) {
            int step = terrain.surface(x, 4) - terrain.surface(x + 1, 4);
            assertTrue(step == 0 || step == 1, "step of " + step + " at " + x);
        }
    }

    @Test
    void onFlatGroundAtItsOwnLevelNothingChanges() {
        NaturalGround ground = Land.flat(68);
        TerrainShape terrain = around(ground, Land.settings(), false, RAISED);
        for (int[] column : Land.columns(-40, -40, 48, 48)) {
            assertEquals(68, terrain.surface(column[0], column[1]));
            assertFalse(terrain.column(column[0], column[1]).raised() || terrain.column(column[0], column[1]).cut());
        }
    }

    @Test
    void everyPadColumnIsAtTheLevelWhateverTheGroundDoes() {
        NaturalGround rough = Land.dry((x, z) -> 68 + Math.floorMod(x * 7 + z * 13, 9) - 4);
        TerrainShape terrain = around(rough, Land.settings(), false, RAISED);
        for (int[] column : Land.columns(-1, -1, 9, 9)) {
            assertEquals(68, terrain.surface(column[0], column[1]), "pad column " + column[0] + ", " + column[1]);
        }
    }

    @Test
    void noRimStandsBesideABuilding() {
        // Flat ground at the building's level with one bump a block high, two blocks beyond the margin.
        NaturalGround ground = Land.dry((x, z) -> x == 13 && z == 4 ? 69 : 68);
        for (boolean village : new boolean[]{false, true}) {
            TerrainShape terrain = around(ground, Land.settings(), village, RAISED);
            assertEquals(68, terrain.surface(13, 4));
        }
    }

    @Test
    void theSurfaceLeavesARaisedBuildingDownhillAndASunkOneUphill() {
        Land.Settings even = Land.settings().roughness(0.0);
        TerrainShape raised = around(Land.flat(64), even, false, RAISED);
        TerrainShape sunk = around(Land.flat(73), even, false, RAISED);
        for (int x = 8; x < 45; x++) {
            assertTrue(raised.surface(x + 1, 4) <= raised.surface(x, 4));
            assertTrue(sunk.surface(x + 1, 4) >= sunk.surface(x, 4));
        }
        for (int step = 0; step < 30; step++) {
            assertTrue(raised.surface(9 + step + 1, 9 + step + 1) <= raised.surface(9 + step, 9 + step));
        }
    }

    @Test
    void nothingBeyondTheReachIsTouched() {
        int[][] radii = {{4, 4}, {16, 24}, {32, 32}, {8, 32}};
        for (int[] radius : radii) {
            for (int difference : new int[]{-20, -6, 3, 20}) {
                Land.Settings settings = Land.settings().radii(radius[0], radius[1]);
                NaturalGround ground = Land.flat(68 - difference);
                TerrainShape terrain = around(ground, settings, false, RAISED);
                int reach = StructureShape.reach(settings.build(), null);
                Rect floor = new Rect(0, 0, 8, 8);
                for (int[] column : Land.columns(-50, -50, 58, 58)) {
                    if (floor.distanceSquared(column[0], column[1]) > reach * reach) {
                        assertFalse(terrain.column(column[0], column[1]).changesBlocks(),
                                "radii " + radius[0] + "/" + radius[1] + ", column " + column[0] + ", " + column[1]);
                    }
                }
            }
        }
    }

    @Test
    void theFadeGrowsWithTheEdgeDifferenceBetweenItsLimits() {
        Land.Settings settings = Land.settings();
        double before = 0.0;
        for (int difference = 0; difference <= 20; difference++) {
            Site site = Land.structure(false, settings, Land.flat(68 - difference), RAISED).sites().getFirst();
            assertEquals(difference, site.edgeDifference());
            assertTrue(site.fadeLength() >= before);
            assertTrue(site.fadeLength() >= 8.0, "never below half the slope radius");
            assertTrue(site.fadeLength() <= (difference >= 8 ? 24.0 : 16.0), "edge " + difference + " fades over " + site.fadeLength());
            before = site.fadeLength();
        }
        // A step of the big step or more gets the wide radius, and so does a wide base with a smaller one.
        assertEquals(24.0, Land.structure(false, settings, Land.flat(58), RAISED).sites().getFirst().fadeLength());
        PieceShape wide = new PieceShape(0, RAISED.box(), RAISED.groundFloor(), 81, 68, true, false, true);
        assertEquals(17.5, Land.structure(false, settings, Land.flat(61), wide).sites().getFirst().fadeLength());
        assertEquals(16.0, Land.structure(false, settings, Land.flat(61), RAISED).sites().getFirst().fadeLength());
        // A village building starts from the village radius.
        assertEquals(6.0, Land.structure(true, settings, Land.flat(67), RAISED).sites().getFirst().fadeLength());
    }

    @Test
    void theBlendNeverMovesAColumnFurtherThanTheAmplitudeLimit() {
        // Level ground with a cliff 30 high that begins six blocks from the building: a feature of the land.
        NaturalGround ground = Land.dry((x, z) -> x >= 15 ? 98 : 68);
        StructureShape structure = Land.structure(false, Land.settings(), ground, RAISED);
        double limit = structure.sites().getFirst().amplitudeLimit();
        assertEquals(3.0, limit);
        TerrainShape terrain = Land.terrain(ground, structure);
        for (int[] column : Land.columns(-30, -30, 38, 38)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            assertTrue(Math.abs(shaped.top() - shaped.natural()) <= limit + 0.5, "column " + column[0] + ", " + column[1]);
        }
    }

    @Test
    void withCuttingOffNothingOutsideABoxEndsLower() {
        NaturalGround hill = Land.dry((x, z) -> 68 + Math.max(0, x - 2));
        PieceShape house = Land.houseWithEaves(0, 0, 0, 9, 9, 68, 1);
        TerrainShape terrain = around(hill, Land.settings().cutHills(false), false, house);
        boolean clearedInside = false;
        for (int[] column : Land.columns(-30, -30, 38, 38)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            if (house.box().covers(column[0], column[1])) {
                // Its own box is cleared all the same, as the game would have cleared it.
                assertTrue(shaped.top() <= 68);
                clearedInside |= shaped.cut();
            } else {
                assertFalse(shaped.cut(), "column " + column[0] + ", " + column[1]);
            }
        }
        assertTrue(clearedInside);
    }

    @Test
    void withNoFillHeightNothingIsRaised() {
        NaturalGround hollow = Land.dry((x, z) -> x < 4 ? 64 : 70);
        TerrainShape terrain = around(hollow, Land.settings().maxFillHeight(0), false, RAISED);
        for (int[] column : Land.columns(-30, -30, 38, 38)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            assertFalse(shaped.raised(), "column " + column[0] + ", " + column[1]);
            assertTrue(shaped.solidFrom() == ColumnShape.NOTHING || shaped.cut());
        }
    }

    @Test
    void theMarginIsInProportionToTheBuilding() {
        assertEquals(1, Site.marginWidth(7));
        assertEquals(2, Site.marginWidth(9));
        assertEquals(2, Site.marginWidth(13));
        assertEquals(3, Site.marginWidth(15));
        assertEquals(3, Site.marginWidth(40));
        assertEquals(1, Site.marginWidth(3));
    }

    @Test
    void aBuildingFarAboveItsGroundIsLeftAsBuilt() {
        // More than the fill height above the ground under all of it: a deck or a tower on a spire.
        StructureShape raisedOnPurpose = Land.structure(false, Land.settings(), Land.flat(40), RAISED);
        assertTrue(raisedOnPurpose.buildings().isEmpty());
        assertEquals(1, raisedOnPurpose.keptBoxes().size());
        // Half over a cliff it is still seated.
        StructureShape overCliff = Land.structure(false, Land.settings(), Land.dry((x, z) -> x < 4 ? 68 : 20), RAISED);
        assertEquals(1, overCliff.buildings().size());
    }
}
