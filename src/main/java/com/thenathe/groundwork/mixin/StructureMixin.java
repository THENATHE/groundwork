package com.thenathe.groundwork.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.groundwork.layout.VillageLayout;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Structure.class)
public abstract class StructureMixin {
    /** Spreads a new village's buildings apart and lays its paths, before the start is stored or referenced. */
    @ModifyExpressionValue(
            method = "generate",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/pieces/StructurePiecesBuilder;build()Lnet/minecraft/world/level/levelgen/structure/pieces/PiecesContainer;")
    )
    private @Nullable PiecesContainer groundwork$layOutVillage(@Nullable PiecesContainer pieces,
                                                     @Local(argsOnly = true) Holder<Structure> selected,
                                                     @Local(argsOnly = true) ChunkGenerator chunkGenerator,
                                                     @Local(argsOnly = true) RandomState randomState,
                                                     @Local(argsOnly = true) StructureTemplateManager structureTemplateManager,
                                                     @Local(argsOnly = true) ChunkPos sourceChunkPos,
                                                     @Local(argsOnly = true) LevelHeightAccessor heightAccessor) {
        return VillageLayout.apply(pieces, selected, chunkGenerator, randomState, structureTemplateManager,
                heightAccessor, sourceChunkPos);
    }
}
