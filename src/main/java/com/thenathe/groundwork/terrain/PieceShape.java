package com.thenathe.groundwork.terrain;

import java.util.List;

/**
 * What the shaping needs to know about one rigid piece of a structure start, taken from the stored piece and its
 * template.
 *
 * @param index           the piece's place in the structure's piece list
 * @param groundFloor     the columns that stand on the ground, as rectangles that cover each column once
 * @param occupiedColumns how many columns of the template have any solid block
 * @param level           the y of the top terrain block the piece wants under its ground floor
 * @param wantsGround     true for a piece the ground is levelled for; false for ornaments, loose debris and pieces
 *                        without a template
 * @param builtForWater   a hull, a raft or a pier: it keeps the water it lies in
 * @param wideBase        a wide solid base, which gets the wide fade
 */
public record PieceShape(int index, Box box, List<Rect> groundFloor, int occupiedColumns, int level,
                         boolean wantsGround, boolean builtForWater, boolean wideBase) {
    public PieceShape {
        groundFloor = List.copyOf(groundFloor);
    }

    public long groundFloorColumns() {
        long columns = 0;
        for (Rect rectangle : this.groundFloor) {
            columns += rectangle.columns();
        }
        return columns;
    }

    /** Squared distance from a column to the nearest ground-floor column. */
    public int floorDistanceSquared(int x, int z) {
        int nearest = Integer.MAX_VALUE;
        for (Rect rectangle : this.groundFloor) {
            nearest = Math.min(nearest, rectangle.distanceSquared(x, z));
        }
        return nearest;
    }
}
