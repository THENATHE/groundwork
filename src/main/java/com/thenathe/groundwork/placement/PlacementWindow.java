package com.thenathe.groundwork.placement;

import com.thenathe.groundwork.grounding.GroundTags;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Records the blocks one structure writes into one chunk while it is being placed.
 *
 * <p>This is how Groundwork knows which dirt or stone belongs to the structure: only blocks written inside this
 * window are ever dressed as local ground or used as a foundation, so natural terrain and anything a player builds later are never
 * touched. Windows are per thread (each worldgen thread places its own chunk) and nest, in case a structure places
 * another structure.
 */
public final class PlacementWindow {
    private static final AtomicInteger OPEN_WINDOWS = new AtomicInteger();
    private static final ThreadLocal<ArrayDeque<PlacementWindow>> STACK = ThreadLocal.withInitial(ArrayDeque::new);
    /**
     * The most places a window follows. Writes are kept by position and only for the window's own chunk, so there
     * can never be more of them than the chunk has blocks: 16 by 16 columns times the height of the world, which
     * for the Overworld's 384 rows is 98,304. A structure cannot pass that there, in the Nether or in the End. In
     * a taller world from a data pack, one that writes more than a whole Overworld chunk's worth into a single
     * chunk is no longer followed: nothing breaks, it just is not grounded.
     */
    private static final int MOST_PLACES_FOLLOWED = 16 * 16 * 384;

    private final int chunkX;
    private final int chunkZ;
    /** Where the block the structure left is soil that grounding may dress. */
    private final LongSet soilWrites = new LongOpenHashSet();
    /** Water source blocks the structure placed (garden ponds, wells, fountains). */
    private final LongSet waterWrites = new LongOpenHashSet();
    /** Every position written, mapped to whether the final block there is solid. */
    private final Long2BooleanOpenHashMap writes = new Long2BooleanOpenHashMap();
    /** Per column of the chunk (x + z * 16), the lowest y where a solid block was written. */
    private final int[] lowestSolid = new int[256];
    private boolean overflowed;

    private PlacementWindow(ChunkPos chunkPos) {
        this.chunkX = chunkPos.x();
        this.chunkZ = chunkPos.z();
        Arrays.fill(this.lowestSolid, Integer.MAX_VALUE);
    }

    public static PlacementWindow open(ChunkPos chunkPos) {
        PlacementWindow window = new PlacementWindow(chunkPos);
        STACK.get().push(window);
        OPEN_WINDOWS.incrementAndGet();
        return window;
    }

    /** Must be called in a finally block by whoever opened the window. */
    public void close() {
        ArrayDeque<PlacementWindow> stack = STACK.get();
        if (stack.peek() == this) {
            stack.pop();
            OPEN_WINDOWS.decrementAndGet();
        }
    }

    /** Called for every chunk block write on the server; must stay cheap when no window is open. */
    public static void record(ChunkPos chunkPos, BlockPos pos, BlockState state) {
        if (OPEN_WINDOWS.get() == 0) {
            return;
        }
        PlacementWindow window = current();
        if (window == null || chunkPos.x() != window.chunkX || chunkPos.z() != window.chunkZ || window.overflowed) {
            return;
        }
        window.note(pos, state);
    }

    private static @Nullable PlacementWindow current() {
        return STACK.get().peek();
    }

    @SuppressWarnings("deprecation")
    private void note(BlockPos pos, BlockState state) {
        long packed = pos.asLong();
        // A later write to the same position replaces an earlier one, so the sets follow the final block.
        if (GroundTags.isStructureSoil(state)) {
            this.soilWrites.add(packed);
        } else {
            this.soilWrites.remove(packed);
        }
        if (state.getFluidState().isSource() && state.getFluidState().is(FluidTags.WATER)) {
            this.waterWrites.add(packed);
        } else {
            this.waterWrites.remove(packed);
        }
        boolean solid = !state.isAir() && state.isSolid();
        this.writes.put(packed, solid);
        if (solid) {
            int column = (pos.getX() & 15) + (pos.getZ() & 15) * 16;
            this.lowestSolid[column] = Math.min(this.lowestSolid[column], pos.getY());
        }
        if (this.writes.size() > MOST_PLACES_FOLLOWED) {
            this.overflowed = true;
            this.soilWrites.clear();
            this.waterWrites.clear();
            this.writes.clear();
        }
    }

    public LongSet soilWrites() {
        return this.soilWrites;
    }

    public LongSet waterWrites() {
        return this.waterWrites;
    }

    public boolean wroteSolidAt(BlockPos pos) {
        return this.writes.get(pos.asLong());
    }

    /** True when the structure wrote anything here, air included: its own rooms and shafts are never filled. */
    public boolean wroteAt(BlockPos pos) {
        return this.writes.containsKey(pos.asLong());
    }

    /** The lowest solid block written in a column of this chunk, or {@link Integer#MAX_VALUE} if none. */
    public int lowestSolidAt(int worldX, int worldZ) {
        return this.lowestSolid[(worldX & 15) + (worldZ & 15) * 16];
    }

    public boolean isEmpty() {
        return this.writes.isEmpty();
    }
}
