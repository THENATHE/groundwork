package com.thenathe.groundwork.terrain;

/**
 * A base in the water is made as whole columns from the natural bed to the building's level. An underwater canyon or
 * cave carved afterwards can run through a column or under it, and the base would then hang in the water over the
 * trench. The foundations pass closes such a column again, down to the ground the carver left.
 */
public final class CarvedBase {
    /** Returned for a column with no water to close. */
    public static final int NOTHING = Integer.MAX_VALUE;

    private CarvedBase() {
    }

    /** One block of a base column as the foundations pass finds it. */
    public enum Block {
        GROUND,
        WATER,
        /** Lava: never replaced, and nothing is filled past it. */
        LAVA,
        AIR
    }

    /** The blocks of one column by height. */
    public interface Column {
        Block at(int y);
    }

    /**
     * The lowest block of water to replace in a base column, or {@link #NOTHING}. Every block of water from the level
     * down to it becomes ground. The column is followed past the natural bed for as long as it is water, so the base
     * ends on whatever the carver left under it.
     *
     * @param level        the top of the base
     * @param naturalFloor the bed before anything was carved
     * @param minY         the lowest block of the world
     */
    public static int lowestWater(Column column, int level, int naturalFloor, int minY) {
        int lowest = NOTHING;
        for (int y = level; y >= minY; y--) {
            Block block = column.at(y);
            if (block == Block.WATER) {
                lowest = y;
            } else if (block == Block.LAVA || y <= naturalFloor) {
                break;
            }
        }
        return lowest;
    }
}
