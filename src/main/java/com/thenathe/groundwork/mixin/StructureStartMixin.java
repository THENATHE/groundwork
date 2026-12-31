package com.thenathe.groundwork.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thenathe.groundwork.placement.PlacementWindow;
import com.thenathe.groundwork.placement.StructureFinisher;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(StructureStart.class)
public abstract class StructureStartMixin {
    /** Records what the structure writes into this chunk, then fills gaps under it and grounds its soil. */
    @WrapMethod(method = "placeInChunk")
    private void groundwork$finishPlacement(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, Operation<Void> original) {
        if (!(level instanceof WorldGenRegion region)) {
            original.call(level, structureManager, generator, random, chunkBox, chunkPos);
            return;
        }
        PlacementWindow window = PlacementWindow.open(chunkPos);
        try {
            original.call(level, structureManager, generator, random, chunkBox, chunkPos);
        } finally {
            window.close();
        }
        StructureFinisher.finish(region, (StructureStart) (Object) this, chunkPos, window);
    }
}
