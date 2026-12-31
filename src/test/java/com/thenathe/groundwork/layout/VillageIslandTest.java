package com.thenathe.groundwork.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The test for an island too small for its village: only there is a shore widened. */
class VillageIslandTest {
    private static final int STEP = 4;
    /** A village centre of 9 by 9 around the origin, and the 216 blocks square its buildings may stand in. */
    private static final int[] CENTRE = {-4, -4, 4, 4};
    private static final int[] REACH = {-100, -100, 115, 115};
    /** A village of twenty houses of 9 by 9: 20 times 12 by 12 with the gaps, and half as much again. */
    private static final int NEEDED = 20 * 12 * 12;
    private static final int ENOUGH = NEEDED * 3 / 2;

    private static boolean tooSmall(VillageSeat.Water water) {
        int land = VillageSeat.landInReach(CENTRE, REACH, STEP, ENOUGH, water);
        return land > 0 && land < ENOUGH;
    }

    @Test
    void anIslandSmallerThanItsVillageIsTooSmall() {
        // A round island 30 blocks across its radius: about 2,800 blocks of land for a village that needs 2,880 and half as much again.
        VillageSeat.Water sea = (x, z) -> x * x + z * z > 30 * 30;
        int land = VillageSeat.landInReach(CENTRE, REACH, STEP, Integer.MAX_VALUE, sea);
        assertTrue(land > 2600 && land < 3000, "land " + land);
        assertTrue(tooSmall(sea));
        // Land across a channel is no part of it, however near and however large.
        VillageSeat.Water seaWithMainland = (x, z) -> x * x + z * z > 30 * 30 && x < 40;
        assertEquals(land, VillageSeat.landInReach(CENTRE, REACH, STEP, Integer.MAX_VALUE, seaWithMainland));
        assertTrue(tooSmall(seaWithMainland));
    }

    @Test
    void anIslandWithRoomToSpareIsNotTooSmall() {
        VillageSeat.Water sea = (x, z) -> x * x + z * z > 60 * 60;
        assertFalse(tooSmall(sea));
    }

    @Test
    void aMainlandShoreIsNoIsland() {
        // The owner's village: a lake shore along z = 12, the centre a few blocks from it, land to the north.
        VillageSeat.Water lake = (x, z) -> z > 12;
        assertFalse(tooSmall(lake));
        // Nor with the centre right at the water's edge, or ponds in the land behind it.
        assertFalse(tooSmall((x, z) -> z > 2));
        assertFalse(tooSmall((x, z) -> z > 12 || (Math.floorMod(x, 24) < 8 && Math.floorMod(z, 24) < 8 && z < -8)));
    }

    @Test
    void onlyAsMuchLandIsReadAsDecidesIt() {
        int[] read = {0};
        VillageSeat.Water lake = (x, z) -> {
            read[0]++;
            return z > 12;
        };
        assertEquals(ENOUGH, VillageSeat.landInReach(CENTRE, REACH, STEP, ENOUGH, lake));
        // The whole reach has 54 by 54 grid points; the land that decides it is 270 of them, plus their fringe.
        assertTrue(read[0] < 500, "read " + read[0]);
    }

    @Test
    void aPeninsulaCountsByTheLandInReach() {
        // A neck 12 blocks wide to a mainland 40 blocks off: the mainland in reach is the village's land too.
        VillageSeat.Water neck = (x, z) -> x * x + z * z > 30 * 30 && !(x >= 40) && !(Math.abs(z) <= 6 && x > 0);
        assertFalse(tooSmall(neck));
        // A spit of the same width that runs out of the reach with no land on it wider than itself: the village
        // cannot use what lies beyond its reach, so the spit counts as an island.
        VillageSeat.Water spit = (x, z) -> x * x + z * z > 30 * 30 && !(Math.abs(z) <= 6 && x > 0);
        assertTrue(tooSmall(spit));
    }

    @Test
    void landIsOnlyFollowedThroughDryNeighboursAndNeverOutOfReach() {
        // Two fields that meet at a corner only are not joined.
        VillageSeat.Water corners = (x, z) -> !((x <= 8 && z <= 8 && x >= -8 && z >= -8) || (x >= 12 && z >= 12 && x <= 40 && z <= 40));
        assertEquals(5 * 5 * STEP * STEP, VillageSeat.landInReach(CENTRE, REACH, STEP, Integer.MAX_VALUE, corners));
        // Dry everywhere: every grid point of the reach is counted once, and nothing outside it is asked for.
        VillageSeat.Water dry = (x, z) -> {
            assertTrue(x >= REACH[0] && x <= REACH[2] && z >= REACH[1] && z <= REACH[3], x + " " + z);
            return false;
        };
        assertEquals(54 * 54 * STEP * STEP, VillageSeat.landInReach(CENTRE, REACH, STEP, Integer.MAX_VALUE, dry));
    }

    @Test
    void aCentreInTheWaterStandsOnNoIsland() {
        assertEquals(0, VillageSeat.landInReach(CENTRE, REACH, STEP, ENOUGH, (x, z) -> x * x + z * z < 20 * 20));
        assertFalse(tooSmall((x, z) -> x * x + z * z < 20 * 20));
    }

    @Test
    void theSameLandGivesTheSameAnswerEveryTime() {
        VillageSeat.Water sea = (x, z) -> Math.floorMod(x * 31 + z * 17, 7) == 0 || x * x + z * z > 50 * 50;
        int first = VillageSeat.landInReach(CENTRE, REACH, STEP, Integer.MAX_VALUE, sea);
        assertEquals(first, VillageSeat.landInReach(CENTRE, REACH, STEP, Integer.MAX_VALUE, sea));
    }
}
