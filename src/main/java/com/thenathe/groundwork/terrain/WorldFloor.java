package com.thenathe.groundwork.terrain;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Whether a world's terrain goes all the way down to the bottom of the world.
 *
 * <p>Ground that Groundwork raises or lowers has to meet ground that is already there. In a world of islands
 * hanging over nothing (the End, a floating-islands world, a sky dimension) there is no such ground: past the rim
 * of an island a slope would have to be built down into the void. What these worlds have in common, whatever their
 * blocks, sea level or name, is that their lowest layer is empty. So the generator is asked for a handful of
 * columns far apart, and the world counts as bottomless when most of them are not solid in their lowest block. A
 * fluid there is no floor either: a floating-islands world can be given a sea, and its islands still hang.
 *
 * <p>The columns are the same for every caller, so every chunk of a world gets the same answer, and it is worked
 * out once per world.
 */
public final class WorldFloor {
    /** Columns are read on a square lattice this many to a side, centred on the world's origin. */
    private static final int COLUMNS_PER_SIDE = 3;
    public static final int COLUMNS = COLUMNS_PER_SIDE * COLUMNS_PER_SIDE;
    /** Blocks between the columns: far enough apart that no single island, lake or cave system holds two of them. */
    private static final int SPACING = 1024;

    private static final Map<RandomState, Boolean> BOTTOMLESS = Collections.synchronizedMap(new WeakHashMap<>());

    private WorldFloor() {
    }

    public static boolean isMissing(NoiseBasedChunkGenerator generator, RandomState randomState, LevelHeightAccessor heights) {
        Boolean known = BOTTOMLESS.get(randomState);
        if (known == null) {
            // Two threads may both work this out; they come to the same answer.
            known = 2 * columnsWithAFloor(generator, randomState, heights) < COLUMNS;
            BOTTOMLESS.put(randomState, known);
        }
        return known;
    }

    /** Of the {@link #COLUMNS} columns read, how many are solid in the world's lowest layer. */
    public static int columnsWithAFloor(NoiseBasedChunkGenerator generator, RandomState randomState, LevelHeightAccessor heights) {
        int floored = 0;
        int firstStep = -(COLUMNS_PER_SIDE / 2);
        for (int stepZ = firstStep; stepZ < firstStep + COLUMNS_PER_SIDE; stepZ++) {
            for (int stepX = firstStep; stepX < firstStep + COLUMNS_PER_SIDE; stepX++) {
                NoiseColumn column = generator.getBaseColumn(stepX * SPACING, stepZ * SPACING, heights, randomState);
                if (column.sizeY() > 0 && column.isSolid(column.minBlockY())) {
                    floored++;
                }
            }
        }
        return floored;
    }

    public static void clearCache() {
        BOTTOMLESS.clear();
    }
}
