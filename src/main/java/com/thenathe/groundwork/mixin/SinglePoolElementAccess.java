package com.thenathe.groundwork.mixin;

import com.mojang.datafixers.util.Either;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SinglePoolElement.class)
public interface SinglePoolElementAccess {
    @Invoker("getTemplate")
    StructureTemplate groundwork$template(StructureTemplateManager manager);

    /** The template's name, or the template itself for an element made at run time. */
    @Accessor("template")
    Either<Identifier, StructureTemplate> groundwork$templateLocation();
}
