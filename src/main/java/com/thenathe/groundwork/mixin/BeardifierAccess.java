package com.thenathe.groundwork.mixin;

import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Beardifier.class)
public interface BeardifierAccess {
    @Accessor("pieces")
    List<Beardifier.Rigid> groundwork$pieces();

    @Accessor("junctions")
    List<JigsawJunction> groundwork$junctions();

    @Accessor("affectedBox")
    @Nullable BoundingBox groundwork$affectedBox();
}
