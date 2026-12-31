package com.thenathe.groundwork.grounding;

import com.thenathe.groundwork.config.GroundworkSettings;
import java.util.function.Predicate;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jspecify.annotations.Nullable;

/**
 * The natural ground of one chunk and the eight around it, as blends a structure's soil can be dressed in and a
 * foundation can be filled with.
 *
 * <p>It is built from the censuses of those nine chunks. The chunk's own probes count four times, the four chunks
 * beside it twice and the four at its corners once (a 1-2-1 kernel each way, 256 in all), so the blend changes
 * gently from one chunk to the next across a border between biomes. Probes on dry land answer for dry ground and
 * probes under water for the bed; a probe whose block is not in {@code #groundwork:grounding/local_ground} (bare
 * stone, ice, a cave mouth) answers for nothing.
 */
public final class LocalGround {
    /** The whole kernel: sixteen probes in each of nine chunks, weighted 4, 2 and 1. */
    static final int FULL_WEIGHT = GroundCensus.PROBES * (4 + 4 * 2 + 4);
    /**
     * A blend needs at least this much behind it: three of the chunk's own probes, or as much from around it. Less
     * is a stray pocket of soil on a rock face, not the ground of the place.
     */
    static final int LEAST_EVIDENCE = 12;
    /**
     * Of the dry probes, at least this share must be ground a structure can take. Where three quarters of the land
     * is rock or ice, dressing a structure in the little soil there is would misdescribe the place.
     */
    static final double LEAST_SOIL_SHARE = 0.25;

    private final long seed;
    private final GroundBlend cover;
    private final GroundBlend body;
    private final GroundBlend bed;
    private final BlockState rock;
    private final boolean waterNearby;

    LocalGround(long seed, GroundBlend cover, GroundBlend body, GroundBlend bed, BlockState rock, boolean waterNearby) {
        this.seed = seed;
        this.cover = cover;
        this.body = body;
        this.bed = bed;
        this.rock = rock;
        this.waterNearby = waterNearby;
    }

