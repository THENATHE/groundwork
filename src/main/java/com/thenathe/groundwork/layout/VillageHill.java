package com.thenathe.groundwork.layout;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The hill a village stands on, fitted through the natural ground under its buildings.
 *
 * <p>At any spot the hill is the tilted plane that best fits the nearby buildings' ground, nearer and bigger ones
 * counting more, so it bends with a curved hillside instead of forcing one slope on the whole village. Buildings far
 * off the hill their neighbours describe (one on a spire, one in a gully) count less, so a single odd one cannot bend
 * the hill towards itself. Each local plane is tilted at most {@link #MAX_SLOPE}, so a very steep hillside comes out a
 * little flatter than the ground.
 */
final class VillageHill {
    /** About 31 degrees. */
    private static final double MAX_SLOPE = 0.6;
    /** Buildings this far away count about a third as much as one right here. */
    private static final double REACH = 28.0;
    /** Buildings further than this off their neighbours' hill start to count less. */
    private static final double TOLERANCE = 6.0;
    private static final int TRUST_PASSES = 3;

    private final List<Point> points = new ArrayList<>();

    private static final class Point {
        final double x;
        final double z;
        final double height;
        final double weight;
        double trust = 1.0;

        Point(double x, double z, double height, double weight) {
            this.x = x;
            this.z = z;
            this.height = height;
            this.weight = weight;
        }
    }

    /** Adds the ground under one building; {@code weight} is usually its footprint area. */
    void add(double x, double z, double height, double weight) {
        this.points.add(new Point(x, z, height, weight));
    }

    /** Checks every building against the hill its neighbours describe and lowers the trust in the odd ones. */
    void settle() {
        for (int pass = 0; pass < TRUST_PASSES; pass++) {
            double[] trust = new double[this.points.size()];
            for (int i = 0; i < trust.length; i++) {
                Point point = this.points.get(i);
                double expected = this.at(point.x, point.z, point);
                double residual = Double.isNaN(expected) ? 0.0 : (point.height - expected) / TOLERANCE;
                trust[i] = 1.0 / (1.0 + residual * residual);
            }
            for (int i = 0; i < trust.length; i++) {
                this.points.get(i).trust = trust[i];
            }
        }
    }

    /** The hill's height at a spot, or NaN when no building is near enough to tell. */
    double at(double x, double z) {
        return this.at(x, z, null);
    }

    private double at(double x, double z, @Nullable Point excluded) {
        // Weighted least squares for height = a + b dx + c dz, with dx and dz measured from the spot itself.
        double sw = 0, sx = 0, sz = 0, sxx = 0, sxz = 0, szz = 0, sh = 0, sxh = 0, szh = 0;
        int used = 0;
        for (Point point : this.points) {
            if (point == excluded) {
                continue;
            }
            double dx = point.x - x;
            double dz = point.z - z;
            double w = point.weight * point.trust * Math.exp(-(dx * dx + dz * dz) / (REACH * REACH));
            if (w < 1.0E-6) {
                continue;
            }
            double h = point.height;
            sw += w;
            sx += w * dx;
            sz += w * dz;
            sxx += w * dx * dx;
            sxz += w * dx * dz;
            szz += w * dz * dz;
            sh += w * h;
            sxh += w * dx * h;
            szh += w * dz * h;
            used++;
        }
        if (used == 0) {
            return Double.NaN;
        }
        double determinant = sw * (sxx * szz - sxz * sxz) - sx * (sx * szz - sxz * sz) + sz * (sx * sxz - sxx * sz);
        if (used < 3 || Math.abs(determinant) < 1.0E-6 * sw * sw * sw) {
            // Too few buildings nearby, or all in a row: level ground at their average height.
            return sh / sw;
        }
        double slopeX = (sw * (sxh * szz - sxz * szh) - sh * (sx * szz - sxz * sz) + sz * (sx * szh - sxh * sz)) / determinant;
        double slopeZ = (sw * (sxx * szh - sxh * sxz) - sx * (sx * szh - sxh * sz) + sh * (sx * sxz - sxx * sz)) / determinant;
        double slope = Math.hypot(slopeX, slopeZ);
        if (slope > MAX_SLOPE) {
            slopeX *= MAX_SLOPE / slope;
            slopeZ *= MAX_SLOPE / slope;
        }
        // The plane's height here, with the (possibly flattened) slope taken out of every point.
        return (sh - slopeX * sx - slopeZ * sz) / sw;
    }
}
