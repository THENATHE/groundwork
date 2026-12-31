package com.thenathe.groundwork.terrain;

/** The curves of the shaping: how a slope eases out, and how steeply added ground may climb away from a building. */
public final class FadeCurve {
    private FadeCurve() {
    }

    /** Half a cosine wave: 1 at 0, one half at 0.5 and 0 at 1, flat at both ends. */
    public static double fade(double t) {
        if (t <= 0.0) {
            return 1.0;
        }
        if (t >= 1.0) {
            return 0.0;
        }
        return 0.5 * (1.0 + Math.cos(Math.PI * t));
    }

    /**
     * The fade bent by a structure's {@code slopeCurve}. Above 1 the slope hugs the structure; below 1 it is the
     * mirror image and spreads further out. Both ends stay flat.
     */
    public static double weight(double t, double curve) {
        double eased = fade(t);
        if (curve >= 1.0) {
            return Math.pow(eased, curve);
        }
        return 1.0 - Math.pow(1.0 - eased, 1.0 / curve);
    }

    /**
     * How far above a building's level ground may stand at a distance beyond its margin, for a bank of the given
     * grade. It lets go completely where the building's fade ends, so a chunk that does not know the building never
     * disagrees with one that does.
     */
    public static double bank(double grade, double excess, double fadeLength) {
        if (excess <= 0.0) {
            return 0.0;
        }
        if (excess >= fadeLength) {
            return Double.POSITIVE_INFINITY;
        }
        double share = excess / fadeLength;
        return grade * excess / (1.0 - share * share);
    }
}
