package com.thenathe.groundwork.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.structure.StructureProfiles;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {
    /**
     * Lets chunks next to a structure (within slope reach) know about it, so their terrain can slope towards it.
     * Only the reference check sees the wider box; the structure itself is unchanged.
     */
    @ModifyExpressionValue(
            method = "createReferences",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/StructureStart;getBoundingBox()Lnet/minecraft/world/level/levelgen/structure/BoundingBox;")
    )
    private BoundingBox groundwork$widenReference(BoundingBox box, @Local(argsOnly = true) WorldGenLevel level, @Local StructureStart start) {
        int margin = StructureProfiles.referenceMargin(start, Groundwork.settings(), level.registryAccess());
        return margin > 0 ? box.inflatedBy(margin, 0, margin) : box;
    }
}
