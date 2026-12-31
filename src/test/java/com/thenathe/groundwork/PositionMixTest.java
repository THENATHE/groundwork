package com.thenathe.groundwork;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PositionMixTest {
    @Test
    void aPlaceAlwaysGivesTheSameNumberAndEveryPlaceAnother() {
        Set<Long> numbers = new HashSet<>();
        for (int x = -64; x < 64; x++) {
            for (int z = -64; z < 64; z++) {
                assertEquals(PositionMix.of(11L, x, z), PositionMix.of(11L, x, z));
                numbers.add(PositionMix.of(11L, x, z));
            }
        }
        assertEquals(128 * 128, numbers.size());
    }

    @Test
    void theCoordinatesAreNotInterchangeableAndTheSeedCounts() {
        assertNotEquals(PositionMix.of(11L, 3, 8), PositionMix.of(11L, 8, 3));
        assertNotEquals(PositionMix.of(11L, 3, 8), PositionMix.of(11L, -3, -8));
        assertNotEquals(PositionMix.of(11L, 3, 8), PositionMix.of(12L, 3, 8));
        assertNotEquals(PositionMix.of(11L, 1, 2, 3), PositionMix.of(11L, 3, 2, 1));
        assertNotEquals(PositionMix.of(11L, 1, 2, 3), PositionMix.of(11L, 1, 2, 4));
    }

    @Test
    void theNextPlaceChangesAboutHalfOfTheBits() {
        long changed = 0;
        int pairs = 0;
        for (int x = 0; x < 100; x++) {
            for (int z = 0; z < 100; z++) {
                changed += Long.bitCount(PositionMix.of(5L, x, z) ^ PositionMix.of(5L, x + 1, z));
                changed += Long.bitCount(PositionMix.of(5L, x, z) ^ PositionMix.of(5L, x, z + 1));
                pairs += 2;
            }
        }
        assertEquals(32.0, (double) changed / pairs, 0.5);
    }

    @Test
    void fractionsAndChoicesStayInRangeAndUseAllOfIt() {
        int[] chosen = new int[7];
        double lowest = 1.0;
        double highest = 0.0;
        for (int x = 0; x < 7000; x++) {
            long number = PositionMix.of(-3L, x, 9);
            double fraction = PositionMix.fraction(number);
            assertTrue(fraction >= 0.0 && fraction < 1.0);
            lowest = Math.min(lowest, fraction);
            highest = Math.max(highest, fraction);
            chosen[PositionMix.below(number, 7)]++;
        }
        assertTrue(lowest < 0.01 && highest > 0.99);
        for (int count : chosen) {
            // 1,000 expected each; six standard deviations either way.
            assertEquals(1000.0, count, 180.0);
        }
    }

    @Test
    void aNamedUseHasASeedOfItsOwn() {
        assertEquals(PositionMix.seedFor("groundwork:path_blocks"), PositionMix.seedFor("groundwork:path_blocks"));
        assertNotEquals(PositionMix.seedFor("groundwork:path_blocks"), PositionMix.seedFor("groundwork:worn_path_edges"));
    }
}
