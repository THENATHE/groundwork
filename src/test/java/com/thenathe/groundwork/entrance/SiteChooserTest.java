package com.thenathe.groundwork.entrance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.entrance.SiteChooser.Choice;
import com.thenathe.groundwork.entrance.SiteChooser.OceanMode;
import com.thenathe.groundwork.entrance.SiteChooser.Outcome;
import com.thenathe.groundwork.entrance.SiteChooser.Request;
import com.thenathe.groundwork.entrance.SiteChooser.Site;
import com.thenathe.groundwork.terrain.Box;
import com.thenathe.groundwork.terrain.NaturalGround;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.Rect;
import java.util.List;
import org.junit.jupiter.api.Test;

class SiteChooserTest {
    private static final int SEA = 63;
    private static final Box ROOM = new Box(100, -30, 100, 118, -11, 118);
    private static final Rect SMALL_BUILDING = new Rect(-4, -4, 4, 4);
    private static final Rect ALLOWED = new Rect(96 - 96, 96 - 96, 111 + 96, 111 + 96);

    /** Ground given as a height per column; anything under the sea is covered by water up to it. */
    private interface Heights {
        int at(int x, int z);
    }

    private static NaturalGround ground(Heights heights) {
        return (x, z) -> {
            int floor = heights.at(x, z);
            return new NaturalHeights.Column(Math.max(floor, floor < SEA - 1 ? SEA - 1 : floor), floor);
        };
    }

    private static Request request(OceanMode ocean, List<Box> pieces) {
        return new Request(ROOM, pieces, SMALL_BUILDING, ALLOWED, SEA, ocean, 64, 12);
    }

    private static Choice choose(Request request, Heights heights) {
        return SiteChooser.choose(request, heights::at, ground(heights), building -> false);
    }

    private static boolean overlap(Box a, Box b) {
        return a.minX() <= b.maxX() && b.minX() <= a.maxX() && a.minY() <= b.maxY() && b.minY() <= a.maxY()
                && a.minZ() <= b.maxZ() && b.minZ() <= a.maxZ();
    }

    private static ShaftRoute route(Site site) {
        return new ShaftRoute(site.wellX(), site.wellZ(), site.ground(), Side.SOUTH, site.walkY(), site.arrival(), site.endX(), site.endZ());
    }

    @Test
    void flatLandGetsAnEntranceCloseBy() {
        Choice choice = choose(request(OceanMode.SHIFT, List.of(ROOM)), (x, z) -> 70);
        assertEquals(Outcome.PLACED, choice.outcome());
        Site site = choice.site();
        assertNotNull(site);
        assertEquals(70, site.ground());
        assertEquals(ROOM.minY() + 1, site.walkY());
        ShaftRoute route = route(site);
        assertFalse(overlap(route.wellBox(), ROOM), "the well must stand clear of the structure's first room");
        assertFalse(overlap(route.firstLegBox(), ROOM));
        int distance = Math.abs(site.wellX() - site.endX()) + Math.abs(site.wellZ() - site.endZ());
        assertTrue(distance <= 2 * SiteChooser.NEAR_RADIUS, "well " + distance + " blocks from the arrival point");
    }

    @Test
    void theSameRequestAlwaysGetsTheSameAnswer() {
        Heights hills = (x, z) -> 70 + (int) Math.round(6 * Math.sin(x / 9.0) * Math.cos(z / 7.0));
        Request request = request(OceanMode.SHIFT, List.of(ROOM, new Box(119, -30, 104, 140, -26, 108)));
        Choice first = choose(request, hills);
        for (int run = 0; run < 5; run++) {
            assertEquals(first, choose(request, hills));
        }
        assertNotNull(first.site());
    }

    @Test
    void evenGroundIsPreferredToASlope() {
        // East of the structure the land climbs steeply; west of it it is level.
        Heights heights = (x, z) -> x <= 109 ? 70 : 70 + (x - 109) * 2;
        Site site = choose(request(OceanMode.SHIFT, List.of(ROOM)), heights).site();
        assertNotNull(site);
        assertTrue(site.wellX() + SMALL_BUILDING.maxX() + 2 <= 109, "the building stands on the level side, well at " + site.wellX());
    }

