package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A natural cliff near a building is kept: the building's ground stops at its edge and the face and its foot stay. */
class CliffTest {
    private static final Land.Settings SETTINGS = Land.settings();
    private static final Land.Settings NO_CLIFFS = Land.settings().cliffHeight(0);
    private static final int BED = Land.WATER_LINE - 4;
    private static final int TOP = Land.WATER_LINE + 14;

    /** A lake west of x = 0 under a cliff fourteen high, and level land on top of it. */
    private static final NaturalGround LAKE_CLIFF = Land.withWater((x, z) -> x < 0 ? BED : TOP);

    /** Dry land that drops twelve blocks west of x = 0. */
    private static final NaturalGround DRY_CLIFF = Land.dry((x, z) -> x < 0 ? 88 : 100);

    private static TerrainShape shaped(NaturalGround ground, Land.Settings settings, PieceShape house) {
        return Land.terrain(ground, Land.structure(true, settings, ground, house));
    }

    private static boolean changesAny(TerrainShape terrain, int minX, int minZ, int maxX, int maxZ) {
        for (int[] column : Land.columns(minX, minZ, maxX, maxZ)) {
            if (terrain.column(column[0], column[1]).changesBlocks()) {
                return true;
            }
        }
        return false;
    }

    private static void assertSame(TerrainShape expected, TerrainShape actual, int minX, int minZ, int maxX, int maxZ) {
        for (int[] column : Land.columns(minX, minZ, maxX, maxZ)) {
            assertEquals(expected.column(column[0], column[1]), actual.column(column[0], column[1]), "column " + column[0] + ", " + column[1]);
        }
    }

    @Test
    void groundRaisedOnAClifftopStopsAtTheEdge() {
        // The house stands four above the clifftop, six columns back from the edge.
        PieceShape house = Land.house(0, 6, 0, 9, 9, 104);
        TerrainShape terrain = shaped(DRY_CLIFF, SETTINGS, house);
        assertFalse(changesAny(terrain, -30, -30, -1, 40), "the land below the cliff was shaped");
        assertTrue(changesAny(terrain, 0, 0, 3, 8), "the clifftop was not blended up to the edge");
        // Without the rule the slope runs on over the edge and buries the face.
        assertTrue(changesAny(shaped(DRY_CLIFF, NO_CLIFFS, house), -30, -30, -1, 40));
    }

    @Test
    void aHouseBackFromACliffOverALakeLeavesFaceAndWater() {
        PieceShape house = Land.house(0, 6, 0, 9, 9, TOP + 3);
        TerrainShape terrain = shaped(LAKE_CLIFF, SETTINGS, house);
        assertFalse(changesAny(terrain, -30, -30, -1, 40), "the lake under the cliff was changed");
        assertTrue(changesAny(terrain, 0, 0, 3, 8));
    }

    @Test
    void aHouseStandingOutOverATallCliffIsBuiltStraightDownAndNoFurther() {
        // Two columns of the floor and the pad beyond them hang over the lake.
        PieceShape house = Land.house(0, -2, 0, 9, 9, TOP);
        StructureShape structure = Land.structure(true, SETTINGS, LAKE_CLIFF, house);
        Building building = structure.buildings().getFirst();
        TerrainShape terrain = Land.terrain(LAKE_CLIFF, structure);
        for (int[] column : Land.columns(-30, -30, -1, 40)) {
            ColumnShape shape = terrain.column(column[0], column[1]);
            if (building.onPad(column[0], column[1])) {
                assertEquals(TOP, shape.top(), "the pad hangs at " + column[0] + ", " + column[1]);
            } else {
                assertFalse(shape.changesBlocks(), "a bank under the cliff at " + column[0] + ", " + column[1]);
            }
        }
        // The same house with the rule off gets the bank the rule is there to stop.
        assertTrue(changesAny(shaped(LAKE_CLIFF, NO_CLIFFS, house), -12, 0, -5, 8));
    }

