package com.thenathe.groundwork.entrance;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.terrain.Box;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OnwardTest {
    /** A mineshaft's room, with the passage arriving from the west at its floor. */
    private static final Box ROOM = new Box(100, -30, 100, 110, -22, 112);
    private static final int WALK_Y = ROOM.minY() + 1;
    private static final int END_X = 98;
    private static final int END_Z = 106;

    private static final Box EAST_TUNNEL = new Box(111, -29, 104, 130, -27, 106);
    private static final Box NORTH_TUNNEL = new Box(103, -26, 80, 105, -24, 99);
    private static final Box SOUTH_TUNNEL = new Box(106, -29, 113, 108, -27, 140);
    private static final Box WEST_TUNNEL = new Box(80, -28, 101, 99, -26, 103);

    private static List<Onward.Way> plan(Box... others) {
        List<Box> pieces = new ArrayList<>();
        pieces.add(ROOM);
        pieces.addAll(List.of(others));
        return Onward.plan(ROOM, pieces, END_X, END_Z, Side.WEST, WALK_Y);
    }

    /** Every step of a way is one block along x or z, it starts at the passage's end, and only its last column leaves the room. */
    private static void assertWalkable(Onward.Way way) {
        int[] columns = way.columns();
        assertEquals(END_X, columns[0]);
        assertEquals(END_Z, columns[1]);
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < columns.length; i += 2) {
            assertTrue(seen.add((long) columns[i] << 32 | columns[i + 1] & 0xFFFFFFFFL), "a way never crosses itself");
            if (i > 0) {
                assertEquals(1, Math.abs(columns[i] - columns[i - 2]) + Math.abs(columns[i + 1] - columns[i - 1]), "step " + i / 2);
            }
            boolean inRoom = columns[i] >= ROOM.minX() && columns[i] <= ROOM.maxX() && columns[i + 1] >= ROOM.minZ() && columns[i + 1] <= ROOM.maxZ();
            boolean beforeTheRoom = columns[i] < ROOM.minX() && columns[i + 1] == END_Z;
            boolean last = i == columns.length - 2;
            assertTrue(inRoom || beforeTheRoom || last, "column " + columns[i] + ", " + columns[i + 1] + " strays from the room");
        }
        Box piece = way.piece();
        assertTrue(way.mouthX() >= piece.minX() && way.mouthX() <= piece.maxX() && way.mouthZ() >= piece.minZ() && way.mouthZ() <= piece.maxZ(),
                "the way ends inside the piece it leads to");
    }

    @Test
    void aStructureWithNothingBesideItsFirstRoomHasNoWayOn() {
        assertTrue(plan().isEmpty());
        assertTrue(plan(new Box(140, -29, 104, 160, -27, 106)).isEmpty(), "a tunnel far off is not beside the room");
        assertTrue(plan(new Box(111, -10, 104, 130, -8, 106)).isEmpty(), "a tunnel above the room's ceiling is not beside it");
    }

    @Test
    void theWayRunsThroughTheRoomToATunnelOnTheFarSide() {
        List<Onward.Way> ways = plan(EAST_TUNNEL);
        assertEquals(1, ways.size());
        Onward.Way way = ways.getFirst();
        assertEquals(Side.EAST, way.leaving());
        assertEquals(111, way.mouthX());
        assertEquals(105, way.mouthZ());
        assertWalkable(way);
    }

    @Test
    void aTunnelOnASideWallIsReachedWithOneTurn() {
        Onward.Way way = plan(NORTH_TUNNEL).getFirst();
        assertEquals(Side.NORTH, way.leaving());
        assertEquals(104, way.mouthX());
        assertEquals(99, way.mouthZ());
        assertWalkable(way);
        // In along the passage's line to the tunnel's column, then straight out: no longer than that.
        assertEquals(Math.abs(104 - END_X) + Math.abs(99 - END_Z) + 1, way.length());
    }

    @Test
    void aTunnelBesideThePassageOnTheNearSideIsReachedFromInside() {
        Onward.Way way = plan(WEST_TUNNEL).getFirst();
        assertEquals(Side.WEST, way.leaving());
        assertEquals(99, way.mouthX());
        assertEquals(102, way.mouthZ());
        int[] columns = way.columns();
        for (int i = 2; i < columns.length - 2; i += 2) {
            assertTrue(columns[i] <= ROOM.minX() + 1, "the way turns just inside the room");
        }
    }

    @Test
    void aTunnelThePassageAlreadyRunsThroughIsNoWayOn() {
        assertTrue(plan(new Box(80, -29, 105, 99, -27, 107)).isEmpty());
    }

    @Test
    void atMostThreeWaysAndTheNearestLevelsFirst() {
        List<Onward.Way> ways = plan(NORTH_TUNNEL, EAST_TUNNEL, WEST_TUNNEL, SOUTH_TUNNEL);
        assertEquals(Onward.MOST_WAYS, ways.size());
        Set<Side> sides = new HashSet<>();
        for (Onward.Way way : ways) {
            assertTrue(sides.add(way.leaving()), "no two ways through the same side");
            assertWalkableOrNearSide(way);
        }
        // The north tunnel lies five rows above the passage, further off than any other: it is the one left out.
        assertTrue(!sides.contains(Side.NORTH));
    }

    private static void assertWalkableOrNearSide(Onward.Way way) {
        if (way.leaving() != Side.WEST) {
            assertWalkable(way);
        }
    }

    @Test
    void ofTwoTunnelsOnOneSideTheOneAtThePassagesLevelIsTaken() {
        Box high = new Box(111, -25, 108, 130, -23, 110);
        assertEquals(EAST_TUNNEL, plan(high, EAST_TUNNEL).getFirst().piece());
        assertEquals(EAST_TUNNEL, plan(EAST_TUNNEL, high).getFirst().piece());
    }

    @Test
    void theOrderOfThePiecesDoesNotChangeThePlan() {
        List<Box> pieces = new ArrayList<>(List.of(ROOM, NORTH_TUNNEL, EAST_TUNNEL, SOUTH_TUNNEL, WEST_TUNNEL));
        List<Onward.Way> expected = Onward.plan(ROOM, pieces, END_X, END_Z, Side.WEST, WALK_Y);
        Collections.reverse(pieces);
        List<Onward.Way> again = Onward.plan(ROOM, pieces, END_X, END_Z, Side.WEST, WALK_Y);
        assertEquals(expected.size(), again.size());
        for (int i = 0; i < expected.size(); i++) {
            assertArrayEquals(expected.get(i).columns(), again.get(i).columns());
            assertEquals(expected.get(i).leaving(), again.get(i).leaving());
        }
    }

    @Test
    void aPassageThatEndsInsideTheRoomStillFindsItsWay() {
        List<Onward.Way> ways = Onward.plan(ROOM, List.of(ROOM, SOUTH_TUNNEL), 103, END_Z, Side.WEST, WALK_Y);
        assertEquals(1, ways.size());
        assertEquals(107, ways.getFirst().mouthX());
        assertEquals(113, ways.getFirst().mouthZ());
    }
}