    @Test
    void theWayDownAvoidsOtherPiecesWhenItCan() {
        // A long hall leaves the room on every side but the north.
        List<Box> pieces = List.of(ROOM, new Box(119, -30, 90, 200, -20, 128), new Box(20, -30, 90, 99, -20, 128),
                new Box(90, -30, 119, 128, -20, 200));
        Site site = choose(request(OceanMode.SHIFT, pieces), (x, z) -> 70).site();
        assertNotNull(site);
        ShaftRoute route = route(site);
        for (Box piece : pieces.subList(1, pieces.size())) {
            assertFalse(overlap(route.wellBox(), piece) || overlap(route.firstLegBox(), piece) || overlap(route.secondLegBox(), piece),
                    "the way down cuts through " + piece);
        }
        assertEquals(Side.NORTH, site.arrival());
    }

    @Test
    void theWellStandsBesideAHallThePassageHasToCross() {
        // A hall lies around the room on every side, so no way down misses it.
        Box hall = new Box(80, -30, 80, 138, -20, 138);
        Site site = choose(request(OceanMode.SHIFT, List.of(ROOM, hall)), (x, z) -> 70).site();
        assertNotNull(site);
        assertFalse(overlap(route(site).wellBox(), hall), "the stair comes down inside the hall, well at " + site.wellX() + ", " + site.wellZ());
    }

    @Test
    void aStructureAtTheSurfaceGetsNone() {
        Box shallowRoom = new Box(100, 50, 100, 118, 65, 118);
        Request request = new Request(shallowRoom, List.of(shallowRoom), SMALL_BUILDING, ALLOWED, SEA, OceanMode.SHIFT, 64, 12);
        Choice choice = choose(request, (x, z) -> 70);
        assertEquals(Outcome.SKIPPED_SHALLOW, choice.outcome());
        assertNull(choice.site());
    }

    @Test
    void noFreeSpotWhenOtherStructuresCrowdEverySpot() {
        Choice choice = SiteChooser.choose(request(OceanMode.SHIFT, List.of(ROOM)), (x, z) -> 70, ground((x, z) -> 70), building -> true);
        assertEquals(Outcome.SKIPPED_NO_SITE, choice.outcome());
    }

    @Test
    void underOpenSeaSkipBuildsNothing() {
        Choice choice = choose(request(OceanMode.SKIP, List.of(ROOM)), (x, z) -> 40);
        assertEquals(Outcome.SKIPPED_WATER, choice.outcome());
        assertNull(choice.site());
    }

    @Test
    void underASeaShiftMovesToTheNearestLand() {
        // Land begins 50 blocks west of the structure.
        Heights coast = (x, z) -> x <= 50 ? 66 : 40;
        Choice choice = choose(request(OceanMode.SHIFT, List.of(ROOM)), coast);
        assertEquals(Outcome.SHIFTED, choice.outcome());
        Site site = choice.site();
        assertNotNull(site);
        assertTrue(site.wellX() + SMALL_BUILDING.maxX() + 2 <= 50, "the building stands on the land, well at " + site.wellX());
        assertEquals(66, site.ground());
    }

    @Test
    void shiftGivesUpWhenNoLandIsInReach() {
        Choice choice = choose(request(OceanMode.SHIFT, List.of(ROOM)), (x, z) -> 40);
        assertEquals(Outcome.SKIPPED_WATER, choice.outcome());
    }

    @Test
    void islandModeBuildsOnTheWater() {
        Choice choice = choose(request(OceanMode.ISLAND, List.of(ROOM)), (x, z) -> 40);
        assertEquals(Outcome.ISLAND, choice.outcome());
        Site site = choice.site();
        assertNotNull(site);
        assertEquals(SEA, site.ground(), "an island's floor stands one row above the water's top row");
    }

    @Test
    void landNearbyIsTakenBeforeAnIslandIsBuilt() {
        Heights coast = (x, z) -> x <= 80 ? 66 : 40;
        Choice choice = choose(request(OceanMode.ISLAND, List.of(ROOM)), coast);
        assertEquals(Outcome.PLACED, choice.outcome());
    }

