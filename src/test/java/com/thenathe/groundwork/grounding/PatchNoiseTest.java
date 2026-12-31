package com.thenathe.groundwork.grounding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PatchNoiseTest {
    @Test
    void theSamePositionAlwaysRollsTheSame() {
        for (int x = -50; x < 50; x += 7) {
            for (int z = -50; z < 50; z += 5) {
                int roll = PatchNoise.roll(42L, x, 64, z);
                assertEquals(roll, PatchNoise.roll(42L, x, 64, z));
                assertTrue(roll >= 0 && roll <= 255);
            }
        }
    }

    @Test
    void rollsLieInPatchesNotInSpecks() {
        // Next-door columns share a roll far more often than the one time in 256 that chance would give.
        int same = 0;
        int pairs = 0;
        for (int x = -64; x < 64; x++) {
            for (int z = -64; z < 64; z++) {
                same += PatchNoise.roll(7L, x, 70, z) == PatchNoise.roll(7L, x + 1, 70, z) ? 1 : 0;
                pairs++;
            }
        }
        assertTrue(same > pairs / 2, same + " of " + pairs);
        assertTrue(same < pairs * 9 / 10, same + " of " + pairs);
    }

    @Test
    void rollsAreSpreadEvenly() {
        int[] quarters = new int[4];
        for (int x = 0; x < 256; x++) {
            for (int z = 0; z < 256; z++) {
                quarters[PatchNoise.roll(99L, x, 64, z) >> 6]++;
            }
        }
        for (int quarter : quarters) {
            assertEquals(16384, quarter, 2000);
        }
    }

    @Test
    void anotherSeedOrAnotherLayerGivesOtherPatches() {
        int differsBySeed = 0;
        int differsByLayer = 0;
        for (int x = 0; x < 64; x++) {
            differsBySeed += PatchNoise.roll(1L, x, 64, 3) != PatchNoise.roll(2L, x, 64, 3) ? 1 : 0;
            differsByLayer += PatchNoise.roll(1L, x, 64, 3) != PatchNoise.roll(1L, x, 70, 3) ? 1 : 0;
        }
        assertTrue(differsBySeed > 48);
        assertTrue(differsByLayer > 48);
        assertNotEquals(0, differsBySeed);
    }

    @Test
    void everyBitOfASquaresNumberIsSetAboutHalfTheTime() {
        int[] set = new int[64];
        int squares = 0;
        for (int cellX = -40; cellX < 40; cellX++) {
            for (int cellZ = -40; cellZ < 40; cellZ++) {
                long number = PatchNoise.squareNumber(123456789L, cellX, cellZ);
                for (int bit = 0; bit < 64; bit++) {
                    set[bit] += (int) (number >>> bit & 1);
                }
                squares++;
            }
        }
        for (int bit = 0; bit < 64; bit++) {
            // 6400 squares: half is 3200, and five standard deviations either way is 200.
            assertEquals(squares / 2, set[bit], 200, "bit " + bit);
        }
    }

    @Test
    void aSmallChangeOfSeedOrSquareChangesAboutHalfTheBits() {
        long changedBySeed = 0;
        long changedByX = 0;
        long changedByZ = 0;
        int trials = 0;
        for (int cellX = -20; cellX < 20; cellX++) {
            for (int cellZ = -20; cellZ < 20; cellZ++) {
                for (int seedBit = 0; seedBit < 64; seedBit += 9) {
                    long number = PatchNoise.squareNumber(5L, cellX, cellZ);
                    changedBySeed += Long.bitCount(number ^ PatchNoise.squareNumber(5L ^ 1L << seedBit, cellX, cellZ));
                    changedByX += Long.bitCount(number ^ PatchNoise.squareNumber(5L, cellX + 1, cellZ));
                    changedByZ += Long.bitCount(number ^ PatchNoise.squareNumber(5L, cellX, cellZ + 1));
                    trials++;
                }
            }
        }
        assertEquals(32.0, (double) changedBySeed / trials, 0.5);
        assertEquals(32.0, (double) changedByX / trials, 0.5);
        assertEquals(32.0, (double) changedByZ / trials, 0.5);
    }

    @Test
    void theTwoCoordinatesOfASquareAreNotInterchangeable() {
        int same = 0;
        for (int a = 0; a < 64; a++) {
            for (int b = a + 1; b < 64; b++) {
                same += PatchNoise.squareNumber(77L, a, b) == PatchNoise.squareNumber(77L, b, a) ? 1 : 0;
                same += PatchNoise.squareNumber(77L, a, b) == PatchNoise.squareNumber(77L, -a, -b) ? 1 : 0;
            }
        }
        assertEquals(0, same);
    }

    @Test
    void noSquareNumberComesUpTwiceInAVillageSizedArea() {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int cellX = -64; cellX < 64; cellX++) {
            for (int cellZ = -64; cellZ < 64; cellZ++) {
                assertTrue(seen.add(PatchNoise.squareNumber(2026L, cellX, cellZ)), cellX + " " + cellZ);
            }
        }
    }

    @Test
    void patchesAreAboutSixteenColumnsAndNoneIsHuge() {
        java.util.Map<Long, Integer> sizes = new java.util.HashMap<>();
        int side = 256;
        for (int x = 0; x < side; x++) {
            for (int z = 0; z < side; z++) {
                sizes.merge(PatchNoise.patchNumber(31L, x, z), 1, Integer::sum);
            }
        }
        double average = (double) side * side / sizes.size();
        assertEquals(16.0, average, 1.0);
        assertTrue(sizes.values().stream().mapToInt(Integer::intValue).max().orElse(0) <= 49, "largest patch");
    }
}
