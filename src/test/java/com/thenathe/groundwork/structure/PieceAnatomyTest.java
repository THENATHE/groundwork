package com.thenathe.groundwork.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.structure.PieceAnatomy.Base;
import com.thenathe.groundwork.structure.PieceAnatomy.Kind;
import com.thenathe.groundwork.structure.PieceAnatomy.Trait;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pieces are drawn row by row from the bottom: each row is a list of lines of z, each letter a block.
 * {@code #} worked stone, {@code w} worked wood, {@code e} earth, {@code t} timber, {@code l} foliage,
 * {@code p} post, {@code f} fitting, {@code ~} water, {@code .} nothing.
 */
class PieceAnatomyTest {
    private static final String LETTERS = ".#wetlpf'~";

    private static PieceAnatomy.Builder draw(String[]... rows) {
        PieceAnatomy.Builder builder = new PieceAnatomy.Builder(rows[0][0].length(), rows.length, rows[0].length);
        for (int y = 0; y < rows.length; y++) {
            for (int z = 0; z < rows[y].length; z++) {
                for (int x = 0; x < rows[y][z].length(); x++) {
                    builder.block(x, y, z, Trait.values()[LETTERS.indexOf(rows[y][z].charAt(x))]);
                }
            }
        }
        return builder;
    }

    /** A row of {@code sizeZ} lines that are all {@code line}. */
    private static String[] filled(String line, int sizeZ) {
        String[] row = new String[sizeZ];
        java.util.Arrays.fill(row, line);
        return row;
    }

    /** The outline of a rectangle in {@code letter}, hollow inside. */
    private static String[] ring(int sizeX, int sizeZ, char letter) {
        String[] row = new String[sizeZ];
        for (int z = 0; z < sizeZ; z++) {
            boolean edge = z == 0 || z == sizeZ - 1;
            row[z] = edge ? String.valueOf(letter).repeat(sizeX) : letter + ".".repeat(sizeX - 2) + letter;
        }
        return row;
    }

    private static PieceAnatomy house(int sizeX, int sizeZ) {
        return draw(filled("#".repeat(sizeX), sizeZ), ring(sizeX, sizeZ, 'w'), ring(sizeX, sizeZ, 'w'), ring(sizeX, sizeZ, 'w'),
                filled("w".repeat(sizeX), sizeZ)).build();
    }

    @Test
    void aHouseOnItsFloorIsAWalledBuildingWithASolidBase() {
        PieceAnatomy house = house(7, 6);
        assertEquals(Kind.BUILDING, house.kind());
        assertEquals(Base.SOLID, house.base());
        assertEquals(0, house.restRow());
        assertTrue(house.wantsLevelGround());
        assertTrue(house.isWalled());
        assertFalse(house.isWatercraft());
        assertFalse(house.hasWideBase());
        assertEquals(42, house.restCells());
        assertEquals(6, house.restRuns().size());
        assertEquals(new PieceAnatomy.FloorRun(0, 0, 6), house.restRuns().getFirst());
    }

    @Test
    void eavesHighAboveTheWallsDoNotOpenTheBase() {
        // Five by five of walls under a nine by nine roof four rows up: 25 of 81 columns stand on the ground.
        String[] floor = {".........", ".........", "..#####..", "..#####..", "..#####..", "..#####..", "..#####..", ".........", "........."};
        String[] walls = {".........", ".........", "..#####..", "..#...#..", "..#...#..", "..#...#..", "..#####..", ".........", "........."};
        PieceAnatomy house = draw(floor, walls, walls, walls, filled("wwwwwwwww", 9)).build();
        assertEquals(Kind.BUILDING, house.kind());
        assertEquals(Base.SOLID, house.base());
        assertEquals(1.0, house.measures().restShare());
    }

    @Test
    void theSmallestHousesAreBuildingsAndWhatIsSmallerIsAnOrnament() {
        assertEquals(Kind.BUILDING, house(5, 5).kind());
        assertEquals(Kind.ORNAMENT, house(4, 5).kind());
        assertEquals(Kind.ORNAMENT, house(4, 4).kind());
        assertFalse(house(4, 5).wantsLevelGround());
        // The snow hut: five by six with its corners rounded off stands on 22 columns and is a house all the same.
        String[] rounded = {".####.", "######", "######", "######", ".####."};
        String[] wall = {".####.", "#....#", "#....#", "#....#", ".####."};
        assertEquals(Kind.BUILDING, draw(rounded, wall, wall, rounded).build().kind());
    }

    @Test
    void aLampPostAStallAndFourPostsAreOrnaments() {
        PieceAnatomy lamp = draw(new String[]{"p"}, new String[]{"p"}, new String[]{"p"}, new String[]{"f"}).build();
        assertEquals(Kind.ORNAMENT, lamp.kind());
        assertFalse(lamp.wantsLevelGround());
        // A stall: four timber legs under a wool roof, four by three.
        String[] legs = {"t..t", "....", "t..t"};
        assertEquals(Kind.ORNAMENT, draw(legs, legs, filled("####", 3)).build().kind());
        // Four pillars far apart with nothing between them.
        String[] pillars = {"#.....#", ".......", ".......", ".......", ".......", ".......", "#.....#"};
        assertEquals(Kind.ORNAMENT, draw(pillars, pillars, pillars).build().kind());
    }

    @Test
    void aHullRestsOnItsKeelAndIsAWatercraft() {
        PieceAnatomy hull = draw(
                new String[]{".......", ".......", ".wwwww.", ".......", "......."},
                new String[]{".......", ".wwwww.", "w.....w", ".wwwww.", "......."},
                new String[]{".wwwww.", "w.....w", "w.....w", "w.....w", ".wwwww."},
                new String[]{"wwwwwww", "w.....w", "w.....w", "w.....w", "wwwwwww"}).build();
        assertEquals(0, hull.restRow());
        assertEquals(Kind.WATERCRAFT, hull.kind());
        assertEquals(Base.OPEN, hull.base());
        assertTrue(hull.wantsLevelGround());
        assertTrue(hull.isWatercraft());
        assertEquals(5, hull.restCells());
    }

    @Test
    void aHutOnLegsIsABuildingThatStandsOnLegs() {
        String[] legs = {"t....t", "......", "......", "......", "t....t"};
        PieceAnatomy hut = draw(legs, legs, filled("wwwwww", 5), ring(6, 5, 'w'), ring(6, 5, 'w'), filled("wwwwww", 5)).build();
        assertEquals(0, hut.restRow());
        assertEquals(Base.OPEN, hut.base());
        assertEquals(Kind.BUILDING, hut.kind());
        assertTrue(hut.standsOnLegs());
        assertFalse(hut.isWatercraft());
    }

    @Test
    void aTentOnFencePostsRestsWhereThePostsEnd() {
        String[] posts = {"p...p", ".....", "p...p", ".....", "p...p"};
        PieceAnatomy tent = draw(posts, filled("#####", 5), filled(".###.", 5)).build();
        assertEquals(0, tent.restRow());
        assertEquals(Kind.BUILDING, tent.kind());
        // One row of posts is a footing, not legs.
        assertFalse(tent.standsOnLegs());
    }

    @Test
    void aStoneHouseOnFootingStonesHasAnOpenBaseAndIsStillABuilding() {
        String[] footings = {"#.....#", ".......", ".......", ".......", "#.....#"};
        PieceAnatomy house = draw(footings, filled("#######", 5), ring(7, 5, '#'), ring(7, 5, '#'), filled("wwwwwww", 5)).build();
        assertEquals(0, house.restRow());
        assertEquals(Base.OPEN, house.base());
        assertEquals(Kind.BUILDING, house.kind());
        assertFalse(house.isWatercraft());
        assertFalse(house.standsOnLegs());
        assertFalse(house.hasWideBase());
    }

    @Test
    void aHullWithALittleBallastIsStillAWatercraft() {
        PieceAnatomy hull = draw(
                new String[]{".......", ".......", ".ww#ww.", ".......", "......."},
                new String[]{".......", ".wwwww.", "w.....w", ".wwwww.", "......."},
                new String[]{".wwwww.", "w.....w", "w.....w", "w.....w", ".wwwww."},
                new String[]{"wwwwwww", "w.....w", "w.....w", "w.....w", "wwwwwww"}).build();
        assertEquals(Base.OPEN, hull.base());
        assertEquals(Kind.WATERCRAFT, hull.kind());
    }

    @Test
    void aWoodenDeckIsAPierAndAStoneOneIsAPlaza() {
        assertEquals(Kind.WATERCRAFT, draw(filled("wwwwwwww", 5)).build().kind());
        assertEquals(Kind.WATERCRAFT, draw(filled("tttttttt", 5), filled("wwwwwwww", 5)).build().kind());
        assertEquals(Kind.BUILDING, draw(filled("########", 5)).build().kind());
        // Planks laid on earth are a floor.
        assertEquals(Kind.BUILDING, draw(filled("eeeeeeee", 5), filled("wwwwwwww", 5)).build().kind());
    }

    @Test
    void aMooredBoatMakesADockUnlessThePieceBringsItsOwnSoil() {
        assertEquals(Kind.WATERCRAFT, draw(filled("######", 6), filled("######", 6), filled("######", 6)).boat().build().kind());
        assertEquals(Kind.BUILDING, draw(filled("eeeeee", 6), filled("######", 6), filled("######", 6)).boat().build().kind());
    }

    @Test
    void looseWoodAndGrowthAreDebris() {
        PieceAnatomy fallenLog = draw(new String[]{"tttttt"}).build();
        assertEquals(Kind.DEBRIS, fallenLog.kind());
        assertFalse(fallenLog.wantsLevelGround());
        String[] trunk = {".....", ".....", "..t..", ".....", "....."};
        String[] crown = {".lll.", "lllll", "lltll", "lllll", ".lll."};
        assertEquals(Kind.DEBRIS, draw(new String[]{".....", ".....", "..e..", ".....", "....."}, trunk, trunk, crown, crown).build().kind());
        // Driftwood six by six with one lantern on it is still driftwood; with a hut's worth of planks it is not.
        String[] pile = filled("tttttt", 6);
        String[] lantern = {"f.....", "......", "......", "......", "......", "......"};
        assertEquals(Kind.DEBRIS, draw(pile, lantern).build().kind());
        assertEquals(Kind.BUILDING, draw(pile, filled("wwwwww", 6), ring(6, 6, 'w'), ring(6, 6, 'w')).build().kind());
    }

    @Test
    void aFarmIsABuildingForAllItsCrops() {
        // Worked ground (farmland comes in as a worked block) ringed with logs, crops on top.
        String[] bed = {"ttttttt", "t##~##t", "t##~##t", "t##~##t", "t##~##t", "ttttttt"};
        String[] crops = {".......", ".ll.ll.", ".ll.ll.", ".ll.ll.", ".ll.ll.", "......."};
        PieceAnatomy farm = draw(bed, crops).build();
        assertEquals(Kind.BUILDING, farm.kind());
        assertFalse(farm.isWalled());
    }

    @Test
    void aFewBlocksUnderOneCornerAreNotWhatAPieceRestsOn() {
        String[] step = {"##.....", ".......", ".......", ".......", ".......", "......."};
        PieceAnatomy house = draw(step, filled("#######", 6), ring(7, 6, 'w'), ring(7, 6, 'w'), filled("wwwwwww", 6)).build();
        assertEquals(1, house.restRow());
        assertEquals(Kind.BUILDING, house.kind());
        assertEquals(Base.SOLID, house.base());
        assertEquals(42, house.restCells());
    }

    @Test
    void aBaseTwelveSquareIsWideAndElevenSquareIsNot() {
        assertTrue(draw(filled("#".repeat(12), 12), ring(12, 12, '#'), ring(12, 12, '#')).build().hasWideBase());
        assertFalse(draw(filled("#".repeat(11), 11), ring(11, 11, '#'), ring(11, 11, '#')).build().hasWideBase());
        // Wide is for what stands on the ground: a hull that size is not.
        assertFalse(draw(new String[]{"............", "wwwwwwwwwwww"}, filled("wwwwwwwwwwww", 2), filled("wwwwwwwwwwww", 2)).build().hasWideBase());
    }

    @Test
    void fittingsAndPostsReachTheGroundFloorTheWayTheFloorExpects() {
        // A fence post under a beam carries it; a trapdoor beside the wall does not.
        PieceAnatomy porch = draw(
                new String[]{"#####p", "#####.", "#####.", "#####.", "#####."},
                new String[]{"#####p", "#...#f", "#...#.", "#...#.", "#####."},
                new String[]{"######", "#...#.", "#...#.", "#...#.", "#####."}).build();
        GroundFloor floor = porch.groundFloor();
        assertEquals(0, floor.lowestRow(5, 0));
        assertEquals(GroundFloor.NO_BLOCK, floor.lowestRow(5, 1));
        assertEquals(1, floor.withFittings().lowestRow(5, 1));
        assertEquals(27, floor.occupiedColumns());
    }

    @Test
    void nothingAtAllIsEmpty() {
        PieceAnatomy nothing = draw(new String[]{"...", "..."}).build();
        assertEquals(Kind.EMPTY, nothing.kind());
        assertTrue(nothing.isEmpty());
        assertEquals(List.of(), nothing.restRuns());
        assertEquals(Kind.EMPTY, draw(new String[]{"~~~", "~l~"}).build().kind());
    }
}