    @Test
    void islandModeFallsBackToLandFurtherOffWhereNoIslandCanBeBuilt() {
        // Shallows all around: too wet to build on, and not the open water an island is raised in. Land begins 50 blocks west.
        Heights shallows = (x, z) -> x <= 50 ? 70 : 56;
        Choice island = choose(request(OceanMode.ISLAND, List.of(ROOM)), shallows);
        Choice shift = choose(request(OceanMode.SHIFT, List.of(ROOM)), shallows);
        assertEquals(Outcome.SHIFTED, shift.outcome());
        assertEquals(Outcome.SHIFTED, island.outcome(), "island mode builds nothing only where shift would build nothing either");
        assertEquals(shift.site(), island.site());
        assertTrue(island.site().wellX() + SMALL_BUILDING.maxX() <= 50, "the building stands on the land");
        assertEquals(Outcome.SKIPPED_WATER, choose(request(OceanMode.SKIP, List.of(ROOM)), shallows).outcome());
    }

    @Test
    void islandModeWithNoLandInReachOfAShiftStillSkips() {
        Heights shallows = (x, z) -> 56;
        assertEquals(Outcome.SKIPPED_WATER, choose(request(OceanMode.ISLAND, List.of(ROOM)), shallows).outcome());
    }

    @Test
    void aWetColumnTheRoughLookMissedIsCaughtExactly() {
        // The rough level calls everything land; the real ground has a pond over the western half.
        Heights real = (x, z) -> x < 100 ? 58 : 70;
        Choice choice = SiteChooser.choose(request(OceanMode.SHIFT, List.of(ROOM)), (x, z) -> 70, ground(real), building -> false);
        Site site = choice.site();
        assertNotNull(site);
        assertTrue(site.wellX() + SMALL_BUILDING.minX() - 2 >= 100, "the building stands clear of the pond, well at " + site.wellX());
    }

    @Test
    void theBuildingStaysInsideTheAllowedArea() {
        Rect tight = new Rect(80, 80, 140, 140);
        Request request = new Request(ROOM, List.of(ROOM), SMALL_BUILDING, tight, SEA, OceanMode.SHIFT, 64, 12);
        Site site = choose(request, (x, z) -> 70).site();
        assertNotNull(site);
        Rect building = site.building(SMALL_BUILDING);
        assertTrue(building.minX() >= 80 && building.maxX() <= 140 && building.minZ() >= 80 && building.maxZ() <= 140, building.toString());
    }

    @Test
    void arrivalPointsLieOutsideTheMiddleOfEachSideInThatSidesChunk() {
        for (Side side : Side.values()) {
            int[] end = SiteChooser.arrivalPoint(ROOM, side);
            boolean outside = end[0] < ROOM.minX() || end[0] > ROOM.maxX() || end[1] < ROOM.minZ() || end[1] > ROOM.maxZ();
            assertTrue(outside, side + " arrives inside the room");
            int faceX = side == Side.EAST ? ROOM.maxX() : side == Side.WEST ? ROOM.minX() : 109;
            int faceZ = side == Side.SOUTH ? ROOM.maxZ() : side == Side.NORTH ? ROOM.minZ() : 109;
            assertEquals(faceX >> 4, end[0] >> 4, side + " leaves the chunk of its side");
            assertEquals(faceZ >> 4, end[1] >> 4, side + " leaves the chunk of its side");
        }
    }

    @Test
    void aSideWhoseChunkHoldsOnlyASliverOfTheRoomIsAvoided() {
        // The room's west side lies one column inside its chunk: x 111 is the chunk's last column.
        Box room = new Box(111, -30, 96, 129, -11, 110);
        assertEquals(1, SiteChooser.joinDepth(room, Side.WEST));
        assertEquals(15, SiteChooser.joinDepth(room, Side.NORTH));
        // Arriving there all the same, the passage runs through the sliver to the room's first column in the next chunk.
        assertEquals(112, SiteChooser.arrivalPoint(room, Side.WEST)[0]);
        assertEquals(0, SiteChooser.sliver(room, Side.NORTH));
        Request request = new Request(room, List.of(room), SMALL_BUILDING, new Rect(0, 0, 230, 230), SEA, OceanMode.SHIFT, 64, 12);
        Site site = choose(request, (x, z) -> 70).site();
        assertNotNull(site);
        assertTrue(site.arrival() != Side.WEST, "arrived at the sliver side");
    }
}
