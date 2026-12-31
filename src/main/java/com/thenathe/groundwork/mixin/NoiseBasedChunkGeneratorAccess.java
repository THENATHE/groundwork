package com.thenathe.groundwork.mixin;

import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NoiseBasedChunkGenerator.class)
public interface NoiseBasedChunkGeneratorAccess {
    @Accessor("settings")
    Holder<NoiseGeneratorSettings> groundwork$settings();

    @Accessor("globalFluidPicker")
    Supplier<Aquifer.FluidPicker> groundwork$globalFluidPicker();
}
