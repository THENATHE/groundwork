package com.thenathe.groundwork.mixin;

import com.thenathe.groundwork.entrance.EntrancePlanner;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkGenerator.class)
public abstract class EntranceStartsMixin {
    /** Once a chunk's structure starts exist, the underground ones among them get their surface entrance. */
    @Inject(method = "createStructuresForSets", at = @At("RETURN"))
    private void groundwork$addEntrances(List<Holder<StructureSet>> structureSetsInChunk, HolderGetter.Provider registryAccess,
                                         ChunkGeneratorStructureState state, StructureManager structureManager, ChunkAccess centerChunk,
                                         StructureTemplateManager structureTemplateManager, ResourceKey<Level> level,
                                         CallbackInfoReturnable<ChunkAccess> cir) {
        EntrancePlanner.Context context = new EntrancePlanner.Context(structureManager.registryAccess(), (ChunkGenerator) (Object) this, state,
                structureTemplateManager, centerChunk.getHeightAccessorForGeneration(), level);
        EntrancePlanner.addEntrances(centerChunk, structureManager, context, level);
    }
}
