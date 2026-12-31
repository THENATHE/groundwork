package com.thenathe.groundwork;

import net.minecraft.world.level.levelgen.RandomSupport;

/**
 * Repeatable, well-mixed numbers for places in a world: the one source of every "random but always the same here"
 * choice Groundwork makes. A number depends on the seed it is given and the coordinates alone, never on the thread,
 * the chunk or the order of generation.
 *
 * <p>There is no arithmetic of its own in here. The seed takes in one coordinate at a time and is run through the
 * game's 64-bit mixer after each, the one the game seeds its own random sources with. Every step is one-to-one, so
 * two places only share a number by chance, and the coordinates are not interchangeable.
 */
public final class PositionMix {
    private PositionMix() {
    }

    public static long of(long seed, int first, int second) {
        return stirred(stirred(seed + first) + second);
    }

    public static long of(long seed, int first, int second, int third) {
        return stirred(of(seed, first, second) + third);
    }

    /** The game's mixer on its own, for a number that has already taken in everything it depends on. */
    public static long stirred(long number) {
        return RandomSupport.mixStafford13(number);
    }

    /**
     * A seed for one named use, so that two uses do not make related choices at the same place. It is the game's
     * own hash of the name, the way the game derives a seed from an identifier.
     */
    public static long seedFor(String use) {
        return RandomSupport.seedFromHashOf(use).seedLo();
    }

    /** A mixed number as a fraction: 0 inclusive to 1 exclusive, from its top 53 bits. */
    public static double fraction(long mixed) {
        return (mixed >>> 11) / (double) (1L << 53);
    }

    /** A mixed number as a choice among {@code bound} things: 0 to {@code bound - 1}. */
    public static int below(long mixed, int bound) {
        return (int) Math.floorMod(mixed, (long) bound);
    }
}
