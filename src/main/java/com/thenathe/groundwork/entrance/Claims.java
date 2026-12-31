package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.terrain.Rect;

/**
 * Keeps the buildings of two entrances from standing in each other.
 *
 * <p>An entrance is decided when its structure starts, long before a neighbouring structure exists, so it cannot
 * ask where the neighbour's entrance stands. What it can ask, from the seed alone, is where other structures that
 * get entrances could start. Between two such starts the ground is shared out along the line that joins them: each
 * keeps its building on its own side of the halfway point, back from it by half the distance the two buildings
 * need between their centres. Both starts work that out alike, so their buildings come to stand apart without
 * either knowing of the other's choice.
 */
public final class Claims {
    /** Blocks between two buildings' walls: the clearing around each and room to walk between them. */
    static final int BETWEEN = 5;

    private Claims() {
    }

    /**
     * A chunk where another structure with an entrance could start.
     *
     * @param x     the middle of its start chunk
     * @param apart how far the two buildings' centres are kept apart, see {@link #apart}
     */
    public record Rival(int x, int z, int apart) {
    }

    /**
     * How far apart the centres of two square buildings with sides this long are kept along the line between their
     * structures. The line may run diagonally, where the corners of the buildings come nearest.
     */
    public static int apart(int side, int otherSide) {
        return (int) Math.ceil(Math.sqrt(2.0) * ((side + otherSide) / 2.0 + BETWEEN));
    }

    /** Whether a building stands on its own structure's share of the ground between that and a rival. */
    public static boolean keepsTo(int ownX, int ownZ, Rival rival, Rect building) {
        double alongX = rival.x() - ownX;
        double alongZ = rival.z() - ownZ;
        double length = Math.hypot(alongX, alongZ);
        if (length == 0.0) {
            return false;
        }
        double centreX = (building.minX() + building.maxX()) / 2.0;
        double centreZ = (building.minZ() + building.maxZ()) / 2.0;
        double pastHalfway = ((centreX - (ownX + rival.x()) / 2.0) * alongX + (centreZ - (ownZ + rival.z()) / 2.0) * alongZ) / length;
        return pastHalfway <= -rival.apart() / 2.0;
    }

    /** Rivals further from the own start than this cannot claim a building's spot. */
    public static int reach(int ownX, int ownZ, Rect building, int largestApart) {
        double centreX = (building.minX() + building.maxX()) / 2.0;
        double centreZ = (building.minZ() + building.maxZ()) / 2.0;
        return (int) Math.ceil(2.0 * Math.hypot(centreX - ownX, centreZ - ownZ)) + largestApart;
    }
}
