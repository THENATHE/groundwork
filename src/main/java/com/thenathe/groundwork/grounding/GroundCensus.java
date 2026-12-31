package com.thenathe.groundwork.grounding;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * What one chunk's ground is made of, read at sixteen probe columns on a lattice four blocks apart. The lattice
 * starts two blocks in from the chunk's edge, so the probes of neighbouring chunks carry on at the same spacing.
 *
 * <p>Each probe keeps three blocks of its column: the top of the ground (the floor of the water where the column is
 * wet), the block right under it, and one from below the soil. A census is taken when the chunk's terrain has just
 * been built, before any structure or plant exists in it, is saved with the chunk and never changes afterwards.
 */
public final class GroundCensus {
    static final int PROBES_PER_SIDE = 4;
    static final int PROBES = PROBES_PER_SIDE * PROBES_PER_SIDE;
    private static final int SPACING = 16 / PROBES_PER_SIDE;
    private static final int INSET = SPACING / 2;
    /**
     * How far under the top the third block is read. The game lays a biome's soil three to four blocks thick, so the
     * fifth block down is the first that is reliably what the hillside shows where it is cut open.
     */
    private static final int ROCK_DEPTH = 5;
    private static final BlockState NOTHING = Blocks.AIR.defaultBlockState();

    /**
     * Saved as the list of different blocks met and, for each probe, which of them its three blocks are: tops first,
     * then unders, then rocks. A census that does not read back whole is dropped and taken again when asked for.
     */
    public static final Codec<GroundCensus> CODEC = RecordCodecBuilder.<Saved>create(saved -> saved.group(
            BlockState.CODEC.listOf().fieldOf("blocks").forGetter(Saved::blocks),
            Codec.BYTE_BUFFER.fieldOf("probes").forGetter(Saved::probes),
            Codec.INT.fieldOf("wet").forGetter(Saved::wet)
    ).apply(saved, Saved::new)).comapFlatMap(GroundCensus::read, GroundCensus::write);

    private final BlockState[] tops = new BlockState[PROBES];
    private final BlockState[] unders = new BlockState[PROBES];
    private final BlockState[] rocks = new BlockState[PROBES];
    private int wet;

    private GroundCensus() {
    }

    public static GroundCensus take(ChunkAccess chunk) {
        GroundCensus census = new GroundCensus();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int minY = chunk.getMinY();
        int highest = chunk.getHighestSectionPosition() + 15;
        for (int probe = 0; probe < PROBES; probe++) {
            int x = minX + INSET + (probe % PROBES_PER_SIDE) * SPACING;
            int z = minZ + INSET + (probe / PROBES_PER_SIDE) * SPACING;
            int top = topOfGround(chunk, cursor, x, z, highest, minY);
            census.tops[probe] = top < minY ? NOTHING : chunk.getBlockState(cursor.set(x, top, z));
            census.unders[probe] = top - 1 < minY ? NOTHING : chunk.getBlockState(cursor.set(x, top - 1, z));
            census.rocks[probe] = top - ROCK_DEPTH < minY ? NOTHING : chunk.getBlockState(cursor.set(x, top - ROCK_DEPTH, z));
            if (chunk.getBlockState(cursor.set(x, top + 1, z)).getFluidState().is(FluidTags.WATER)) {
                census.wet |= 1 << probe;
            }
        }
        return census;
    }

    /**
     * The y of the highest whole, opaque block of a column, or one under the world where there is none. Water, ice,
     * powder snow, a layer of snow and leaves are passed through, so the ground reads the same before and after
     * the plants and the weather have been at it. The chunk's height maps are not asked: one that was read before
     * the terrain was built is still empty when the terrain has just been built.
     */
    private static int topOfGround(ChunkAccess chunk, BlockPos.MutableBlockPos cursor, int x, int z, int highest, int minY) {
        for (int y = highest; y >= minY; y--) {
            if (chunk.getBlockState(cursor.set(x, y, z)).isSolidRender()) {
                return y;
            }
        }
        return minY - 1;
    }

    private record Saved(List<BlockState> blocks, ByteBuffer probes, int wet) {
    }

    private static DataResult<GroundCensus> read(Saved saved) {
        ByteBuffer probes = saved.probes().duplicate();
        if (probes.remaining() != 3 * PROBES) {
            return DataResult.error(() -> "a ground census holds " + 3 * PROBES + " probe blocks, not " + probes.remaining());
        }
        GroundCensus census = new GroundCensus();
        for (BlockState[] row : List.of(census.tops, census.unders, census.rocks)) {
            for (int probe = 0; probe < PROBES; probe++) {
                int index = probes.get();
                if (index < 0 || index >= saved.blocks().size()) {
                    return DataResult.error(() -> "a ground census names block " + index + " of " + saved.blocks().size());
                }
                row[probe] = saved.blocks().get(index);
            }
        }
        census.wet = saved.wet() & (1 << PROBES) - 1;
        return DataResult.success(census);
    }

    private Saved write() {
        List<BlockState> blocks = new ArrayList<>();
        ByteBuffer probes = ByteBuffer.allocate(3 * PROBES);
        for (BlockState[] row : List.of(this.tops, this.unders, this.rocks)) {
            for (BlockState state : row) {
                int index = blocks.indexOf(state);
                if (index < 0) {
                    index = blocks.size();
                    blocks.add(state);
                }
                probes.put((byte) index);
            }
        }
        return new Saved(blocks, probes.flip(), this.wet);
    }

    /** A census with the same three blocks at every probe, all dry or all wet. */
    static GroundCensus uniform(BlockState top, BlockState under, BlockState rock, boolean wet) {
        GroundCensus census = new GroundCensus();
        java.util.Arrays.fill(census.tops, top);
        java.util.Arrays.fill(census.unders, under);
        java.util.Arrays.fill(census.rocks, rock);
        census.wet = wet ? (1 << PROBES) - 1 : 0;
        return census;
    }

    /** Replaces one probe, for a census that is not the same all over. */
    GroundCensus with(int probe, BlockState top, BlockState under, boolean wet) {
        this.tops[probe] = top;
        this.unders[probe] = under;
        this.wet = wet ? this.wet | 1 << probe : this.wet & ~(1 << probe);
        return this;
    }

    BlockState top(int probe) {
        return this.tops[probe];
    }

    BlockState under(int probe) {
        return this.unders[probe];
    }

    BlockState rock(int probe) {
        return this.rocks[probe];
    }

    boolean isWet(int probe) {
        return (this.wet & 1 << probe) != 0;
    }
}