    @Test
    void aSmallStepRightBesideAHouseIsStillGraded() {
        // Five blocks down, three columns from the wall: the ground a house stands on, not a cliff to keep.
        NaturalGround step = Land.dry((x, z) -> x < 0 ? 95 : 100);
        PieceShape beside = Land.house(0, 2, 0, 9, 9, 100);
        assertTrue(changesAny(shaped(step, SETTINGS, beside), -8, 0, -1, 8));

        // The same step further off is the terrain's own and stays.
        PieceShape away = Land.house(0, 7, 0, 9, 9, 100);
        assertFalse(changesAny(shaped(step, SETTINGS, away), -30, -30, -1, 40));
    }

    @Test
    void groundMadeBesideTheLandACliffCutsOffRunsOutAndDoesNotEndInAWall() {
        // A pit four wide and twelve deep lies north-west of the house. The level land west of the pit is beyond
        // it for the house; the level land south of that is not, and nothing in the terrain parts the two.
        NaturalGround pitted = Land.dry((x, z) -> x >= -4 && x < 0 && z < 0 ? 88 : 100);
        PieceShape house = Land.house(0, 4, -4, 9, 9, 106);
        TerrainShape terrain = shaped(pitted, SETTINGS, house);
        assertFalse(changesAny(terrain, -30, -30, -5, -4));
        assertTrue(terrain.surface(-5, 8) >= 102);
        for (int x = -9; x <= -5; x++) {
            for (int z = -6; z < 8; z++) {
                int step = Math.abs(terrain.surface(x, z + 1) - terrain.surface(x, z));
                assertTrue(step <= 1, "a step of " + step + " at " + x + ", " + z);
            }
        }
    }

    @Test
    void aTallCliffRightBesideAHouseIsKept() {
        PieceShape house = Land.house(0, 2, 0, 9, 9, 100);
        assertFalse(changesAny(shaped(DRY_CLIFF, SETTINGS, house), -30, -30, -1, 40));
    }

    @Test
    void aHouseAtTheFootOfACliffStillGetsItsCut() {
        // The cliff rises away from the house; only drops away from a building are kept as they are.
        NaturalGround rising = Land.dry((x, z) -> x < 0 ? 112 : 100);
        PieceShape house = Land.house(0, 2, 0, 9, 9, 100);
        assertSame(shaped(rising, NO_CLIFFS, house), shaped(rising, SETTINGS, house), -30, -30, 40, 40);
    }

    @Test
    void aSteadySlopeIsNoCliff() {
        NaturalGround slope = Land.dry((x, z) -> 100 + Math.clamp(x, -20, 20));
        PieceShape house = Land.house(0, 0, 0, 9, 9, 104);
        assertSame(shaped(slope, NO_CLIFFS, house), shaped(slope, SETTINGS, house), -30, -30, 40, 40);
    }

    @Test
    void aHoleInTheGroundCastsNoShadow() {
        // One column six deep, five columns from the wall: the ground behind it is blended like the rest.
        NaturalGround holed = Land.dry((x, z) -> x == -3 && z == 4 ? 94 : 100);
        PieceShape house = Land.house(0, 2, 0, 9, 9, 103);
        TerrainShape with = shaped(holed, SETTINGS, house);
        TerrainShape without = shaped(holed, NO_CLIFFS, house);
        assertSame(without, with, -30, -30, 40, 40);
    }

    @Test
    void aColumnByACliffGetsTheSameAnswerWhicheverChunkAsks() {
        NaturalGround ragged = Land.withWater((x, z) -> x + (z & 3) < 0 ? BED : TOP + (x + z & 1));
        PieceShape house = Land.house(0, 5, 0, 9, 9, TOP + 3);
        TerrainShape whole = shaped(ragged, SETTINGS, house);
        for (int chunkX = -2; chunkX <= 1; chunkX++) {
            for (int chunkZ = -2; chunkZ <= 1; chunkZ++) {
                Rect chunk = new Rect(chunkX * 16, chunkZ * 16, chunkX * 16 + 15, chunkZ * 16 + 15);
                assertSame(whole, whole.near(chunk), chunk.minX(), chunk.minZ(), chunk.maxX(), chunk.maxZ());
            }
        }
    }
}
