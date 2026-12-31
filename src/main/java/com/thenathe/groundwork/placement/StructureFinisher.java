package com.thenathe.groundwork.placement;

import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.grounding.LocalGround;
import com.thenathe.groundwork.grounding.SoilDresser;
import com.thenathe.groundwork.structure.StructureProfile;
import com.thenathe.groundwork.structure.StructureProfiles;
import com.thenathe.groundwork.terrain.Dimensions;
import com.thenathe.groundwork.terrain.NaturalHeights;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** Runs the after-placement passes (foundations, then grounding) for one structure in one chunk. */
public final class StructureFinisher {
    private StructureFinisher() {
    }

    // WorldGenRegion.getLevel is deprecated for block access; here it is only used to reach the generator and random state.
    @SuppressWarnings("deprecation")
    public static void finish(WorldGenRegion region, StructureStart start, ChunkPos chunkPos, PlacementWindow window) {
        if (window.isEmpty()) {
            return;
        }
        GroundworkSettings settings = Groundwork.settings();
        if (!settings.foundations().enabled() && !settings.grounding().enabled()) {
            return;
        }
        long began = GenerationTimer.now();
        try {
            ServerChunkCache chunkSource = region.getLevel().getChunkSource();
            if (!Dimensions.isShaped(chunkSource.randomState())) {
                return;
            }
            NaturalHeights heights = NaturalHeights.of(chunkSource.getGenerator(), chunkSource.randomState(),
                    region.getChunk(chunkPos.x(), chunkPos.z()).getHeightAccessorForGeneration());
            StructureProfile profile = StructureProfiles.get(start, settings, region.registryAccess(), heights);
            boolean foundations = profile.foundations();
            boolean grounding = profile.grounding() && !window.soilWrites().isEmpty();
            if (!foundations && !grounding) {
                return;
            }
            LocalGround ground = LocalGround.around(region, chunkPos, settings.grounding());
            if (foundations) {
                FoundationRepair.apply(region, start, profile, window, chunkPos, ground, heights, settings.foundations());
                FoundationRepair.mendBases(region, profile, window, chunkPos, ground, heights);
                if (profile.role() == StructureProfile.Role.LAND || profile.role() == StructureProfile.Role.VILLAGE) {
                    FoundationRepair.containWater(region, window, ground);
                }
            }
            if (grounding) {
                SoilDresser.dress(region, window, ground, heights, settings.grounding());
            }
        } catch (RuntimeException e) {
            Groundwork.warnOnce("placement", "Groundwork could not finish a structure in chunk " + chunkPos + "; it was left as placed", e);
        } finally {
            GenerationTimer.Part.FINISH.addSince(began);
        }
    }
}
