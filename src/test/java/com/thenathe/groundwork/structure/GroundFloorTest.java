package com.thenathe.groundwork.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class GroundFloorTest {
    /** Lowest solid rows from a picture: one text line per z, a digit per column, '.' for a column with no block. */
    private static GroundFloor floor(String... rows) {
        int sizeX = rows[0].length();
        int[] lowest = new int[sizeX * rows.length];
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < sizeX; x++) {
                char row = rows[z].charAt(x);
                lowest[x + z * sizeX] = row == '.' ? GroundFloor.NO_BLOCK : row - '0';
            }
        }
        return new GroundFloor(sizeX, rows.length, lowest);
    }

    private static int cells(List<GroundFloor.Rectangle> rectangles) {
        int cells = 0;
        for (GroundFloor.Rectangle rectangle : rectangles) {
            cells += (rectangle.maxX() - rectangle.minX() + 1) * (rectangle.maxZ() - rectangle.minZ() + 1);
        }
        return cells;
    }

    /**
     * A tower 11 by 5 whose walls and floor start on row 1, over 11 foundation blocks on row 0, with a window box
     * two rows up at one end and eaves high above one side. The ground reaches row 0.
     */
    private static final GroundFloor TOWER = floor(
            "..5555555....",
            ".01111111110.",
            ".11011101111.",
            ".110110110113",
            ".11011101111.",
            ".01111111110.",
            ".............");

    @Test
    void wallsOneRowAboveTheFootingsStandOnTheGround() {
        // The 11 foundation blocks alone used to be the whole footprint.
        assertEquals(55, TOWER.count(0));
        assertEquals(55, cells(TOWER.rectangles(0)));
        assertTrue(TOWER.contains(5, 3, 0));
    }

    @Test
    void eavesAndWindowBoxesAreLeftOut() {
        assertFalse(TOWER.contains(4, 0, 0));
        assertFalse(TOWER.contains(12, 3, 0));
        assertFalse(TOWER.contains(0, 3, 0));
        assertFalse(TOWER.contains(-1, 3, 0));
    }

    @Test
    void aHutOnPostsStandsOnItsPostsOnly() {
        // Four posts three blocks tall carry a floor on row 3. The template stands on top of the ground (row -1).
        GroundFloor hut = floor(
                "03330",
                "33333",
                "33333",
                "03330");
        assertEquals(4, hut.count(-1));
        assertEquals(4, hut.rectangles(-1).size());
        assertFalse(hut.contains(2, 1, -1));
        // A post has no neighbours on the ground, so it never gets a pillar of its own.
        assertEquals(0, hut.neighbours(0, 0, -1));
    }

    @Test
    void aDeclaredGroundLevelTakesInTheCellarAndTheFloorAboveIt() {
        GroundFloor house = floor(
                "4444",
                "4004",
                "4444");
        // Ground at row 3: the cellar in the middle and the floor around it on row 4.
        assertEquals(12, house.count(3));
        // Ground at row 0: only the cellar.
        assertEquals(2, house.count(0));
    }

    @Test
    void rowsOfTheSameWidthJoinIntoOneRectangle() {
        GroundFloor plain = floor(
                "1111",
                "1111",
                "1111");
        assertEquals(List.of(new GroundFloor.Rectangle(0, 0, 3, 2)), plain.rectangles(0));

        GroundFloor stepped = floor(
                "11..",
                "11..",
                "1111",
                "..11");
        List<GroundFloor.Rectangle> rectangles = stepped.rectangles(0);
        assertEquals(3, rectangles.size());
        assertEquals(10, cells(rectangles));
        // No cell is covered twice.
        boolean[] covered = new boolean[16];
        for (GroundFloor.Rectangle rectangle : rectangles) {
            for (int z = rectangle.minZ(); z <= rectangle.maxZ(); z++) {
                for (int x = rectangle.minX(); x <= rectangle.maxX(); x++) {
                    assertFalse(covered[x + z * 4]);
                    covered[x + z * 4] = true;
                }
            }
        }
    }

    @Test
    void edgeCellsCountTheirNeighbours() {
        assertEquals(4, TOWER.neighbours(5, 3, 0));
        assertEquals(2, TOWER.neighbours(1, 1, 0));
    }

    /** A wall on rows 0 to 2 with a trapdoor window box hanging beside it on row 1, and a sign standing on the floor. */
    private static GroundFloor withFittings() {
        GroundFloor.Builder builder = new GroundFloor.Builder(3, 1);
        for (int row = 0; row <= 2; row++) {
            builder.block(1, row, 0, false);
        }
        builder.block(0, 1, 0, true);
        builder.block(2, 0, 0, false);
        builder.block(2, 1, 0, true);
        return builder.build();
    }

    @Test
    void aWindowBoxOfTrapdoorsIsAnOverhang() {
        GroundFloor floor = withFittings();
        assertFalse(floor.contains(0, 0, 0));
        assertTrue(floor.contains(1, 0, 0));
        assertEquals(2, floor.count(0));
    }

    @Test
    void aRealFloorUnderAFittingKeepsItsSupport() {
        GroundFloor floor = withFittings();
        assertTrue(floor.contains(2, 0, 0));
        assertEquals(0, floor.lowestRow(2, 0));
        assertEquals(3, floor.occupiedColumns());
    }

    @Test
    void fencePostsUnderARoofStandOnTheGround() {
        // A tent: a roof on row 3 over two posts of fences, and a lone fence beside it.
        GroundFloor.Builder builder = new GroundFloor.Builder(4, 1);
        for (int x = 0; x <= 2; x++) {
            builder.block(x, 3, 0, false);
        }
        for (int row = 0; row <= 2; row++) {
            builder.post(0, row, 0);
            builder.post(2, row, 0);
        }
        builder.post(3, 0, 0);
        GroundFloor floor = builder.build();

        assertTrue(floor.contains(0, 0, 0));
        assertTrue(floor.contains(2, 0, 0));
        assertEquals(0, floor.lowestRow(0, 0));
        assertFalse(floor.contains(1, 0, 0));
        assertFalse(floor.contains(3, 0, 0), "a fence with nothing to carry is a fitting");
    }
}
