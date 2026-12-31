package com.thenathe.groundwork.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.layout.VillageSeat.Fit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class VillageLiftTest {
    private static final int SPREAD = 4;

    @Test
    void aFloorNeverEndsFurtherThanTheLimitFromItsOwnGround() {
        // The tower of the 2026-12-12 report: ground at 70, the village's hill at 85, a neighbour pulling it to 89.
        VillageSeat.Range range = VillageSeat.floorRange(70, 85.0, SPREAD, 6);
        assertEquals(76.0, range.clamp(89.0));
        assertEquals(66.0, range.clamp(40.0));
        for (int maxLift = 0; maxLift <= 32; maxLift++) {
            for (double hill = 30.0; hill <= 110.0; hill += 7.5) {
                VillageSeat.Range limited = VillageSeat.floorRange(70, hill, SPREAD, maxLift);
                for (double wanted = 20.0; wanted <= 120.0; wanted += 3.0) {
                    assertTrue(Math.abs(limited.clamp(wanted) - 70.0) <= maxLift, "lift " + maxLift + ", hill " + hill + ", wanted " + wanted);
                }
            }
        }
    }

    @Test
    void withinTheLimitTheHillStillSetsTheRange() {
        // Hill two blocks above the ground: between the two and four beyond, as before the limit existed.
        VillageSeat.Range range = VillageSeat.floorRange(70, 72.0, SPREAD, 6);
        assertEquals(66.0, range.low());
        assertEquals(76.0, range.high());
        // A limit of zero keeps every house on its own ground.
        assertEquals(70.0, VillageSeat.floorRange(70, 85.0, SPREAD, 0).clamp(80.0));
    }

    @Test
    void waterUnderAnyGroundFloorCellMakesASpotWet() {
        // An L-shaped ground floor, and a pond one column wide at x 12.
        List<int[]> groundFloor = List.of(new int[]{0, 0, 9, 3}, new int[]{0, 4, 3, 9});
        VillageSeat.Water pond = (x, z) -> x == 12 && z >= 0 && z <= 3;
        assertFalse(VillageSeat.overWater(groundFloor, 0, 0, 0, pond));
        // Moved three blocks east, the last column of the long arm is over the pond.
        assertTrue(VillageSeat.overWater(groundFloor, 3, 0, 0, pond));
        // One block east it is dry, but the pond is within the two-block shore margin.
        assertFalse(VillageSeat.overWater(groundFloor, 1, 0, 0, pond));
        assertTrue(VillageSeat.overWater(groundFloor, 1, 0, 2, pond));
        assertFalse(VillageSeat.overWater(groundFloor, 0, 0, 2, pond));
        // The short arm does not reach the pond, and the corner the L leaves open is not part of the floor.
        VillageSeat.Water inTheCorner = (x, z) -> x == 7 && z == 7;
        assertFalse(VillageSeat.overWater(groundFloor, 0, 0, 0, inTheCorner));
    }

    /** A tower's ground floor, 13 by 7, generated in a lake whose shore runs along z = -10: dry from there north. */
    private static final List<int[]> TOWER = List.of(new int[]{0, 0, 12, 6});
    private static final VillageSeat.Water LAKE = (x, z) -> z > -10;

    private static VillageSeat.Spots dryWithShore(VillageSeat.Water water, int margin) {
        return (dx, dz) -> VillageSeat.overWater(TOWER, dx, dz, margin, water) ? Fit.WET : Fit.GOOD;
    }

    @Test
    void theNearestDrySpotIsTaken() {
        // The south wall and the two-block shore margin must clear the water: 6 + 2 + dz <= -10.
        VillageSeat.Offset spot = VillageSeat.nearestSpot(48, 2, 0.0, 0.0, dryWithShore(LAKE, 2));
        assertEquals(new VillageSeat.Offset(0, -18), spot);
        // Dry under the whole ground floor only, the water's edge allowed: two blocks nearer.
        assertEquals(new VillageSeat.Offset(0, -16), VillageSeat.nearestSpot(48, 2, 0.0, 0.0, dryWithShore(LAKE, 0)));
        assertFalse(VillageSeat.overWater(TOWER, spot.dx(), spot.dz(), 0, LAKE));
    }

    @Test
    void aSpotBeyondTheReachIsNotFound() {
        // The tower of issue 3: the only free ground lay a little over 24 blocks off, 14 east and 20 north.
        VillageSeat.Spots oneSpot = (dx, dz) -> dx == 14 && dz == -20 ? Fit.GOOD : Fit.WET;
        assertNull(VillageSeat.nearestSpot(24, 2, 0.0, 0.0, oneSpot));
        assertEquals(new VillageSeat.Offset(14, -20), VillageSeat.nearestSpot(48, 2, 0.0, 0.0, oneSpot));
        // Open water all round: the group stays, and the water rule decides.
        assertNull(VillageSeat.nearestSpot(48, 2, 0.0, 0.0, (dx, dz) -> Fit.WET));
        // Nothing is ever tried outside the reach, or at the spot it stands on.
        VillageSeat.nearestSpot(48, 2, 0.0, 0.0, (dx, dz) -> {
            assertTrue(dx * dx + dz * dz <= 48 * 48 && (dx != 0 || dz != 0), dx + " " + dz);
            return Fit.WET;
        });
    }

    @Test
    void ofTwoSpotsEquallyNearTheOneTowardsTheCentreWins() {
        // Dry land 10 blocks off to the east and to the west; the group stands 30 blocks east of the centre.
        VillageSeat.Spots eitherSide = (dx, dz) -> Math.abs(dx) >= 10 ? Fit.GOOD : Fit.WET;
        assertEquals(new VillageSeat.Offset(-10, 0), VillageSeat.nearestSpot(48, 2, 30.0, 0.0, eitherSide));
        assertEquals(new VillageSeat.Offset(10, 0), VillageSeat.nearestSpot(48, 2, -30.0, 0.0, eitherSide));
    }

    @Test
    void aSpotOverADropIsOnlyTakenWhenNoGoodOneIsInReach() {
        VillageSeat.Spots cliffThenMeadow = (dx, dz) -> dz <= -30 ? Fit.GOOD : dz <= -8 ? Fit.STEEP : Fit.WET;
        assertEquals(new VillageSeat.Offset(0, -30), VillageSeat.nearestSpot(48, 2, 0.0, 0.0, cliffThenMeadow));
        assertEquals(new VillageSeat.Offset(0, -8), VillageSeat.nearestSpot(24, 2, 0.0, 0.0, cliffThenMeadow));
    }

    @Test
    void theSearchTriesTheSameSpotsInTheSameOrderEveryTime() {
        List<VillageSeat.Offset> first = new ArrayList<>();
        List<VillageSeat.Offset> second = new ArrayList<>();
        VillageSeat.nearestSpot(48, 2, 17.5, -42.0, (dx, dz) -> {
            first.add(new VillageSeat.Offset(dx, dz));
            return Fit.WET;
        });
        VillageSeat.nearestSpot(48, 2, 17.5, -42.0, (dx, dz) -> {
            second.add(new VillageSeat.Offset(dx, dz));
            return Fit.WET;
        });
        assertEquals(first, second);
        for (int i = 1; i < first.size(); i++) {
            VillageSeat.Offset nearer = first.get(i - 1);
            VillageSeat.Offset further = first.get(i);
            assertTrue(nearer.dx() * nearer.dx() + nearer.dz() * nearer.dz() <= further.dx() * further.dx() + further.dz() * further.dz());
        }
    }

    @Test
    void aVillageInTheWaterComesAshoreAsAWhole() {
        // A lake west of x = 20: the village's buildings are dry once it has moved 20 east, half of them after 10.
        VillageSeat.WetArea lake = (dx, dz) -> dx >= 20 ? 0.0 : dx >= 10 ? 500.0 : dx >= 4 ? 900.0 : Double.POSITIVE_INFINITY;
        // The nearest move that leaves no more than a tenth over water, not the first that is merely better.
        assertEquals(new VillageSeat.Offset(24, 0), VillageSeat.wayAshore(48, 8, 100.0, lake));
        // With no such move in reach, the one that leaves the least.
        assertEquals(new VillageSeat.Offset(16, 0), VillageSeat.wayAshore(16, 8, 100.0, lake));
        // No move at all when none is better than staying.
        assertNull(VillageSeat.wayAshore(48, 8, 100.0, (dx, dz) -> Double.POSITIVE_INFINITY));
        assertNull(VillageSeat.wayAshore(48, 8, 100.0, (dx, dz) -> dx == 0 && dz == 0 ? 50.0 : 60.0));
    }

    @Test
    void theStepLeftBetweenTwoFloorsIsWhatTheirGapCannotSlope() {
        // Three blocks apart, the least there is: one block of level ground at each wall and one to step on.
        assertEquals(0.0, VillageSeat.stepLeft(2.0, 3.0));
        assertEquals(5.0, VillageSeat.stepLeft(-7.0, 3.0));
        // Wall to wall, floors may differ by one.
        assertEquals(0.0, VillageSeat.stepLeft(1.0, 0.0));
        assertEquals(3.0, VillageSeat.stepLeft(4.0, 0.0));
        // The same seven blocks need eight of room to be a slope.
        assertEquals(0.0, VillageSeat.stepLeft(7.0, 8.0));
    }
}
