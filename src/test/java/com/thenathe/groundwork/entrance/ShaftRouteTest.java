package com.thenathe.groundwork.entrance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.entrance.ShaftRoute.Kind;
import com.thenathe.groundwork.terrain.Box;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShaftRouteTest {
    private record Feet(int x, int y, int z) {
    }

    private static boolean open(ShaftRoute route, int x, int y, int z) {
        // Above the building's floor the well is the building's own open space.
        return y > route.topY() ? Math.max(Math.abs(x - route.wellX()), Math.abs(z - route.wellZ())) <= 2 : route.at(x, y, z).open();
    }

    private static boolean carries(ShaftRoute route, int x, int y, int z) {
        if (y == route.topY() && Math.max(Math.abs(x - route.wellX()), Math.abs(z - route.wellZ())) == 2) {
            return true;
        }
        Kind kind = route.at(x, y, z).kind();
        return kind == Kind.WALL || kind == Kind.FLOOR || kind == Kind.NEWEL || kind == Kind.LANDING || kind == Kind.TREAD;
    }

    private static boolean canStand(ShaftRoute route, Feet feet) {
        return carries(route, feet.x(), feet.y() - 1, feet.z()) && open(route, feet.x(), feet.y(), feet.z())
                && open(route, feet.x(), feet.y() + 1, feet.z());
    }

    /** Every place a player can walk to from the floor beside the well, stepping up or down one block at a time. */
    private static Set<Feet> reachable(ShaftRoute route) {
        Feet start = new Feet(route.wellX() + 2 * route.entry().dx(), route.topY() + 1, route.wellZ() + 2 * route.entry().dz());
        Set<Feet> seen = new HashSet<>();
        ArrayDeque<Feet> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            Feet feet = queue.poll();
            for (Side side : Side.values()) {
                for (int dy = -1; dy <= 1; dy++) {
                    Feet next = new Feet(feet.x() + side.dx(), feet.y() + dy, feet.z() + side.dz());
                    // Stepping up needs the head room over where you stand, stepping down over where you go.
                    boolean headroom = dy <= 0 || open(route, feet.x(), feet.y() + 2, feet.z());
                    boolean clearance = dy >= 0 || open(route, next.x(), next.y() + 2, next.z());
                    if (headroom && clearance && canStand(route, next) && seen.add(next)) {
                        queue.add(next);
                    }
                }
            }
        }
        return seen;
    }

    @Test
    void theStairIsWalkableFromTheFloorToThePassageEndForEveryDepthAndSide() {
        for (Side entry : Side.values()) {
            for (Side arrival : Side.values()) {
                for (int drop = ShaftRoute.MIN_DROP; drop <= ShaftRoute.MIN_DROP + 13; drop++) {
                    for (int sideways : new int[] {0, -7, 9}) {
                        Side across = arrival.clockwise();
                        int endX = 100 - 12 * arrival.dx() + sideways * across.dx();
                        int endZ = -40 - 12 * arrival.dz() + sideways * across.dz();
                        ShaftRoute route = new ShaftRoute(100, -40, 70, entry, 70 - drop, arrival, endX, endZ);
                        Set<Feet> reached = reachable(route);
                        assertTrue(reached.contains(new Feet(endX, route.walkY(), endZ)),
                                "entry " + entry + ", arrival " + arrival + ", drop " + drop + ", sideways " + sideways);
                    }
                }
            }
        }
    }

    @Test
    void theWayDownIsClosedOnEverySide() {
        ShaftRoute route = new ShaftRoute(8, 8, 90, Side.EAST, 20, Side.SOUTH, -9, 30);
        for (Box part : new Box[] {route.wellBox(), route.firstLegBox(), route.secondLegBox()}) {
            for (int y = part.minY(); y <= Math.min(part.maxY(), route.topY() - 1); y++) {
                for (int z = part.minZ(); z <= part.maxZ(); z++) {
                    for (int x = part.minX(); x <= part.maxX(); x++) {
                        if (!route.at(x, y, z).open()) {
                            continue;
                        }
                        assertFalse(route.at(x - 1, y, z).kind() == Kind.NONE || route.at(x + 1, y, z).kind() == Kind.NONE
                                || route.at(x, y, z - 1).kind() == Kind.NONE || route.at(x, y, z + 1).kind() == Kind.NONE
                                || route.at(x, y - 1, z).kind() == Kind.NONE || route.at(x, y + 1, z).kind() == Kind.NONE,
                                "open to the outside at " + x + ", " + y + ", " + z);
                    }
                }
            }
        }
    }

    @Test
    void everyBlockOfTheRouteLiesInOneOfItsBoxes() {
        ShaftRoute route = new ShaftRoute(8, 8, 60, Side.NORTH, 30, Side.WEST, 40, -3);
        Box[] parts = {route.wellBox(), route.firstLegBox(), route.secondLegBox()};
        for (int y = 25; y <= 62; y++) {
            for (int z = -12; z <= 16; z++) {
                for (int x = 0; x <= 48; x++) {
                    if (route.at(x, y, z).kind() == Kind.NONE) {
                        continue;
                    }
                    boolean covered = false;
                    for (Box part : parts) {
                        covered |= part.covers(x, z) && y >= part.minY() && y <= part.maxY();
                    }
                    assertTrue(covered, "outside every box at " + x + ", " + y + ", " + z);
                }
            }
        }
    }

    @Test
    void aFullTurnDropsFourBlocksAndLeavesThreeOfHeadroom() {
        ShaftRoute route = new ShaftRoute(0, 0, 100, Side.NORTH, 40, Side.EAST, -20, 0);
        // The landing in the first corner after the entry, and the one a turn below it.
        assertEquals(Kind.LANDING, route.at(1, 99, -1).kind());
        assertEquals(Kind.LANDING, route.at(1, 95, -1).kind());
        for (int y = 96; y <= 98; y++) {
            assertTrue(route.at(1, y, -1).open(), "headroom at row " + y);
        }
    }

    @Test
    void theStairsRiseAgainstTheWayDown() {
        ShaftRoute route = new ShaftRoute(0, 0, 100, Side.NORTH, 40, Side.EAST, -20, 0);
        // Entered from the north and going down clockwise, the first stair is walked eastwards, so it rises to the west.
        assertEquals(new ShaftRoute.Cell(Kind.TREAD, Side.WEST), route.at(0, 100, -1));
        assertEquals(new ShaftRoute.Cell(Kind.TREAD, Side.NORTH), route.at(1, 99, 0));
    }
}
