package com.thenathe.groundwork.terrain;

import org.jspecify.annotations.Nullable;

/**
 * The shaping of one chunk: what {@link TerrainShape} wants in each of its 256 columns, ready to be laid over the
 * terrain's density while the chunk is filled.
 */
public final class TerrainPlan {
    /**
     * Added to the density where a block must be ground, and taken from it where it must be open. The terrain's own
     * density stays well inside one block of zero, so this settles a block whatever the noise says.
     */
    private static final float SETTLED = 64.0F;

    private final int chunkMinX;
    private final int chunkMinZ;
    private final @Nullable ColumnShape[] columns = new ColumnShape[256];
    private int lowestY = Integer.MAX_VALUE;
    private int highestY = Integer.MIN_VALUE;
    private boolean anyGameSupport;

    private TerrainPlan(int chunkMinX, int chunkMinZ) {
        this.chunkMinX = chunkMinX;
        this.chunkMinZ = chunkMinZ;
    }

    /** @param shape the target surface, already narrowed to what is near the chunk */
    public static TerrainPlan of(int chunkMinX, int chunkMinZ, TerrainShape shape) {
        TerrainPlan plan = new TerrainPlan(chunkMinX, chunkMinZ);
        if (shape.isEmpty()) {
            return plan;
        }
        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localX = 0; localX < 16; localX++) {
                ColumnShape column = shape.column(chunkMinX + localX, chunkMinZ + localZ);
                if (column.changesBlocks()) {
                    plan.lowestY = Math.min(plan.lowestY, column.lowestChange());
                    plan.highestY = Math.max(plan.highestY, column.highestChange());
                } else if (!column.gameSupport()) {
                    continue;
                }
                plan.anyGameSupport |= column.gameSupport();
                plan.columns[localX + localZ * 16] = column;
            }
        }
        return plan;
    }

    public int chunkMinX() {
        return this.chunkMinX;
    }

    public int chunkMinZ() {
        return this.chunkMinZ;
    }

    public int lowestAffectedY() {
        return this.lowestY;
    }

    public int highestAffectedY() {
        return this.highestY;
    }

    /** True when the plan changes any block of the column. */
    public boolean touches(int localX, int localZ) {
        ColumnShape column = this.columns[localX + localZ * 16];
        return column != null && column.changesBlocks();
    }

    /** True for a footing or shore join column, where new ground takes the place of natural water. */
    public boolean replacesWater(int localX, int localZ) {
        ColumnShape column = this.columns[localX + localZ * 16];
        return column != null && column.replacesWater();
    }

    /** The top block a cut leaves in a column, or {@link ColumnShape#NOTHING} where the plan cuts nothing. */
    public int cutTop(int localX, int localZ) {
        ColumnShape column = this.columns[localX + localZ * 16];
        return column != null && column.cut() ? column.top() : ColumnShape.NOTHING;
    }

    public boolean keepsAnyGameSupport() {
        return this.anyGameSupport;
    }

    /** True where the game's own supporting ground under a village building is kept. */
    public boolean keepsGameSupport(int localX, int localZ) {
        ColumnShape column = this.columns[localX + localZ * 16];
        return column != null && column.gameSupport();
    }

    /** The beard's value for one block of a touched column: settled where the plan wants ground or space. */
    public float apply(int localX, int y, int localZ, float value) {
        ColumnShape column = this.columns[localX + localZ * 16];
        if (column == null) {
            return value;
        }
        if (column.solidAt(y)) {
            return SETTLED;
        }
        if (column.clearAt(y)) {
            return -SETTLED;
        }
        return value;
    }
}
