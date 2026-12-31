package com.thenathe.groundwork.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class PathRouterTest {
    @Test
    void routesAroundBuildings() {
        PathRouter router = new PathRouter(0, 0, 40, 40);
        BoundingBox house = new BoundingBox(15, 0, 5, 25, 5, 35);
        router.addBuilding(house);
        router.markUsed(35, 20);
        int[] route = router.route(5, 20, 35, 20);
        assertTrue(route.length > 0);
        assertEquals(5, route[0]);
        assertEquals(20, route[1]);
        assertEquals(35, route[route.length - 2]);
        for (int i = 0; i + 1 < route.length; i += 2) {
            assertFalse(house.isInside(route[i], 0, route[i + 1]), "route enters the building at " + route[i] + "," + route[i + 1]);
        }
    }

    @Test
    void laterRoutesJoinEarlierPaths() {
        PathRouter router = new PathRouter(0, 0, 60, 60);
        router.markUsed(30, 0);
        int[] trunk = router.route(30, 50, 30, 0);
        for (int i = 0; i + 1 < trunk.length; i += 2) {
            router.markUsed(trunk[i], trunk[i + 1]);
        }
        int[] branch = router.route(40, 50, 30, 0);
        // The branch stops where it meets the trunk instead of running beside it all the way.
        int endZ = branch[branch.length - 1];
        assertTrue(endZ > 30, "branch ran to z " + endZ);
        assertTrue(router.usage(branch[branch.length - 2], endZ) > 0);
    }

    @Test
    void walledInDoorGetsNoRoute() {
        PathRouter router = new PathRouter(0, 0, 20, 20);
        router.addBuilding(new BoundingBox(5, 0, 5, 15, 5, 15));
        assertEquals(0, router.route(10, 10, 0, 0).length);
    }
}
