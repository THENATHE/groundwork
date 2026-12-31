package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.PositionMix;
import com.thenathe.groundwork.terrain.NaturalHeights.Column;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;

/**
 * How far one world's lattice reads are believed (see {@link NaturalHeights#prefetch}).
 *
 * <p>A column read in a lattice has to come out exactly as it does alone. The game's own generator keeps to that,
 * but a terrain mod may compute density from the volume it is asked for, and then the two differ. Nothing about a
 * generator says so beforehand, so the lattices themselves are checked against single columns:
 *
 * <ul>
 * <li>The first {@value #LATTICES_COMPARED_IN_FULL} lattices of every spacing are read again column by column, all
 * of them, before anything of theirs is stored. A generator that depends on its volume everywhere gives itself
 * away on the first. More than one are compared because over open sea two different densities still give the same
 * surface, and each spacing proves itself separately because only a spacing of one is a volume the game itself
 * fills chunks from.
 * <li>After that, one lattice in {@value #LATER_LATTICES_PER_CHECK} has one column read again, a different place
 * in the lattice each time. This is for a generator that only differs in some places, a biome or a region of its
 * own: there most lattices are wrong, and the first handful of them is enough.
 * </ul>
 *
 * <p>What it costs, measured on the game's own Overworld: a column alone takes 0.2 to 0.4 ms, a lattice of 16 by 16
 * columns 6.4 ms and one of 5 by 5 columns four apart 2.6 ms. The full comparisons are 1,124 single columns, about
 * half a second, once per world. With a column of every later lattice read again, the checks came to 1.0 s of the
 * 8.5 s a survey of fifteen structures spent reading heights (680 lattices); with one lattice in four, to 0.6 to
 * 0.8 s, nearly all of it the half second at the start. Against that, reading a chunk as a lattice costs a
 * fourteenth of reading its columns alone.
 *
 * <p>One column that differs withdraws the trust for good. The caller then drops everything remembered of the
 * world, since any of it may have come from a lattice, and reads single columns from there on.
 */
final class LatticeTrust {
    static final int LATTICES_COMPARED_IN_FULL = 4;
    /** Of the later lattices, one in this many has a column read again. */
    static final int LATER_LATTICES_PER_CHECK = 4;

    private final Map<Integer, AtomicInteger> comparedInFull = new ConcurrentHashMap<>();
    private final AtomicBoolean withdrawn = new AtomicBoolean();

    /** A column that came out differently in a lattice and alone. */
    record Difference(int x, int z, Column inLattice, Column alone) {
    }

    boolean isWithdrawn() {
        return this.withdrawn.get();
    }

    /** @return true for the one caller that withdrew it, who then clears up and reports it */
    boolean withdraw() {
        return this.withdrawn.compareAndSet(false, true);
    }

    /**
     * Reads some of a lattice's columns again on their own: all of them for the first lattices of a spacing, a few
     * afterwards.
     *
     * @param lattice the columns as read together, row by row
     * @return the first column that differs, or null when all that were read again agree
     */
    @Nullable Difference check(Column[] lattice, int minX, int minZ, int count, int step, NaturalGround alone) {
        if (this.isAmongTheFirst(step)) {
            for (int index = 0; index < lattice.length; index++) {
                Difference difference = readAgain(lattice, index, minX, minZ, count, step, alone);
                if (difference != null) {
                    return difference;
                }
            }
            return null;
        }
        // Whether a later lattice is checked, and in which column, depends on where it lies: no counter is shared
        // between threads, and over many lattices every place in one has its turn.
        long draw = PositionMix.of(0L, minX, minZ);
        if (PositionMix.below(draw, LATER_LATTICES_PER_CHECK) != 0) {
            return null;
        }
        return readAgain(lattice, PositionMix.below(PositionMix.stirred(draw), lattice.length), minX, minZ, count, step, alone);
    }

    private static @Nullable Difference readAgain(Column[] lattice, int index, int minX, int minZ, int count, int step, NaturalGround alone) {
        int x = minX + index % count * step;
        int z = minZ + index / count * step;
        Column single = alone.at(x, z);
        return single.equals(lattice[index]) ? null : new Difference(x, z, lattice[index], single);
    }

    private boolean isAmongTheFirst(int step) {
        AtomicInteger compared = this.comparedInFull.computeIfAbsent(step, key -> new AtomicInteger());
        return compared.get() < LATTICES_COMPARED_IN_FULL && compared.getAndIncrement() < LATTICES_COMPARED_IN_FULL;
    }
}
