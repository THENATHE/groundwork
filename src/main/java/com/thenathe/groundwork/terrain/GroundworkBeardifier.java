package com.thenathe.groundwork.terrain;

import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.jspecify.annotations.Nullable;

/**
 * Vanilla's structure beard with Groundwork's plan layered on top.
 *
 * <p>The vanilla part is computed by the superclass exactly as usual (including any optimised version another mod
 * installs), minus the pieces of the structures Groundwork shapes. The plan is then applied block by block inside
 * this chunk's columns only.
 */
public final class GroundworkBeardifier extends Beardifier {
    /**
     * The beard of the chunk whose terrain this thread is filling right now. Terrain filling asks it which blocks
     * the plan changed, so water can be kept exactly where it would have been.
     */
    private static final ThreadLocal<GroundworkBeardifier> FILLING = new ThreadLocal<>();

    private final TerrainPlan plan;
    /**
     * Vanilla's beard for village buildings. Only the ground it raises under their floors is used, and only in the
     * columns where the plan keeps it: natural water under a pad, where Groundwork may make no ground of its own.
     */
    private final @Nullable Beardifier support;

    public GroundworkBeardifier(List<Rigid> pieces, List<JigsawJunction> junctions, @Nullable BoundingBox affectedBox, TerrainPlan plan,
                                @Nullable Beardifier support) {
        super(pieces, junctions, affectedBox);
        this.plan = plan;
        this.support = support;
    }

    /** The vanilla beard value with the village buildings' supporting ground added where the plan keeps it. */
    private float withSupport(float value, int blockX, int blockY, int blockZ) {
        int localX = blockX - this.plan.chunkMinX();
        int localZ = blockZ - this.plan.chunkMinZ();
        if (this.support == null || localX < 0 || localX > 15 || localZ < 0 || localZ > 15 || !this.plan.keepsGameSupport(localX, localZ)) {
            return value;
        }
        // The vanilla beard ignores its sampler context.
        return value + Math.max(0.0F, this.support.sampleValue(null, blockX, blockY, blockZ));
    }

    public static @Nullable GroundworkBeardifier filling() {
        return FILLING.get();
    }

    public void beginFilling() {
        FILLING.set(this);
    }

    public static void endFilling() {
        FILLING.remove();
    }

    /** True for a footing or shore join column of this chunk, where new ground takes the place of natural water. */
    public boolean replacesWater(int blockX, int blockZ) {
        int localX = blockX - this.plan.chunkMinX();
        int localZ = blockZ - this.plan.chunkMinZ();
        return localX >= 0 && localX <= 15 && localZ >= 0 && localZ <= 15 && this.plan.replacesWater(localX, localZ);
    }

    /** The top block the plan's cut leaves in a column of this chunk, or {@link ColumnShape#NOTHING}. */
    public int cutTop(int blockX, int blockZ) {
        int localX = blockX - this.plan.chunkMinX();
        int localZ = blockZ - this.plan.chunkMinZ();
        return localX >= 0 && localX <= 15 && localZ >= 0 && localZ <= 15 ? this.plan.cutTop(localX, localZ) : ColumnShape.NOTHING;
    }

    /** How much the plan changed the density at one block; 0 where it changed nothing. */
    public float planDelta(int blockX, int blockY, int blockZ) {
        int localX = blockX - this.plan.chunkMinX();
        int localZ = blockZ - this.plan.chunkMinZ();
        if (localX < 0 || localX > 15 || localZ < 0 || localZ > 15
                || blockY < this.plan.lowestAffectedY() || blockY > this.plan.highestAffectedY()
                || !this.plan.touches(localX, localZ)) {
            return 0.0F;
        }
        // The vanilla beard ignores its sampler context, so none is needed to read it back.
        float vanilla = this.withSupport(super.sampleValue(null, blockX, blockY, blockZ), blockX, blockY, blockZ);
        return this.plan.apply(localX, blockY, localZ, vanilla) - vanilla;
    }

    @Override
    public void sampleVolume(SamplerContext context, DensityBuffer outputBuffer, DensityVolume volume) {
        super.sampleVolume(context, outputBuffer, volume);
        if (this.support != null && this.plan.keepsAnyGameSupport()) {
            for (int indexZ = 0; indexZ < volume.sizeZ(); indexZ++) {
                for (int indexX = 0; indexX < volume.sizeX(); indexX++) {
                    for (int indexY = 0; indexY < volume.sizeY(); indexY++) {
                        int index = volume.indexUnchecked(indexX, indexY, indexZ);
                        outputBuffer.set(index, this.withSupport(outputBuffer.get(index), volume.blockX(indexX), volume.blockY(indexY), volume.blockZ(indexZ)));
                    }
                }
            }
        }
        int lowY = this.plan.lowestAffectedY();
        int highY = this.plan.highestAffectedY();
        if (volume.maxBlockY() < lowY || volume.minBlockY() > highY) {
            return;
        }
        int firstY = Math.max(0, Math.floorDiv(lowY - volume.minBlockY() + volume.stepBlockY() - 1, volume.stepBlockY()));
        int lastY = Math.min(volume.sizeY() - 1, Math.floorDiv(highY - volume.minBlockY(), volume.stepBlockY()));
        for (int indexZ = 0; indexZ < volume.sizeZ(); indexZ++) {
            int localZ = volume.blockZ(indexZ) - this.plan.chunkMinZ();
            if (localZ < 0 || localZ > 15) {
                continue;
            }
            for (int indexX = 0; indexX < volume.sizeX(); indexX++) {
                int localX = volume.blockX(indexX) - this.plan.chunkMinX();
                if (localX < 0 || localX > 15 || !this.plan.touches(localX, localZ)) {
                    continue;
                }
                for (int indexY = firstY; indexY <= lastY; indexY++) {
                    int index = volume.indexUnchecked(indexX, indexY, indexZ);
                    outputBuffer.set(index, this.plan.apply(localX, volume.blockY(indexY), localZ, outputBuffer.get(index)));
                }
            }
        }
    }

    @Override
    public float sampleValue(SamplerContext context, int blockX, int blockY, int blockZ) {
        float value = this.withSupport(super.sampleValue(context, blockX, blockY, blockZ), blockX, blockY, blockZ);
        int localX = blockX - this.plan.chunkMinX();
        int localZ = blockZ - this.plan.chunkMinZ();
        if (localX < 0 || localX > 15 || localZ < 0 || localZ > 15
                || blockY < this.plan.lowestAffectedY() || blockY > this.plan.highestAffectedY()
                || !this.plan.touches(localX, localZ)) {
            return value;
        }
        return this.plan.apply(localX, blockY, localZ, value);
    }
}
