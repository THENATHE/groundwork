package com.thenathe.groundwork.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.layout.PathEnds.Cells;
import com.thenathe.groundwork.layout.PathEnds.End;
import com.thenathe.groundwork.layout.PathEnds.Land;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class PathEndsTest {
    private static final Land LAND = land(0, 0);

    /** Dry from {@code shore} on in z when that isn't 0, and a block higher from {@code step} on in x. */
    private static Land land(int shore, int step) {
        return new Land() {
            @Override
            public boolean isDry(int x, int z) {
                return shore == 0 || z >= shore;
            }

            @Override
            public int top(int x, int z) {
                return step != 0 && x >= step ? 65 : 64;
            }
        };
    }

    private static Cells path(int minX, int minZ, int maxX, int maxZ) {
        Cells cells = new Cells();
        add(cells, minX, minZ, maxX, maxZ);
        return cells;
    }

    private static void add(Cells cells, int minX, int minZ, int maxX, int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                cells.add(x, z);
            }
        }
    }

    private static BoundingBox house(int minX, int minZ, int maxX, int maxZ) {
        return new BoundingBox(minX, 60, minZ, maxX, 70, maxZ);
    }

    private static Set<Direction> sides(List<End> ends) {
        return ends.stream().map(End::out).collect(Collectors.toSet());
    }

    @Test
    void aPathIsOpenWhereNoHouseStandsBeforeIt() {
        // A street from west to east with a row of houses on either side and one across its eastern end.
        List<BoundingBox> houses = List.of(house(0, -12, 40, -4), house(0, 4, 40, 12), house(44, -5, 52, 5));
        List<End> ends = PathEnds.of(path(0, -1, 40, 1), houses, LAND);
        assertEquals(Set.of(Direction.WEST), sides(ends));
        assertEquals(0, ends.getFirst().x());
    }

    @Test
    void anEndLiesOnThePathAndThePathGoesOnBehindIt() {
        Cells cells = path(0, -1, 40, 1);
        cells.add(-1, 0);
        cells.add(-3, 0);
        for (End end : PathEnds.of(cells, List.of(house(10, 4, 20, 12)), LAND)) {
            assertTrue(cells.contains(end.x(), end.z()), "off the path: " + end);
            assertTrue(cells.contains(end.x() - end.out().getStepX(), end.z() - end.out().getStepZ()), "a stray block: " + end);
        }
    }

    @Test
    void theWayOutIsWideEnoughForARoad() {
        // A gap of three blocks between two houses is no way in; one of five is.
        assertFalse(sides(PathEnds.of(path(0, 0, 20, 2), List.of(house(-10, -8, 8, -2), house(12, -8, 30, -2)), LAND)).contains(Direction.NORTH));
        assertTrue(sides(PathEnds.of(path(0, 0, 20, 2), List.of(house(-10, -8, 7, -2), house(13, -8, 30, -2)), LAND)).contains(Direction.NORTH));
    }

    @Test
    void anotherPathInFrontIsTheEdgeInstead() {
        Cells cells = path(0, 0, 40, 2);
        add(cells, 0, -10, 40, -8);
        for (End end : PathEnds.of(cells, List.of(), LAND)) {
            assertFalse(end.out() == Direction.NORTH && end.z() != -10, "behind another path: " + end);
        }
    }

    @Test
    void waterBeforeThePathIsNoWayIn() {
        assertFalse(sides(PathEnds.of(path(0, 0, 40, 2), List.of(house(10, -6, 14, -4)), land(-3, 0))).contains(Direction.NORTH));
    }

    @Test
    void aPathThatGoesOnWithAStepIsOnlyUsedWhenThereIsNoOther() {
        List<BoundingBox> houses = List.of(house(0, -12, 40, -4), house(0, 4, 40, 12));
        assertEquals(Set.of(Direction.WEST, Direction.EAST), sides(PathEnds.of(path(0, -1, 40, 1), houses, LAND)));
        assertEquals(Set.of(Direction.EAST), sides(PathEnds.of(path(0, -1, 40, 1), houses, land(0, 1))));
        List<BoundingBox> closed = List.of(house(0, -12, 40, -4), house(0, 4, 40, 12), house(44, -5, 52, 5));
        assertEquals(Set.of(Direction.WEST), sides(PathEnds.of(path(0, -1, 40, 1), closed, land(0, 1))));
    }

    @Test
    void aLongOpenSideHasOneEndEveryDozenBlocks() {
        List<End> north = PathEnds.of(path(0, 0, 60, 2), List.of(), LAND).stream().filter(end -> end.out() == Direction.NORTH).toList();
        assertTrue(north.size() >= 4 && north.size() <= 6, north.toString());
    }

    @Test
    void theOrderOfThePiecesDoesNotMatter() {
        List<BoundingBox> houses = new ArrayList<>(List.of(house(0, -12, 20, -4), house(0, 4, 20, 12), house(44, -5, 52, 5)));
        List<End> ends = PathEnds.of(path(0, -1, 40, 1), houses, LAND);
        Collections.reverse(houses);
        assertEquals(ends, PathEnds.of(path(0, -1, 40, 1), houses, LAND));
    }

    @Test
    void stripsCoverThePathsAndNothingElse() {
        Cells cells = path(0, 0, 3, 9);
        cells.add(1, 12);
        List<BoundingBox> strips = cells.strips(60, 70);
        assertEquals(5, strips.size());
        assertEquals(41, strips.stream().mapToInt(strip -> strip.getXSpan() * strip.getZSpan()).sum());
        assertTrue(strips.contains(new BoundingBox(1, 60, 12, 1, 70, 12)));
    }
}
