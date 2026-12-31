package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.config.GroundworkSettings;

/**
 * Tells a land building that strayed over natural water from a piece that was designed to stand in or on it. The
 * answer comes from the template and the natural columns only, so every chunk reaches the same one.
 *
 * <p>How deep the water is and how far the shore lies play no part. A village building in the water is moved ashore
 * by the layout where it can be; whatever land building is still in the water when the shaping sees it could not be
 * moved, and gets a base down to the bed.
 */
public final class WaterRule {
    public enum Standing {
        /** No natural water under its ground floor or the block around it. */
        DRY,
        /** A land building with part of its pad over natural water. */
        STRAYED,
        /** Designed for water. It keeps all of it and no ground is made for it. */
        MEANT_FOR_WATER
    }

    private WaterRule() {
    }

    public static Standing standing(PieceShape piece, NaturalGround ground) {
        // A hut on posts by the water was built for it. The same hut on dry land (a tent, a stall) is a building
        // like any other: left alone it would hang over a slope or stand buried in it.
        if (piece.builtForWater() || (standsOnPosts(piece) && waterUnderBox(piece, ground))) {
            return Standing.MEANT_FOR_WATER;
        }
        boolean anyWet = false;
        for (Rect rectangle : piece.groundFloor()) {
            for (int z = rectangle.minZ(); z <= rectangle.maxZ(); z++) {
                for (int x = rectangle.minX(); x <= rectangle.maxX(); x++) {
                    NaturalHeights.Column column = ground.at(x, z);
                    if (!column.isWet()) {
                        continue;
                    }
                    if (piece.level() < column.surface() - 1) {
                        // Its floor is under water.
                        return Standing.MEANT_FOR_WATER;
                    }
                    anyWet = true;
                }
            }
        }
        return anyWet || wetSkirt(piece, ground) ? Standing.STRAYED : Standing.DRY;
    }

    /**
     * Whether strayed buildings get ground in the water under their pads at all. {@code waterFootings} is the one
     * switch; {@code waterFootingDepth} is no longer read, because a footing goes down to the bed however deep.
     */
    public static boolean footingsAllowed(GroundworkSettings.Terrain settings) {
        return settings.waterFootings() == GroundworkSettings.WaterFootings.FOOTPRINT && settings.maxFillHeight() > 0;
    }

    /** A body carried by a few legs: fewer than half of the columns with any block stand on the ground. */
    private static boolean standsOnPosts(PieceShape piece) {
        return 2 * piece.groundFloorColumns() < piece.occupiedColumns();
    }

    private static boolean waterUnderBox(PieceShape piece, NaturalGround ground) {
        Rect around = piece.box().area().grown(1);
        for (int z = around.minZ(); z <= around.maxZ(); z++) {
            for (int x = around.minX(); x <= around.maxX(); x++) {
                if (ground.at(x, z).isWet()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean wetSkirt(PieceShape piece, NaturalGround ground) {
        Rect around = Rect.around(piece.groundFloor()).grown(1);
        for (int z = around.minZ(); z <= around.maxZ(); z++) {
            for (int x = around.minX(); x <= around.maxX(); x++) {
                int distance = piece.floorDistanceSquared(x, z);
                if (distance > 0 && distance <= StructureShape.SKIRT_SQUARED && ground.at(x, z).isWet()) {
                    return true;
                }
            }
        }
        return false;
    }
}
