package com.thenathe.groundwork.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.grounding.CensusStore;
import com.thenathe.groundwork.grounding.GroundCensus;
import com.thenathe.groundwork.terrain.GroundworkBeardifier;
import com.thenathe.groundwork.terrain.TerrainShaper;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.context.ContextKey;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks into the generator's terrain step. Since 26.4 the noise, the surface materials and the carvers are applied in
 * one pass over each column, so the chunk's beard goes in with its sampler fields and the fluid rule lives in
 * {@link NoiseChunkMixin}.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin {
    private static final String BUILD_TERRAIN = "buildTerrain(Lnet/minecraft/world/level/chunk/ChunkAccess;"
            + "Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;"
            + "Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;"
            + "Lnet/minecraft/world/level/levelgen/NoiseSettings;)Lnet/minecraft/world/level/chunk/ChunkAccess;";

    /** Swaps the chunk's beard for one that also carries Groundwork's slopes. Height queries never pass through here. */
    @WrapOperation(
            method = BUILD_TERRAIN,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseBasedChunkGenerator;chunkSamplerFields(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;)Lnet/minecraft/util/context/ContextMap;")
    )
    private ContextMap groundwork$shapeAroundStructures(ChunkAccess chunk, Blender blender, StructureManager structureManager, DensityVolume volume,
                                                        Operation<ContextMap> original, @Local(argsOnly = true) RandomState randomState) {
        ContextMap fields = original.call(chunk, blender, structureManager, volume);
        Beardifier vanilla = fields.get(Beardifier.CONTEXT_KEY);
        if (vanilla == null) {
            return fields;
        }
        Beardifier shaped = TerrainShaper.shape(vanilla, (NoiseBasedChunkGenerator) (Object) this, chunk, structureManager, randomState);
        if (!(shaped instanceof GroundworkBeardifier groundwork)) {
            return fields;
        }
        groundwork.beginFilling();
        // Every other field (the blender's, or another mod's) is kept as vanilla set it.
        Map<ContextKey<?>, Object> params = new Reference2ObjectOpenHashMap<>(((ContextMapAccess) (Object) fields).groundwork$params());
        params.put(Beardifier.CONTEXT_KEY, groundwork);
        return ContextMapAccess.groundwork$create(params);
    }

    @WrapMethod(method = BUILD_TERRAIN)
    private ChunkAccess groundwork$finishFilling(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structureManager,
                                                 @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes,
                                                 NoiseSettings noiseSettings, Operation<ChunkAccess> original) {
        try {
            return original.call(chunk, blender, randomState, structureManager, carverBiomeRegion, possibleBiomes, noiseSettings);
        } finally {
            GroundworkBeardifier.endFilling();
        }
    }

    /**
     * Takes the census of the chunk's ground right after its terrain is built, before structures and plants exist.
     * Foundations fill with the local ground too, so it is taken when either pass is on. The carvers have run by now
     * (they used to come after the surface), so a probe can land in a cave mouth.
     */
    @Inject(method = BUILD_TERRAIN, at = @At("RETURN"))
    private void groundwork$takeCensus(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structureManager,
                                          @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes,
                                          NoiseSettings noiseSettings, CallbackInfoReturnable<ChunkAccess> cir) {
        GroundworkSettings settings = Groundwork.settings();
        if (settings.grounding().enabled() || settings.foundations().enabled()) {
            try {
                long began = GenerationTimer.now();
                CensusStore.keep(chunk, GroundCensus.take(chunk));
                GenerationTimer.Part.CENSUS.addSince(began);
            } catch (RuntimeException e) {
                Groundwork.warnOnce("census", "Groundwork could not take the ground census of chunk " + chunk.getPos(), e);
            }
        }
    }
}