    public static LocalGround around(WorldGenRegion region, ChunkPos chunkPos, GroundworkSettings.Grounding settings) {
        Survey survey = new Survey(state -> state.is(GroundTags.LOCAL_GROUND));
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                GroundCensus census = censusOf(region, chunkPos.x() + dx, chunkPos.z() + dz);
                if (census != null) {
                    survey.add(census, (2 - Math.abs(dx)) * (2 - Math.abs(dz)));
                }
            }
        }
        return survey.conclude(region.getSeed(), settings.rareGroundCutoff(), settings.mixing() == GroundworkSettings.Mixing.SINGLE);
    }

    /**
     * A chunk's census. A chunk generated before Groundwork kept censuses, or while both of its passes that use one
     * were switched off, has none; it is read now from the ground as it stands, which is nearly the same, because
     * trees and buildings on it are not ground a structure can take.
     */
    private static @Nullable GroundCensus censusOf(WorldGenRegion region, int chunkX, int chunkZ) {
        if (!region.hasChunk(chunkX, chunkZ)) {
            return null;
        }
        ChunkAccess chunk = region.getChunk(chunkX, chunkZ);
        GroundCensus census = CensusStore.of(chunk);
        return census != null ? census : GroundCensus.take(chunk);
    }

    /** Adds up censuses. Apart from the region lookups it is all of {@link #around}, so tests can feed it directly. */
    static final class Survey {
        private final GroundBlend.Weights covers = new GroundBlend.Weights();
        private final GroundBlend.Weights bodies = new GroundBlend.Weights();
        private final GroundBlend.Weights beds = new GroundBlend.Weights();
        private final GroundBlend.Weights rocks = new GroundBlend.Weights();
        private final Predicate<BlockState> lendable;
        private int dryWeight;
        private int wetWeight;

        /** @param lendable which natural blocks a structure may take: the {@code local_ground} tag, or a stand-in for a test */
        Survey(Predicate<BlockState> lendable) {
            this.lendable = lendable;
        }

        void add(GroundCensus census, int weight) {
            for (int probe = 0; probe < GroundCensus.PROBES; probe++) {
                BlockState top = census.top(probe);
                BlockState rock = census.rock(probe);
                if (isRock(rock)) {
                    this.rocks.add(rock, weight);
                }
                if (census.isWet(probe)) {
                    this.wetWeight += weight;
                    if (this.lendable.test(top)) {
                        this.beds.add(top, weight);
                    }
                    continue;
                }
                this.dryWeight += weight;
                if (this.lendable.test(top)) {
                    this.covers.add(top, weight);
                    BlockState under = census.under(probe);
                    if (this.lendable.test(under)) {
                        this.bodies.add(under, weight);
                    }
                }
            }
        }

        LocalGround conclude(long seed, double rareCutoff, boolean single) {
            boolean soilHere = this.covers.total() >= LEAST_EVIDENCE && this.covers.total() >= LEAST_SOIL_SHARE * this.dryWeight;
            GroundBlend cover = soilHere ? this.covers.blend(rareCutoff, single) : GroundBlend.UNKNOWN;
            GroundBlend body = soilHere && this.bodies.total() >= LEAST_EVIDENCE ? this.bodies.blend(rareCutoff, single) : GroundBlend.UNKNOWN;
            GroundBlend bed = this.beds.total() >= LEAST_EVIDENCE ? this.beds.blend(rareCutoff, single) : GroundBlend.UNKNOWN;
            GroundBlend rocks = this.rocks.blend(1.0, true);
            return new LocalGround(seed, cover, body, bed, rocks.isKnown() ? rocks.commonest() : null, this.wetWeight > 0);
        }

        /** A whole, lasting block: no cave air, ore pocket's fluid, falling sand or anything that holds data. */
        private static boolean isRock(BlockState state) {
            return state.isSolidRender() && state.getFluidState().isEmpty() && !state.hasBlockEntity()
                    && !(state.getBlock() instanceof FallingBlock) && !state.is(BlockTags.ORES);
        }
    }

    /** The blend of the ground's top where it lies open to the sky; unknown on rock, ice and in open water. */
    public GroundBlend cover() {
        return this.cover;
    }

    /** The blend right under that top. */
    public GroundBlend body() {
        return this.body;
    }

    /** The blend of the floor of the water nearby; unknown where there is none. */
    public GroundBlend bed() {
        return this.bed;
    }

    /** True when any probe stood in water, so a structure's soil may lie under it. */
    public boolean waterNearby() {
        return this.waterNearby;
    }

    /** One block of a blend for a position: the same block every time, in patches. */
    public BlockState pick(GroundBlend blend, int x, int y, int z) {
        return blend.kinds() == 1 ? blend.commonest() : blend.pick(PatchNoise.roll(this.seed, x, y, z));
    }

    /** A block for new ground that lies open: a rim, a bank. Always an answer, the rock of the place if nothing else. */
    public BlockState surfaceAt(int x, int y, int z) {
        return this.cover.isKnown() ? this.pick(this.cover, x, y, z) : this.fillAt(x, y, z);
    }

    /** A block for new ground under a surface or a floor. */
    public BlockState fillAt(int x, int y, int z) {
        return this.body.isKnown() ? this.pick(this.body, x, y, z) : this.rockAt(y);
    }

    /** A block for new ground on the floor of the water. Gravel where no bed was seen: most sea floor is gravel. */
    public BlockState bedAt(int x, int y, int z) {
        return this.bed.isKnown() ? this.pick(this.bed, x, y, z) : Blocks.GRAVEL.defaultBlockState();
    }

    /** The rock under the soil here. Where no probe reached any, stone, and deepslate below y 0 as the game lays them. */
    public BlockState rockAt(int y) {
        if (this.rock != null) {
            return this.rock;
        }
        return (y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
    }

    /**
     * The block to use where {@code state} would have nothing under it. Sand and gravel become what the game itself
     * puts under them where they overhang (sandstone, stone); any other falling block becomes the local rock.
     */
    public BlockState firm(BlockState state, int y) {
        if (!(state.getBlock() instanceof FallingBlock)) {
            return state;
        }
        if (state.is(Blocks.SAND)) {
            return Blocks.SANDSTONE.defaultBlockState();
        }
        if (state.is(Blocks.RED_SAND)) {
            return Blocks.RED_SANDSTONE.defaultBlockState();
        }
        return state.is(Blocks.GRAVEL) ? Blocks.STONE.defaultBlockState() : this.rockAt(y);
    }
}
