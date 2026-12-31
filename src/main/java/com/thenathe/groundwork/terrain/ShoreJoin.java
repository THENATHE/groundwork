package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.config.GroundworkSettings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A strip of ground that joins a building standing as an island in shallow water to the nearest dry land. It runs
 * from the building's level down (or up) to the shore, is as wide as a village path and never wider than the building.
 */
public final class ShoreJoin {
    private final Map<Long, Integer> tops;
    private final Rect bounds;

    private ShoreJoin(Map<Long, Integer> tops, Rect bounds) {
        this.tops = tops;
        this.bounds = bounds;
    }

    public Rect bounds() {
        return this.bounds;
    }

    public int columns() {
        return this.tops.size();
    }

    /** The y of the strip's top block in a column, or null where the strip does not run. */
    public @Nullable Integer topAt(int x, int z) {
        return this.bounds.contains(x, z) ? this.tops.get(key(x, z)) : null;
    }

    /**
     * The strip for a building with footings and no dry pad column, or null when there is no shore near enough, or
     * when any column of the strip is too deep or lies in another piece's box: a join is made whole or not at all.
     */
    public static @Nullable ShoreJoin plan(PieceShape piece, GroundworkSettings.Terrain settings, NaturalGround ground, List<Box> otherBoxes) {
        int reach = settings.shoreJoinDistance();
        Rect floor = Rect.around(piece.groundFloor());
        int[] landing = nearestDryColumn(piece, floor.grown(reach), reach, ground);
        if (landing == null) {
            return null;
        }
        int[] anchor = nearestFloorColumn(piece, landing);
        int halfWidth = Math.min(Math.clamp((floor.shorterSide() - 1) / 4, 1, 2), (floor.shorterSide() - 1) / 2);
        int landingHeight = ground.at(landing[0], landing[1]).floor();

        Map<Long, Integer> tops = new HashMap<>();
        Rect line = new Rect(Math.min(anchor[0], landing[0]), Math.min(anchor[1], landing[1]),
                Math.max(anchor[0], landing[0]), Math.max(anchor[1], landing[1])).grown(halfWidth);
        Rect bounds = null;
        for (int z = line.minZ(); z <= line.maxZ(); z++) {
            for (int x = line.minX(); x <= line.maxX(); x++) {
                double along = alongLine(anchor, landing, x, z);
                double lineX = anchor[0] + (landing[0] - anchor[0]) * along;
                double lineZ = anchor[1] + (landing[1] - anchor[1]) * along;
                int fromFloor = piece.floorDistanceSquared(x, z);
                if (Math.hypot(x - lineX, z - lineZ) > halfWidth || fromFloor <= StructureShape.SKIRT_SQUARED || fromFloor > reach * reach) {
                    continue;
                }
                NaturalHeights.Column column = ground.at(x, z);
                if (!column.isWet()) {
                    continue;
                }
                if (column.waterDepth() > settings.shoreJoinDepth() || inAnyBox(otherBoxes, x, z)) {
                    return null;
                }
                int top = (int) Math.floor(piece.level() + (landingHeight - piece.level()) * along + 0.5);
                // Never under its own water, so the strip is dry on top.
                tops.put(key(x, z), Math.max(top, column.surface()));
                Rect here = new Rect(x, z, x, z);
                bounds = bounds == null ? here : bounds.around(here);
            }
        }
        return bounds == null ? null : new ShoreJoin(tops, bounds);
    }

    /**
     * The dry column nearest to the ground floor. Of several equally near, the one nearest to the middle of the floor,
     * so a strip to a straight shore leaves from the middle of a wall and not from a corner; then the smallest z and x.
     */
    private static int @Nullable [] nearestDryColumn(PieceShape piece, Rect search, int reach, NaturalGround ground) {
        Rect floor = Rect.around(piece.groundFloor());
        int[] nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        long nearestOffCentre = Long.MAX_VALUE;
        for (int z = search.minZ(); z <= search.maxZ(); z++) {
            for (int x = search.minX(); x <= search.maxX(); x++) {
                int distance = piece.floorDistanceSquared(x, z);
                if (distance == 0 || distance > reach * reach || distance > nearestDistance || ground.at(x, z).isWet()) {
                    continue;
                }
                // Measured in half blocks, so the middle of an even side needs no rounding.
                long offX = 2L * x - floor.minX() - floor.maxX();
                long offZ = 2L * z - floor.minZ() - floor.maxZ();
                long offCentre = offX * offX + offZ * offZ;
                if (distance < nearestDistance || offCentre < nearestOffCentre) {
                    nearest = new int[]{x, z};
                    nearestDistance = distance;
                    nearestOffCentre = offCentre;
                }
            }
        }
        return nearest;
    }

    private static int[] nearestFloorColumn(PieceShape piece, int[] landing) {
        int[] nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (Rect rectangle : piece.groundFloor()) {
            int x = Math.clamp(landing[0], rectangle.minX(), rectangle.maxX());
            int z = Math.clamp(landing[1], rectangle.minZ(), rectangle.maxZ());
            int distance = (x - landing[0]) * (x - landing[0]) + (z - landing[1]) * (z - landing[1]);
            boolean first = nearest == null || distance < nearestDistance
                    || (distance == nearestDistance && (z < nearest[1] || (z == nearest[1] && x < nearest[0])));
            if (first) {
                nearest = new int[]{x, z};
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    /** Where along the line from anchor (0) to landing (1) the point nearest to a column lies. */
    private static double alongLine(int[] anchor, int[] landing, int x, int z) {
        double lineX = landing[0] - anchor[0];
        double lineZ = landing[1] - anchor[1];
        double length = lineX * lineX + lineZ * lineZ;
        if (length == 0.0) {
            return 0.0;
        }
        return Math.clamp(((x - anchor[0]) * lineX + (z - anchor[1]) * lineZ) / length, 0.0, 1.0);
    }

    private static boolean inAnyBox(List<Box> boxes, int x, int z) {
        for (Box box : boxes) {
            if (box.covers(x, z)) {
                return true;
            }
        }
        return false;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | (z & 0xFFFFFFFFL);
    }
}
