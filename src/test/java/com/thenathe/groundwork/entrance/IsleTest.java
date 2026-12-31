package com.thenathe.groundwork.entrance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.terrain.Rect;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class IsleTest {
    private static final Rect BUILDING = new Rect(100, 200, 108, 208);
    private static final int GROUND = 63;
    private static final Isle ISLE = new Isle(BUILDING, GROUND, 42L);

    @Test
    void theBuildingAndThreeBlocksAroundItStandOnLevelGround() {
        for (int x = BUILDING.minX() - 3; x <= BUILDING.maxX() + 3; x++) {
            for (int z = BUILDING.minZ() - 3; z <= BUILDING.maxZ() + 3; z++) {
                boolean roundedCorner = BUILDING.distanceSquared(x, z) > 9;
                if (!roundedCorner) {
                    assertEquals(GROUND, ISLE.top(x, z), "column " + x + ", " + z);
                }
            }
        }
    }

    @Test
    void theGroundDoesNotClimbGoingOutAndFallsNoMoreThanFourAtOnce() {
        for (int z = BUILDING.minZ() - 4; z <= BUILDING.maxZ() + 4; z += 2) {
            int before = ISLE.top(BUILDING.maxX(), z);
            for (int x = BUILDING.maxX() + 1; x <= BUILDING.maxX() + 40; x++) {
                int here = ISLE.top(x, z);
                // The outline wanders, so the ground may come back up by a row; it never climbs.
                assertTrue(here <= before + 1, "row " + z + " rises at " + x);
                assertTrue(before - here <= 4, "row " + z + " falls " + (before - here) + " at " + x);
                before = here;
            }
        }
    }

    @Test
    void theShoreIsGentleNearTheSurfaceAndSteepBelow() {
        int z = (BUILDING.minZ() + BUILDING.maxZ()) / 2;
        int edge = BUILDING.maxX();
        while (ISLE.top(edge + 1, z) == GROUND) {
            edge++;
        }
        assertTrue(edge - BUILDING.maxX() >= 3 && edge - BUILDING.maxX() <= 6, "the shore is 3 to 6 blocks wide");
        assertEquals(GROUND - 1, ISLE.top(edge + 1, z), "first the water line");
        assertTrue(ISLE.top(edge + 6, z) >= GROUND - 4, "then a gentle bank");
        assertTrue(ISLE.top(edge + 16, z) <= GROUND - 14, "and a steep one below");
    }

    @Test
    void noColumnBeyondTheReachIsRaised() {
        for (int depth : new int[] {2, 8, 20, 40}) {
            int reach = Isle.reach(depth);
            for (int along = -reach - 9; along <= reach + 9; along++) {
                assertTrue(ISLE.top(BUILDING.minX() + along, BUILDING.minZ() - reach - 1) < GROUND - depth);
                assertTrue(ISLE.top(BUILDING.maxX() + reach + 1, BUILDING.minZ() + along) < GROUND - depth);
            }
        }
    }

    @Test
    void theOutlineIsUnevenAndComesFromTheSeed() {
        Set<Integer> widths = new HashSet<>();
        for (int z = BUILDING.minZ(); z <= BUILDING.maxZ(); z++) {
            int edge = BUILDING.maxX();
            while (ISLE.top(edge + 1, z) == GROUND) {
                edge++;
            }
            widths.add(edge - BUILDING.maxX());
        }
        for (int x = BUILDING.minX(); x <= BUILDING.maxX(); x++) {
            int edge = BUILDING.minZ();
            while (ISLE.top(x, edge - 1) == GROUND) {
                edge--;
            }
            widths.add(BUILDING.minZ() - edge);
        }
        assertTrue(widths.size() >= 2, "the shore is not the same width everywhere: " + widths);
        Isle other = new Isle(BUILDING, GROUND, 43L);
        boolean differs = false;
        for (int x = BUILDING.minX() - 8; x <= BUILDING.maxX() + 8 && !differs; x++) {
            differs = ISLE.top(x, BUILDING.minZ() - 5) != other.top(x, BUILDING.minZ() - 5);
        }
        assertTrue(differs, "another seed draws another outline");
        assertNotEquals(0, widths.size());
    }
}
