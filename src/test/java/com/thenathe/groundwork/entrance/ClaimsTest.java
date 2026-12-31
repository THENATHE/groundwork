package com.thenathe.groundwork.entrance;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.terrain.Rect;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClaimsTest {
    private static final int SIDE = 9;
    private static final int CASTLE_SIDE = 25;

    private static Rect square(int centreX, int centreZ, int side) {
        return new Rect(centreX - side / 2, centreZ - side / 2, centreX + side / 2, centreZ + side / 2);
    }

    /** Every spot on a grid around a start that the start may build on beside the rival. */
    private static List<Rect> spots(int ownX, int ownZ, int rivalX, int rivalZ, int side, int apart) {
        List<Rect> kept = new ArrayList<>();
        Claims.Rival rival = new Claims.Rival(rivalX, rivalZ, apart);
        for (int x = ownX - 100; x <= ownX + 100; x += 3) {
            for (int z = ownZ - 100; z <= ownZ + 100; z += 3) {
                Rect building = square(x, z, side);
                if (Claims.keepsTo(ownX, ownZ, rival, building)) {
                    kept.add(building);
                }
            }
        }
        return kept;
    }

    private static int gap(Rect a, Rect b) {
        int alongX = Math.max(a.minX() - b.maxX(), b.minX() - a.maxX());
        int alongZ = Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ());
        return Math.max(alongX, alongZ) - 1;
    }

    private static void assertNeverTouching(int ownX, int ownZ, int side, int rivalX, int rivalZ, int rivalSide) {
        int apart = Claims.apart(side, rivalSide);
        List<Rect> own = spots(ownX, ownZ, rivalX, rivalZ, side, apart);
        List<Rect> theirs = spots(rivalX, rivalZ, ownX, ownZ, rivalSide, apart);
        assertFalse(own.isEmpty(), "the start keeps spots of its own");
        assertFalse(theirs.isEmpty(), "the rival keeps spots of its own");
        for (Rect a : own) {
            for (Rect b : theirs) {
                assertTrue(gap(a, b) >= 4, "buildings " + a + " and " + b + " stand too close");
            }
        }
    }

    @Test
    void twoStartsNeverPickSpotsThatTouch() {
        assertNeverTouching(104, 152, SIDE, 152, 136, SIDE);
        assertNeverTouching(8, 8, SIDE, 8, 200, SIDE);
        assertNeverTouching(8, 8, CASTLE_SIDE, 72, 88, SIDE);
    }

    @Test
    void startsInNeighbouringChunksBothKeepGround() {
        assertNeverTouching(8, 8, SIDE, 24, 8, SIDE);
        assertNeverTouching(8, 8, SIDE, 24, 24, SIDE);
        assertNeverTouching(8, 8, CASTLE_SIDE, 24, 8, CASTLE_SIDE);
    }

    @Test
    void aSpotOverTheRivalIsTheRivals() {
        Claims.Rival rival = new Claims.Rival(152, 136, Claims.apart(SIDE, SIDE));
        assertFalse(Claims.keepsTo(104, 152, rival, square(150, 152, SIDE)), "the spot the mineshaft took beside the trial chambers");
        assertTrue(Claims.keepsTo(104, 152, rival, square(100, 160, SIDE)));
        assertFalse(Claims.keepsTo(104, 152, new Claims.Rival(104, 152, 20), square(100, 160, SIDE)), "a rival in the same chunk leaves no side to keep to");
    }

    @Test
    void rivalsBeyondTheReachClaimNothing() {
        Rect building = square(40, -30, SIDE);
        int apart = Claims.apart(CASTLE_SIDE, CASTLE_SIDE);
        int reach = Claims.reach(8, 8, building, apart);
        for (int angle = 0; angle < 360; angle += 5) {
            int x = 8 + (int) Math.round(Math.cos(Math.toRadians(angle)) * (reach + 1));
            int z = 8 + (int) Math.round(Math.sin(Math.toRadians(angle)) * (reach + 1));
            assertTrue(Claims.keepsTo(8, 8, new Claims.Rival(x, z, apart), building), "a rival at " + x + ", " + z);
        }
    }
}
