package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.mixin.NoiseBasedChunkGeneratorAccess;
import com.thenathe.groundwork.terrain.NaturalHeights;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;

/**
 * The generator's own rough surface level, the one it uses to decide where the surface is before it builds a chunk.
 *
 * <p>It leaves out caves and the fine detail of the terrain and costs a small fraction of an exact column, which
 * makes it right for comparing hundreds of spots. The game works it out on a 16-block grid, in steps of 8 rows, and
 * draws straight lines between; the same is done here, one reading per grid point. It depends on the seed and the
 * column only. A generator without it is read exactly.
 */
final class RoughSurface {
    private static final int GRID = 16;
    /** The level is found a few rows inside the ground and rounded down to its step; on average the top block lies this far above. */
    private static final int BELOW_THE_SURFACE = 6;

    private RoughSurface() {
    }

    /** The returned reader keeps what it has read and belongs to one decision on one thread. */
    static SiteChooser.RoughGround of(EntrancePlanner.Context context, NaturalHeights exact) {
        if (!(context.generator() instanceof NoiseBasedChunkGenerator generator)) {
            return (x, z) -> exact.at(x, z).floor();
        }
        DensityFunction surfaceLevel = ((NoiseBasedChunkGeneratorAccess) (Object) generator).groundwork$settings().value().noiseRouter().chunkSurfaceLevel();
        RandomState randomState = context.state().randomState();
        Long2DoubleOpenHashMap corners = new Long2DoubleOpenHashMap();
        corners.defaultReturnValue(Double.NaN);
        return (x, z) -> {
            int cornerX = Math.floorDiv(x, GRID);
            int cornerZ = Math.floorDiv(z, GRID);
            double alongX = (x - cornerX * GRID) / (double) GRID;
            double alongZ = (z - cornerZ * GRID) / (double) GRID;
            double north = lerp(alongX, corner(corners, randomState, surfaceLevel, cornerX, cornerZ),
                    corner(corners, randomState, surfaceLevel, cornerX + 1, cornerZ));
            double south = lerp(alongX, corner(corners, randomState, surfaceLevel, cornerX, cornerZ + 1),
                    corner(corners, randomState, surfaceLevel, cornerX + 1, cornerZ + 1));
            return (int) Math.floor(lerp(alongZ, north, south)) + BELOW_THE_SURFACE;
        };
    }

    private static double corner(Long2DoubleOpenHashMap corners, RandomState randomState, DensityFunction surfaceLevel, int cornerX, int cornerZ) {
        long key = (long) cornerX << 32 | (cornerZ & 0xFFFFFFFFL);
        double level = corners.get(key);
        if (Double.isNaN(level)) {
            level = randomState.sampleBlockValueUncached(surfaceLevel, cornerX * GRID, 0, cornerZ * GRID);
            corners.put(key, level);
        }
        return level;
    }

    private static double lerp(double along, double from, double to) {
        return from + (to - from) * along;
    }
}
