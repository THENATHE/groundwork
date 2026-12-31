package com.thenathe.groundwork.layout;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/** How the pieces of a village stand to each other seen from above: joined, touching, or with room between. */
final class VillageSpacing {
    /** A small part belongs to no building further from it than touching. */
    static final int NO_HOME = Integer.MAX_VALUE;

    private VillageSpacing() {
    }

    /**
     * The blocks of room between two boxes seen from above: 0 when they stand wall to wall, negative when they
     * overlap. Boxes that only meet at a corner have as much room as the wider of the two ways across.
     */
    static int gap(BoundingBox a, BoundingBox b) {
        int alongX = Math.max(a.minX() - b.maxX(), b.minX() - a.maxX()) - 1;
        int alongZ = Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ()) - 1;
        return Math.max(alongX, alongZ);
    }

    /**
     * True when the jigsaw attached one piece to the other. Each piece keeps a junction for every piece it was
     * attached to, at the position of that piece's connecting block. Only a junction with another rigid piece
     * counts: a door's junction with its road lies a block outside the wall, which is inside the neighbour's box
     * when two houses were generated wall to wall.
     */
    static boolean joined(PoolElementStructurePiece a, PoolElementStructurePiece b) {
        return hasJunctionIn(a, b.getBoundingBox()) || hasJunctionIn(b, a.getBoundingBox());
    }

    private static boolean hasJunctionIn(PoolElementStructurePiece piece, BoundingBox other) {
        for (JigsawJunction junction : piece.getJunctions()) {
            if (junction.getDestProjection() == StructureTemplatePool.Projection.RIGID && junction.getSourceX() >= other.minX() && junction.getSourceX() <= other.maxX()
                    && junction.getSourceZ() >= other.minZ() && junction.getSourceZ() <= other.maxZ()) {
                return true;
            }
        }
        return false;
    }

    /**
     * How well a building suits a small part as its home; the lowest rank wins and {@link #NO_HOME} is no home at
     * all. A part inside the building comes first, then one the jigsaw attached to it, then one standing beside it
     * at about its height. A part far above or below a building (a lamp on the cliff over a house) is not its own.
     */
    static int partRank(BoundingBox part, BoundingBox building, boolean joined) {
        if (gap(part, building) > 0) {
            return NO_HOME;
        }
        if (part.intersects(building)) {
            return 0;
        }
        int spaceBetween = Math.max(part.minY() - building.maxY(), building.minY() - part.maxY()) - 1;
        if (spaceBetween > 1) {
            return NO_HOME;
        }
        return joined ? 1 : 2;
    }
}
