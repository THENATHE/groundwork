package com.thenathe.groundwork.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class VillageSpacingTest {
    private static final BoundingBox HOUSE = new BoundingBox(0, 64, 0, 8, 70, 6);

    @Test
    void theGapIsTheRoomBetweenTwoBoxesSeenFromAbove() {
        assertEquals(0, VillageSpacing.gap(HOUSE, new BoundingBox(9, 64, 0, 15, 70, 6)), "wall to wall");
        assertEquals(1, VillageSpacing.gap(HOUSE, new BoundingBox(10, 64, 0, 15, 70, 6)), "a slot one block wide");
        assertEquals(3, VillageSpacing.gap(HOUSE, new BoundingBox(0, 64, 10, 8, 70, 16)));
        // Height plays no part: a house on the cliff above stands just as close.
        assertEquals(1, VillageSpacing.gap(HOUSE, new BoundingBox(10, 90, 0, 15, 96, 6)));
        // Corner to corner, the wider way across counts.
        assertEquals(4, VillageSpacing.gap(HOUSE, new BoundingBox(10, 64, 11, 15, 70, 16)));
        assertTrue(VillageSpacing.gap(HOUSE, new BoundingBox(6, 64, 4, 12, 70, 10)) < 0, "overlapping");
        assertEquals(VillageSpacing.gap(HOUSE, new BoundingBox(10, 64, 0, 15, 70, 6)), VillageSpacing.gap(new BoundingBox(10, 64, 0, 15, 70, 6), HOUSE));
    }

    @Test
    void aSmallPartBelongsToTheBuildingItIsInOrBeside() {
        BoundingBox markerInside = new BoundingBox(3, 65, 3, 3, 65, 3);
        BoundingBox lampBeside = new BoundingBox(9, 64, 2, 9, 67, 2);
        BoundingBox lampOnTheCliffAbove = new BoundingBox(9, 80, 2, 9, 83, 2);
        BoundingBox lampAcrossTheYard = new BoundingBox(12, 64, 2, 12, 67, 2);
        assertEquals(0, VillageSpacing.partRank(markerInside, HOUSE, false));
        assertEquals(2, VillageSpacing.partRank(lampBeside, HOUSE, false));
        assertEquals(1, VillageSpacing.partRank(lampBeside, HOUSE, true), "one the jigsaw attached comes before one that only stands beside");
        assertEquals(VillageSpacing.NO_HOME, VillageSpacing.partRank(lampOnTheCliffAbove, HOUSE, true));
        assertEquals(VillageSpacing.NO_HOME, VillageSpacing.partRank(lampAcrossTheYard, HOUSE, false));
    }
}
