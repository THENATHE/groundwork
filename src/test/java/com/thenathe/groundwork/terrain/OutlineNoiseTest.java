package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class OutlineNoiseTest {
    private static final long[] SEEDS = {0L, 42L, -77L, 2026L};
    private static final int SIDE = 256;

    @Test
    void everyValueLiesBetweenNoughtAndOneAndBothEndsAreReached() {
        for (long seed : SEEDS) {
            OutlineNoise noise = new OutlineNoise(seed);
            double lowest = 1.0;
            double highest = 0.0;
            double sum = 0.0;
            for (int z = -SIDE / 2; z < SIDE / 2; z++) {
                for (int x = -SIDE / 2; x < SIDE / 2; x++) {
                    double value = noise.at(x, z);
                    assertTrue(value >= 0.0 && value <= 1.0, "value " + value + " at " + x + ", " + z);
                    lowest = Math.min(lowest, value);
                    highest = Math.max(highest, value);
                    sum += value;
                }
            }
            assertEquals(0.0, lowest, 0.02);
            assertEquals(1.0, highest, 0.02);
            assertEquals(0.5, sum / (SIDE * SIDE), 0.06);
        }
    }

    @Test
    void neighbouringColumnsAreCloseAlsoAcrossTheOriginAndSquareBorders() {
        for (long seed : SEEDS) {
            OutlineNoise noise = new OutlineNoise(seed);
            for (int z = -SIDE / 2; z < SIDE / 2; z++) {
                for (int x = -SIDE / 2; x < SIDE / 2; x++) {
                    double here = noise.at(x, z);
                    assertTrue(Math.abs(noise.at(x + 1, z) - here) < 0.4, "step in x at " + x + ", " + z);
                    assertTrue(Math.abs(noise.at(x, z + 1) - here) < 0.4, "step in z at " + x + ", " + z);
                }
            }
        }
    }

    @Test
    void theSameColumnGivesTheSameValueWhoeverAsksAndWhen() throws Exception {
        OutlineNoise noise = new OutlineNoise(42L);
        OutlineNoise sameSeed = new OutlineNoise(42L);
        double[] expected = new double[SIDE * SIDE];
        for (int index = 0; index < expected.length; index++) {
            expected[index] = noise.at(index % SIDE - 100, index / SIDE - 100);
            assertEquals(expected[index], sameSeed.at(index % SIDE - 100, index / SIDE - 100));
        }
        ExecutorService threads = Executors.newFixedThreadPool(4);
        try {
            List<Future<Boolean>> answers = new ArrayList<>();
            for (int thread = 0; thread < 4; thread++) {
                int first = thread;
                answers.add(threads.submit(() -> {
                    // Each thread walks the columns in another order.
                    for (int step = 0; step < expected.length; step++) {
                        int index = (first * 7919 + step * (2 * first + 1)) % expected.length;
                        if (noise.at(index % SIDE - 100, index / SIDE - 100) != expected[index]) {
                            return false;
                        }
                    }
                    return true;
                }));
            }
            for (Future<Boolean> answer : answers) {
                assertTrue(answer.get());
            }
        } finally {
            threads.shutdown();
        }
    }

    @Test
    void anotherSeedGivesAnotherField() {
        OutlineNoise noise = new OutlineNoise(42L);
        OutlineNoise other = new OutlineNoise(43L);
        int differing = 0;
        for (int index = 0; index < 1000; index++) {
            if (Math.abs(noise.at(index * 3, index * 5) - other.at(index * 3, index * 5)) > 0.1) {
                differing++;
            }
        }
        assertTrue(differing > 500, "only " + differing + " of 1000 columns differ between two seeds");
        assertNotEquals(noise.at(10, 20), noise.at(20, 10));
    }

    /** The field must look the same along the rows, along the columns and along both diagonals. */
    @Test
    void noDirectionIsFavoured() {
        double alongX = 0.0;
        double alongZ = 0.0;
        double alongOneDiagonal = 0.0;
        double alongTheOther = 0.0;
        for (long seed : SEEDS) {
            OutlineNoise noise = new OutlineNoise(seed);
            for (int z = 0; z < SIDE; z++) {
                for (int x = 0; x < SIDE; x++) {
                    double here = noise.at(x, z);
                    alongX += Math.abs(noise.at(x + 1, z) - here);
                    alongZ += Math.abs(noise.at(x, z + 1) - here);
                    // A diagonal step is longer, so its change is taken per block.
                    alongOneDiagonal += Math.abs(noise.at(x + 1, z + 1) - here) / Math.sqrt(2.0);
                    alongTheOther += Math.abs(noise.at(x + 1, z - 1) - here) / Math.sqrt(2.0);
                }
            }
        }
        double mean = (alongX + alongZ + alongOneDiagonal + alongTheOther) / 4.0;
        for (double direction : new double[] {alongX, alongZ, alongOneDiagonal, alongTheOther}) {
            assertEquals(1.0, direction / mean, 0.05);
        }
    }

    /** A bulge has to be about as wide as a slope is long: a few to an outline, not one and not twenty. */
    @Test
    void bulgesAreAboutAsWideAsAnOrdinarySlopeIsLong() {
        int crossings = 0;
        int steps = 0;
        for (long seed : SEEDS) {
            OutlineNoise noise = new OutlineNoise(seed);
            for (int z = 0; z < SIDE; z++) {
                for (int x = 0; x < SIDE; x++) {
                    if (noise.at(x, z) < 0.5 != noise.at(x + 1, z) < 0.5) {
                        crossings++;
                    }
                    steps++;
                }
            }
        }
        double width = (double) steps / crossings;
        assertTrue(width > 12.0 && width < 24.0, "a bulge is " + width + " columns wide");
    }
}
