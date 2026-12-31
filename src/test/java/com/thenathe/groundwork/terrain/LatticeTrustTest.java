package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.terrain.NaturalHeights.Column;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LatticeTrustTest {
    /** Made-up terrain: a height for every column. */
    private static Column natural(int x, int z) {
        int floor = 60 + Math.floorMod(x * 3 + z * 5, 17);
        return new Column(Math.max(floor, 62), floor);
    }

    private static Column[] lattice(int minX, int minZ, int count, int step) {
        Column[] columns = new Column[count * count];
        for (int index = 0; index < columns.length; index++) {
            columns[index] = natural(minX + index % count * step, minZ + index / count * step);
        }
        return columns;
    }

    @Test
    void theFirstLatticesOfASpacingAreReadAgainInFullAndOfTheLaterOnesOneColumnNowAndThen() {
        LatticeTrust trust = new LatticeTrust();
        AtomicInteger singleReads = new AtomicInteger();
        NaturalGround alone = (x, z) -> {
            singleReads.incrementAndGet();
            return natural(x, z);
        };
        for (int number = 0; number < LatticeTrust.LATTICES_COMPARED_IN_FULL; number++) {
            assertNull(trust.check(lattice(number * 16, 0, 16, 1), number * 16, 0, 16, 1, alone));
        }
        assertEquals(LatticeTrust.LATTICES_COMPARED_IN_FULL * 256, singleReads.getAndSet(0));
        int later = 400;
        for (int number = 0; number < later; number++) {
            assertNull(trust.check(lattice(number * 16, 160, 16, 1), number * 16, 160, 16, 1, alone));
        }
        // One column of one lattice in four: 100 expected, and seven standard deviations either way.
        assertEquals((double) later / LatticeTrust.LATER_LATTICES_PER_CHECK, singleReads.getAndSet(0), 60.0);

        // Another spacing has proved nothing yet.
        assertNull(trust.check(lattice(0, 0, 5, 4), 0, 0, 5, 4, alone));
        assertEquals(25, singleReads.get());
        assertFalse(trust.isWithdrawn());
    }

    @Test
    void aLatticeThatIsWrongEverywhereIsCaughtAtOnce() {
        LatticeTrust trust = new LatticeTrust();
        Column[] shifted = lattice(32, 48, 16, 1);
        for (int index = 0; index < shifted.length; index++) {
            shifted[index] = new Column(shifted[index].surface() + 1, shifted[index].floor() + 1);
        }
        LatticeTrust.Difference difference = trust.check(shifted, 32, 48, 16, 1, LatticeTrustTest::natural);
        assertNotNull(difference);
        assertEquals(32, difference.x());
        assertEquals(48, difference.z());
        assertEquals(natural(32, 48), difference.alone());
        assertEquals(shifted[0], difference.inLattice());
    }

    @Test
    void aColumnOfASteppedLatticeIsReadAgainWhereItReallyLies() {
        LatticeTrust trust = new LatticeTrust();
        Column[] columns = lattice(-64, 16, 5, 4);
        // Row 3, 2 across: the column at -64 + 2 * 4, 16 + 3 * 4.
        columns[3 * 5 + 2] = new Column(200, 200);
        LatticeTrust.Difference difference = trust.check(columns, -64, 16, 5, 4, LatticeTrustTest::natural);
        assertNotNull(difference);
        assertEquals(-56, difference.x());
        assertEquals(28, difference.z());
    }

    @Test
    void aLatticeThatIsWrongInAFewColumnsIsCaughtBeforeLong() {
        LatticeTrust trust = new LatticeTrust();
        for (int number = 0; number < LatticeTrust.LATTICES_COMPARED_IN_FULL; number++) {
            assertNull(trust.check(lattice(number * 16, -16, 16, 1), number * 16, -16, 16, 1, LatticeTrustTest::natural));
        }
        int lattices = 0;
        LatticeTrust.Difference difference = null;
        for (int tileZ = 0; tileZ < 64 && difference == null; tileZ++) {
            for (int tileX = 0; tileX < 64 && difference == null; tileX++) {
                Column[] columns = lattice(tileX * 16, tileZ * 16, 16, 1);
                // One column in every row is a block too low.
                for (int row = 0; row < 16; row++) {
                    int wrong = row * 16 + (row * 5 + 3) % 16;
                    columns[wrong] = new Column(columns[wrong].surface(), columns[wrong].floor() - 1);
                }
                difference = trust.check(columns, tileX * 16, tileZ * 16, 16, 1, LatticeTrustTest::natural);
                lattices++;
            }
        }
        // One column in 16 is wrong and one lattice in four has a column read again: 64 lattices on average.
        assertNotNull(difference, "the wrong columns went unnoticed through " + lattices + " lattices");
        assertTrue(lattices < 8 * 64, "it took " + lattices + " lattices");
    }

    @Test
    void everyPlaceInALatticeHasItsTurn() {
        LatticeTrust trust = new LatticeTrust();
        for (int number = 0; number < LatticeTrust.LATTICES_COMPARED_IN_FULL; number++) {
            trust.check(lattice(number * 16, -16, 16, 1), number * 16, -16, 16, 1, LatticeTrustTest::natural);
        }
        Set<Integer> placesRead = new HashSet<>();
        for (int tileZ = 0; tileZ < 128; tileZ++) {
            for (int tileX = 0; tileX < 128; tileX++) {
                int minX = tileX * 16;
                int minZ = tileZ * 16;
                trust.check(lattice(minX, minZ, 16, 1), minX, minZ, 16, 1, (x, z) -> {
                    placesRead.add((z - minZ) * 16 + (x - minX));
                    return natural(x, z);
                });
            }
        }
        assertEquals(256, placesRead.size());
    }

    @Test
    void trustIsWithdrawnOnceAndForGood() {
        LatticeTrust trust = new LatticeTrust();
        assertFalse(trust.isWithdrawn());
        assertTrue(trust.withdraw());
        assertFalse(trust.withdraw());
        assertTrue(trust.isWithdrawn());
    }
}
