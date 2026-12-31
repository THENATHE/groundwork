package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.terrain.OutlineNoise;
import com.thenathe.groundwork.terrain.Rect;

/**
 * The shape of the little island an entrance stands on in {@code island} mode, as pure geometry: how high the
 * ground is at each column around the building.
 *
 * <p>Around the building lies a strip of shore at the building's level, three to six blocks wide with an uneven
 * outline. From there the ground steps down to the water line, goes on gently under the water for a few blocks and
 * then drops steeply to the bed, so that deep water does not need a hill of fill.
 *
 * @param building the building's columns
 * @param ground   the row of the island's top block, one above the water's top row
 * @param seed     what the outline is drawn from
 */
public record Isle(Rect building, int ground, long seed) {
    private static final int LEAST_SHORE = 3;
    private static final int SHORE_SPREAD = 3;
    /** Past the shore: this many blocks at the water line, then one block down for every two out, this far down. */
    private static final double WATER_LINE = 1.5;
    private static final int GENTLE_DEPTH = 3;
    private static final double GENTLE_RUN = 2.0;
    /** Below that the bank falls two blocks for every one out. */
    private static final double STEEP_FALL = 2.0;

    /** No column further from the building than this is raised, however deep the water. */
    public static int reach(int depth) {
        return LEAST_SHORE + SHORE_SPREAD + (int) Math.ceil(WATER_LINE + GENTLE_DEPTH * GENTLE_RUN + Math.max(0, depth - GENTLE_DEPTH) / STEEP_FALL) + 1;
    }

    /** How far a column lies past the shore's edge; negative on the shore and under the building. */
    public double pastShore(int x, int z) {
        int dx = Math.max(0, Math.max(this.building.minX() - x, x - this.building.maxX()));
        int dz = Math.max(0, Math.max(this.building.minZ() - z, z - this.building.maxZ()));
        return Math.sqrt(dx * dx + dz * dz) - (LEAST_SHORE + SHORE_SPREAD * this.outline(x, z));
    }

    /** The row of the island's top block at a column. Where the bed is higher already, nothing is built. */
    public int top(int x, int z) {
        double past = this.pastShore(x, z);
        if (past <= 0.0) {
            return this.ground;
        }
        if (past <= WATER_LINE) {
            return this.ground - 1;
        }
        double gentle = (past - WATER_LINE) / GENTLE_RUN;
        if (gentle <= GENTLE_DEPTH) {
            return this.ground - 1 - (int) Math.ceil(gentle);
        }
        return this.ground - 1 - GENTLE_DEPTH - (int) Math.ceil((past - WATER_LINE - GENTLE_DEPTH * GENTLE_RUN) * STEEP_FALL);
    }

    /** How far the shore bulges at a column, 0 to 1: the same uneven outline the terrain pass gives made ground. */
    private double outline(int x, int z) {
        return new OutlineNoise(this.seed).at(x, z);
    }
}
