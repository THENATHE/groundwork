package com.thenathe.groundwork.mixin;

import com.thenathe.groundwork.placement.PlacementWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ProtoChunk.class)
public abstract class ProtoChunkMixin {
    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void groundwork$recordStructureWrite(BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> cir) {
        PlacementWindow.record(((ProtoChunk) (Object) this).getPos(), pos, state);
    }
}
