package com.thenathe.groundwork.entrance;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElementType;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Keeps trees off an entrance's building.
 *
 * <p>Entrances are placed in the last generation step, after a chunk's trees have grown, and the building's template
 * replaces only the blocks it has one for: a porch, a yard or the air around a ruin keeps what stood there. That
 * leaves trunks against the walls or in the door, and crowns hanging over the roof with nothing under them. This
 * piece is placed just before the building. In each chunk it finds the trunks that stand on the building's ground
 * or within {@link #MARGIN} blocks of it, and takes each of those trees away whole: the trunk, and the leaves that
 * no other trunk is near. Other growth there goes too, and so does an ice spike that reaches in.
 *
 * <p>Following a tree leads out of the chunk being placed, where the building may stand already, so there the
 * building's box is left alone. A tree that stands further off in a chunk generated later can still reach a branch
 * over; that is left as well.
 */
public final class ClearingElement extends StructurePoolElement {
    public static final MapCodec<ClearingElement> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BoundingBox.CODEC.fieldOf("building").forGetter(element -> element.building)
    ).apply(instance, ClearingElement::new));

    public static final StructurePoolElementType<ClearingElement> TYPE = () -> CODEC;

    /** Trunks this close to the walls are taken away. */
    public static final int MARGIN = 2;
    /** How far above the roof a trunk or crown is looked for. */
    private static final int ABOVE_ROOF = 24;
    private static final int BELOW_FLOOR = 2;
    /** A tree is followed at most this far from the clearing, so the work stays inside the chunks being generated. */
    private static final int TREE_REACH = 8;
    private static final int LEAF_REACH = 4;
    /** Leaves this close to a trunk that stays belong to that tree. */
    private static final int KEPT_LEAF_REACH = 3;
    private static final int MOST_TRUNK_BLOCKS = 400;
    private static final int MOST_SPIKE_BLOCKS = 8000;

    private final BoundingBox building;
    private final BoundingBox box;

    /** @param building the box of the building this clears the ground for */
    public ClearingElement(BoundingBox building) {
        super(StructureTemplatePool.Projection.TERRAIN_MATCHING, Optional.empty());
        this.building = building;
        this.box = new BoundingBox(building.minX() - MARGIN, building.minY() - BELOW_FLOOR, building.minZ() - MARGIN,
                building.maxX() + MARGIN, building.maxY() + ABOVE_ROOF, building.maxZ() + MARGIN);
    }

    public BoundingBox box() {
        return this.box;
    }

    public BlockPos origin() {
        return new BlockPos(this.box.minX(), this.box.minY(), this.box.minZ());
    }

    @Override
    public Vec3i getSize(StructureTemplateManager structureTemplateManager, Rotation rotation) {
        return new Vec3i(this.box.getXSpan(), this.box.getYSpan(), this.box.getZSpan());
    }

    @Override
    public List<StructureTemplate.JigsawBlockInfo> getShuffledJigsawBlocks(StructureTemplateManager structureTemplateManager, BlockPos position,
                                                                           Rotation rotation, RandomSource random) {
        return List.of();
    }

    @Override
    public BoundingBox getBoundingBox(StructureTemplateManager structureTemplateManager, BlockPos position, Rotation rotation) {
        return this.box;
    }

    @Override
    public boolean place(StructureTemplateManager structureTemplateManager, WorldGenLevel level, StructureManager structureManager,
                         ChunkGenerator generator, BlockPos position, BlockPos referencePos, Rotation rotation, BoundingBox chunkBB,
                         RandomSource random, LiquidSettings liquidSettings, boolean keepJigsaws) {
        int minY = Math.max(this.box.minY(), level.getMinY() + 1);
        int maxY = Math.min(this.box.maxY(), level.getMaxY());
        BoundingBox reach = new BoundingBox(Math.max(this.box.minX(), chunkBB.minX()) - TREE_REACH, minY, Math.max(this.box.minZ(), chunkBB.minZ()) - TREE_REACH,
                Math.min(this.box.maxX(), chunkBB.maxX()) + TREE_REACH, Math.min(maxY + TREE_REACH, level.getMaxY()),
                Math.min(this.box.maxZ(), chunkBB.maxZ()) + TREE_REACH);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        LongSet trunks = new LongOpenHashSet();
        LongArrayList queue = new LongArrayList();
        LongArrayList spikes = new LongArrayList();
        for (int z = Math.max(this.box.minZ(), chunkBB.minZ()); z <= Math.min(this.box.maxZ(), chunkBB.maxZ()); z++) {
            for (int x = Math.max(this.box.minX(), chunkBB.minX()); x <= Math.min(this.box.maxX(), chunkBB.maxX()); x++) {
                for (int y = minY; y <= maxY; y++) {
                    BlockState there = level.getBlockState(cursor.set(x, y, z));
                    if (NaturalBlocks.isTrunk(there) && trunks.add(cursor.asLong())) {
                        queue.add(cursor.asLong());
                    } else if (NaturalBlocks.isTallGrowth(there) && !NaturalBlocks.isTrunk(there)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (this.isIceSpike(there, y)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        spikes.add(cursor.asLong());
                    }
                }
            }
        }
        this.takeSpikes(level, reach, spikes, cursor);
        if (trunks.isEmpty()) {
            return true;
        }
        this.followTrunks(level, reach, trunks, queue, cursor);
        for (long trunk : trunks) {
            level.setBlock(cursor.set(trunk), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        this.takeLeaves(level, reach, trunks, cursor);
        return true;
    }

    /** Ice that stands up from the ground is a spike; ice in the ground it stands on stays. */
    private boolean isIceSpike(BlockState state, int y) {
        return y > this.building.minY() && state.is(Blocks.PACKED_ICE);
    }

    /**
     * The rest of every ice spike that reached into the clearing, as high as it goes: a spike cut off at the
     * clearing's edge would stand there with a sheer face. Only a spike wider than a tree is followed for is cut.
     */
    private void takeSpikes(WorldGenLevel level, BoundingBox reach, LongArrayList queue, BlockPos.MutableBlockPos cursor) {
        int taken = 0;
        while (!queue.isEmpty() && taken < MOST_SPIKE_BLOCKS) {
            long from = queue.removeLong(queue.size() - 1);
            for (Direction direction : Direction.values()) {
                cursor.set(from).move(direction);
                if (cursor.getX() >= reach.minX() && cursor.getX() <= reach.maxX() && cursor.getZ() >= reach.minZ() && cursor.getZ() <= reach.maxZ()
                        && cursor.getY() <= level.getMaxY() && this.isIceSpike(level.getBlockState(cursor), cursor.getY())) {
                    level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    queue.add(cursor.asLong());
                    taken++;
                }
            }
        }
    }

    /** The rest of every tree whose trunk was found: trunk blocks that touch one another, corners included. */
    private void followTrunks(WorldGenLevel level, BoundingBox reach, LongSet trunks, LongArrayList queue, BlockPos.MutableBlockPos cursor) {
        while (!queue.isEmpty() && trunks.size() < MOST_TRUNK_BLOCKS) {
            long from = queue.removeLong(queue.size() - 1);
            int x = BlockPos.getX(from);
            int y = BlockPos.getY(from);
            int z = BlockPos.getZ(from);
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        cursor.set(x + dx, y + dy, z + dz);
                        if (reach.isInside(cursor) && !this.building.isInside(cursor) && !trunks.contains(cursor.asLong())
                                && NaturalBlocks.isTrunk(level.getBlockState(cursor))) {
                            trunks.add(cursor.asLong());
                            queue.add(cursor.asLong());
                        }
                    }
                }
            }
        }
    }

    /** Leaves and the like around the trunks taken away, unless a trunk that stays is nearer than they reach. */
    private void takeLeaves(WorldGenLevel level, BoundingBox reach, LongSet trunks, BlockPos.MutableBlockPos cursor) {
        LongSet looked = new LongOpenHashSet();
        BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
        for (long trunk : trunks) {
            int x = BlockPos.getX(trunk);
            int y = BlockPos.getY(trunk);
            int z = BlockPos.getZ(trunk);
            for (int dy = -LEAF_REACH; dy <= LEAF_REACH; dy++) {
                for (int dz = -LEAF_REACH; dz <= LEAF_REACH; dz++) {
                    for (int dx = -LEAF_REACH; dx <= LEAF_REACH; dx++) {
                        cursor.set(x + dx, y + dy, z + dz);
                        if (!reach.isInside(cursor) || this.building.isInside(cursor) || !looked.add(cursor.asLong())) {
                            continue;
                        }
                        BlockState there = level.getBlockState(cursor);
                        if (NaturalBlocks.isTallGrowth(there) && !NaturalBlocks.isTrunk(there) && !this.trunkStaysNear(level, cursor, near)) {
                            level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    private boolean trunkStaysNear(WorldGenLevel level, BlockPos leaf, BlockPos.MutableBlockPos near) {
        for (int dy = -KEPT_LEAF_REACH; dy <= 1; dy++) {
            for (int dz = -KEPT_LEAF_REACH; dz <= KEPT_LEAF_REACH; dz++) {
                for (int dx = -KEPT_LEAF_REACH; dx <= KEPT_LEAF_REACH; dx++) {
                    near.set(leaf.getX() + dx, leaf.getY() + dy, leaf.getZ() + dz);
                    if (!this.building.isInside(near) && NaturalBlocks.isTrunk(level.getBlockState(near))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public StructurePoolElementType<?> getType() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "GroundworkClearing[" + this.building + "]";
    }
}
