package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.mixin.BeardifierAccess;
import com.thenathe.groundwork.structure.StructureProfile;
import com.thenathe.groundwork.structure.StructureProfiles;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

/** Builds a chunk's terrain plan while its terrain generates and swaps it into the chunk's beard. */
public final class TerrainShaper {
    private static final Identifier OUTLINE_RANDOM = Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "slopes");

    private TerrainShaper() {
    }

    /** The outline noise of a world, the same for every chunk and for the village layout. */
    public static OutlineNoise outlineNoise(RandomState randomState) {
        return new OutlineNoise(randomState.getOrCreateRandomFactory(OUTLINE_RANDOM).at(0, 0, 0).nextLong());
    }

    public static Beardifier shape(Beardifier vanilla, NoiseBasedChunkGenerator generator, ChunkAccess chunk,
                                   StructureManager structureManager, RandomState randomState) {
        GroundworkSettings settings = Groundwork.settings();
        if (!settings.terrain().enabled() || !Dimensions.isShaped(randomState)) {
            return vanilla;
        }
        ChunkPos chunkPos = chunk.getPos();
        List<StructureStart> starts = structureManager.startsForStructure(chunkPos.x(), chunkPos.z(), structure -> true);
        if (starts.isEmpty()) {
            return vanilla;
        }
        try {
            // Islands over the void have no ground around them for a slope to run out into.
            if (WorldFloor.isMissing(generator, randomState, chunk.getHeightAccessorForGeneration())) {
                return vanilla;
            }
            NaturalHeights heights = NaturalHeights.of(generator, randomState, chunk.getHeightAccessorForGeneration());
            Rect columns = new Rect(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), chunkPos.getMaxBlockX(), chunkPos.getMaxBlockZ());
            List<StructureProfile> shaped = new ArrayList<>();
            List<StructureShape> near = new ArrayList<>();
            for (StructureStart start : starts) {
                StructureProfile profile = StructureProfiles.get(start, settings, structureManager.registryAccess(), heights);
                if (profile.terrain()) {
                    shaped.add(profile);
                    if (profile.shape().reaches(columns)) {
                        near.add(profile.shape());
                    }
                }
            }
            if (shaped.isEmpty()) {
                return vanilla;
            }
            long began = GenerationTimer.now();
            TerrainShape shape = TerrainShape.of(near, heights, outlineNoise(randomState), heights.world()).near(columns);
            if (!shape.isEmpty()) {
                heights.expect(columns);
            }
            TerrainPlan plan = TerrainPlan.of(columns.minX(), columns.minZ(), shape);
            GenerationTimer.Part.PLAN.addSince(began);
            return wrap(vanilla, plan, shaped);
        } catch (RuntimeException e) {
            Groundwork.warnOnce("terrain", "Groundwork could not shape terrain at chunk " + chunkPos + "; leaving it vanilla", e);
            return vanilla;
        }
    }

    /**
     * Takes the pieces of every structure Groundwork shapes out of vanilla's beard, so the two never stack, and adds
     * the plan. That holds for the whole chunk, planned columns or not: vanilla's beard reaches a dozen blocks from
     * a piece, and a chunk border must not show where the plan ends. Village buildings keep the supporting half of
     * their beard for the columns where the plan asks for it.
     */
    private static Beardifier wrap(Beardifier vanilla, TerrainPlan plan, List<StructureProfile> shaped) {
        BeardifierAccess access = (BeardifierAccess) vanilla;
        List<Beardifier.Rigid> pieces = access.groundwork$pieces();
        List<JigsawJunction> junctions = access.groundwork$junctions();
        List<Beardifier.Rigid> kept = new ArrayList<>(pieces.size());
        List<Beardifier.Rigid> supports = new ArrayList<>();
        for (Beardifier.Rigid rigid : pieces) {
            boolean unbearded = false;
            for (StructureProfile profile : shaped) {
                unbearded |= profile.unbeardedPieceBoxes().contains(rigid.box());
                if (profile.supportedPieceBoxes().contains(rigid.box())) {
                    supports.add(rigid);
                }
            }
            if (!unbearded) {
                kept.add(rigid);
            }
        }
        BoundingBox affected = access.groundwork$affectedBox();
        Beardifier support = supports.isEmpty() || !plan.keepsAnyGameSupport() ? null : new Beardifier(List.copyOf(supports), List.of(), affected);
        return new GroundworkBeardifier(List.copyOf(kept), List.copyOf(junctions), affected, plan, support);
    }
}
