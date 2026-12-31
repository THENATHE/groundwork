package com.thenathe.groundwork.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.groundwork.terrain.GroundworkBeardifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {
    private static final String COMPUTE_SUBSTANCE =
            "Lnet/minecraft/world/level/levelgen/Aquifer;computeSubstance(IIID)Lnet/minecraft/world/level/block/state/BlockState;";

    /** The height of each column, found before it is filled; it must see the same blocks the fill does. */
    @WrapOperation(method = "findColumnMaxY", at = @At(value = "INVOKE", target = COMPUTE_SUBSTANCE))
    private static @Nullable BlockState groundwork$keepFluidsWhenMeasuring(Aquifer aquifer, int blockX, int blockY, int blockZ, double density,
                                                                           Operation<BlockState> original) {
        return groundwork$keepFluids(aquifer, blockX, blockY, blockZ, density, original);
    }

    @WrapOperation(method = "prepareColumn", at = @At(value = "INVOKE", target = COMPUTE_SUBSTANCE))
    private @Nullable BlockState groundwork$keepFluidsWhenFilling(Aquifer aquifer, int blockX, int blockY, int blockZ, double density,
                                                                  Operation<BlockState> original) {
        return groundwork$keepFluids(aquifer, blockX, blockY, blockZ, density, original);
    }

    /**
     * Target air, never water: where the plan turned a block solid that the terrain would have filled with water or
     * lava, the fluid stays; where a cut would open a block to water, the ground stays. The exception is a footing
     * or shore join column, where the ground takes the place of water, though never of lava. Only blocks the plan
     * touched are checked again, and only while a chunk Groundwork shapes is being filled on this thread.
     */
    @Unique
    private static @Nullable BlockState groundwork$keepFluids(Aquifer aquifer, int blockX, int blockY, int blockZ, double density,
                                                              Operation<BlockState> original) {
        BlockState shaped = original.call(aquifer, blockX, blockY, blockZ, density);
        GroundworkBeardifier groundwork = GroundworkBeardifier.filling();
        if (groundwork == null) {
            return shaped;
        }
        float delta = groundwork.planDelta(blockX, blockY, blockZ);
        if (delta == 0.0F) {
            return shaped;
        }
        BlockState natural = original.call(aquifer, blockX, blockY, blockZ, density - delta);
        boolean naturalFluid = natural != null && !natural.getFluidState().isEmpty();
        boolean shapedFluid = shaped != null && !shaped.getFluidState().isEmpty();
        boolean footing = shaped == null && naturalFluid && natural.getFluidState().is(FluidTags.WATER) && groundwork.replacesWater(blockX, blockZ);
        if (!footing && ((shaped == null && naturalFluid) || (shapedFluid && natural == null))) {
            // The second call above already left the aquifer's update flag matching the natural result.
            return natural;
        }
        // Ask once more so the aquifer's update flag matches the block that is actually placed.
        return original.call(aquifer, blockX, blockY, blockZ, density);
    }
}
