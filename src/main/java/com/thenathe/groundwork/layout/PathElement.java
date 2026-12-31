package com.thenathe.groundwork.layout;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.PositionMix;
import com.thenathe.groundwork.grounding.GroundTags;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElementType;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * A stretch of village path laid by Groundwork between spread-out buildings.
 *
 * <p>It is a terrain-matching jigsaw element, like the roads it replaces: vanilla's beard leaves it alone, and each
 * path block is set on whatever ground the column has once the terrain is final. Columns whose top is water, a
 * structure or anything other than natural ground are skipped, so paths never pave over a pond or into a wall.
 *
 * <p>The cells are stored as absolute x, z pairs. The element ignores the piece position and rotation, because a
 * path piece is never moved or rotated after it is laid.
 */
public final class PathElement extends StructurePoolElement {
    public static final MapCodec<PathElement> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT_STREAM.fieldOf("cells").forGetter(element -> IntStream.of(element.cells)),
            BlockState.CODEC.listOf().fieldOf("blocks").forGetter(element -> element.blocks),
            Codec.INT.listOf().fieldOf("weights").forGetter(element -> element.weights),
            Codec.INT.fieldOf("min_y").forGetter(element -> element.minY),
            Codec.INT.fieldOf("max_y").forGetter(element -> element.maxY)
    ).apply(instance, (cells, blocks, weights, minY, maxY) -> new PathElement(cells.toArray(), blocks, weights, minY, maxY)));

    public static final StructurePoolElementType<PathElement> TYPE = () -> CODEC;

    /** How far below the top non-air block a path may still find its ground (through grass, flowers and snow). */
    private static final int PLANT_DEPTH = 2;
    private static final long PATH_BLOCK_SEED = PositionMix.seedFor("groundwork:path_blocks");

    private final int[] cells;
    private final List<BlockState> blocks;
    private final List<Integer> weights;
    private final int totalWeight;
    private final int minY;
    private final int maxY;
    private final BoundingBox box;

    /**
     * @param blocks  the path surface, mixed per column in proportion to {@code weights} (the village's road blocks)
     */
    public PathElement(int[] cells, List<BlockState> blocks, List<Integer> weights, int minY, int maxY) {
        super(StructureTemplatePool.Projection.TERRAIN_MATCHING, Optional.empty());
        this.cells = cells;
        if (blocks.isEmpty() || blocks.size() != weights.size()) {
            blocks = List.of(Blocks.DIRT_PATH.defaultBlockState());
            weights = List.of(1);
        }
        this.blocks = List.copyOf(blocks);
        this.weights = List.copyOf(weights);
        this.totalWeight = Math.max(1, this.weights.stream().mapToInt(weight -> Math.max(0, weight)).sum());
        this.minY = minY;
        this.maxY = maxY;
        int lowX = Integer.MAX_VALUE;
        int lowZ = Integer.MAX_VALUE;
        int highX = Integer.MIN_VALUE;
        int highZ = Integer.MIN_VALUE;
        for (int i = 0; i + 1 < cells.length; i += 2) {
            lowX = Math.min(lowX, cells[i]);
            highX = Math.max(highX, cells[i]);
            lowZ = Math.min(lowZ, cells[i + 1]);
            highZ = Math.max(highZ, cells[i + 1]);
        }
        this.box = cells.length < 2 ? new BoundingBox(0, minY, 0, 0, maxY, 0) : new BoundingBox(lowX, minY, lowZ, highX, maxY, highZ);
    }

    public static void register() {
        Registry.register(BuiltInRegistries.STRUCTURE_POOL_ELEMENT, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "path"), TYPE);
    }

    public BoundingBox box() {
        return this.box;
    }

    /** Adds every column this stretch covers. */
    public void addTo(PathEnds.Cells columns) {
        for (int i = 0; i + 1 < this.cells.length; i += 2) {
            columns.add(this.cells[i], this.cells[i + 1]);
        }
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
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i + 1 < this.cells.length; i += 2) {
            int x = this.cells[i];
            int z = this.cells[i + 1];
            if (x < chunkBB.minX() || x > chunkBB.maxX() || z < chunkBB.minZ() || z > chunkBB.maxZ()) {
                continue;
            }
            this.placeCell(level, cursor, x, z);
        }
        return true;
    }

    private void placeCell(WorldGenLevel level, BlockPos.MutableBlockPos cursor, int x, int z) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        for (int depth = 0; depth <= PLANT_DEPTH; depth++, y--) {
            BlockState state = level.getBlockState(cursor.set(x, y, z));
            if (!state.getFluidState().isEmpty()) {
                return;
            }
            if (isGround(state)) {
                this.pave(level, cursor, x, y, z);
                return;
            }
            if (!state.canBeReplaced()) {
                // A wall, a fence, a log: not open ground.
                return;
            }
        }
    }

    private void pave(WorldGenLevel level, BlockPos.MutableBlockPos cursor, int x, int y, int z) {
        BlockState above = level.getBlockState(cursor.set(x, y + 1, z));
        if (!above.getFluidState().isEmpty()) {
            return;
        }
        // Clear grass, flowers and snow over the path, including the top half of tall plants.
        for (int clear = y + 1; clear <= y + 2; clear++) {
            BlockState plant = level.getBlockState(cursor.set(x, clear, z));
            if (plant.isAir() || !plant.canBeReplaced() || !plant.getFluidState().isEmpty()) {
                break;
            }
            level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        level.setBlock(cursor.set(x, y, z), this.blockAt(x, z), Block.UPDATE_CLIENTS);
    }

    private BlockState blockAt(int x, int z) {
        int pick = PositionMix.below(PositionMix.of(PATH_BLOCK_SEED, x, z), this.totalWeight);
        for (int i = 0; i < this.blocks.size(); i++) {
            pick -= Math.max(0, this.weights.get(i));
            if (pick < 0) {
                return this.blocks.get(i);
            }
        }
        return this.blocks.getFirst();
    }

    private static boolean isGround(BlockState state) {
        return GroundTags.isStructureSoil(state) || state.is(GroundTags.LOCAL_GROUND);
    }

    @Override
    public StructurePoolElementType<?> getType() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "GroundworkPath[" + this.cells.length / 2 + " cells]";
    }
}
