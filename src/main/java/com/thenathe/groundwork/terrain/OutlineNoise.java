package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.PositionMix;

/**
 * A smooth value between 0 and 1 for every column of a world, used to shorten fades in places so their outline is
 * not an even ring. It depends on the seed and the column only, so every chunk reads the same value.
 *
 * <p>The world is strewn with points, one somewhere in the middle of every square of {@link #SPACING} columns,
 * each with a number of its own. A column takes the average of the points around it, the near ones counting for
 * more and one further off than {@link #REACH} for nothing. Because the weight depends on the distance alone and
 * the points do not stand in rows, the bulges have no favourite direction. The average is then spread out, since
 * an average of several numbers seldom comes near 0 or 1 by itself.
 */
public final class OutlineNoise {
    /**
     * Side of the square each point is strewn in. A bulge or a dent comes out a little over twice as wide (18 to
     * 19 columns from one crossing of the middle value to the next), which is the length of an ordinary slope: the
     * outline around a single building then has four or five of them, and a village yard's short slope still
     * shows one. With 12 and more the outline of a building was an even ring pushed to one side, with 6 it was
     * nicked.
     */
    static final int SPACING = 8;
    /**
     * Each point keeps this far from the edge of its square, as a share of the side. Nearer the edge, a column
     * can lie far from every point, and there the value changed by up to 0.46 from one column to the next.
     */
    private static final double EDGE_CLEARANCE = 0.35;
    /**
     * How far a point is felt. The nearest point of a square two squares away is a whole side and the clearance
     * off, so nothing outside the nine squares around a column reaches it; and the column's own point is never
     * further than the diagonal of what is left of its square (0.92 sides), so some point always does.
     */
    private static final double REACH = (1.0 + EDGE_CLEARANCE) * SPACING;
    /** Nine in ten of the averages, measured over a million columns, lie between these two; they become 0 and 1. */
    private static final double SPREAD_FROM = 0.23;
    private static final double SPREAD_TO = 0.76;
    private static final int BITS_PER_PART = 21;
    private static final long PART = (1L << BITS_PER_PART) - 1;

    private final long seed;

    public OutlineNoise(long seed) {
        this.seed = seed;
    }

    public double at(int x, int z) {
        int squareX = Math.floorDiv(x, SPACING);
        int squareZ = Math.floorDiv(z, SPACING);
        double weighted = 0.0;
        double weights = 0.0;
        for (int stepZ = -1; stepZ <= 1; stepZ++) {
            for (int stepX = -1; stepX <= 1; stepX++) {
                // One mixed number gives the point its place in the square and its value, 21 bits each.
                long number = PositionMix.of(this.seed, squareX + stepX, squareZ + stepZ);
                double pointX = (squareX + stepX + placeInSquare(number)) * SPACING;
                double pointZ = (squareZ + stepZ + placeInSquare(number >>> BITS_PER_PART)) * SPACING;
                double weight = weightAt(Math.hypot(pointX - x, pointZ - z));
                weighted += weight * part(number >>> 2 * BITS_PER_PART);
                weights += weight;
            }
        }
        return spread(weighted / weights);
    }

    private static double part(long bits) {
        return (bits & PART) / (double) (PART + 1);
    }

    private static double placeInSquare(long bits) {
        return EDGE_CLEARANCE + (1.0 - 2.0 * EDGE_CLEARANCE) * part(bits);
    }

    /** Full at the point, nothing from {@link #REACH} on, and level at both ends so the sum has no creases. */
    private static double weightAt(double distance) {
        if (distance >= REACH) {
            return 0.0;
        }
        double near = 1.0 - distance * distance / (REACH * REACH);
        return near * near;
    }

    private static double spread(double average) {
        double share = Math.clamp((average - SPREAD_FROM) / (SPREAD_TO - SPREAD_FROM), 0.0, 1.0);
        return share * share * (3.0 - 2.0 * share);
    }
}
