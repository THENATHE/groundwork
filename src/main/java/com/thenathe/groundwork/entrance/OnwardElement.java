package com.thenathe.groundwork.entrance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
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
 * A way on through the first piece of the underground structure, see {@link Onward}.
 *
 * <p>Unlike the passage it runs where the structure's own rooms should be, so it changes as little as it can. Each
 * chunk opens only the blocks of the walk that are closed, mends the floor only where there is none, and lines the
 * walk only where stone, earth or a liquid lies against it. Blocks of the structure and blocks that hold contents
 * are never replaced. Through a room that stands it therefore does nothing at all.
 */
public final class OnwardElement extends StructurePoolElement {
    public static final MapCodec<OnwardElement> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT_STREAM.fieldOf("columns").forGetter(element -> IntStream.of(element.columns)),
            Codec.INT.fieldOf("walk_y").forGetter(element -> element.walkY),
            BoundingBox.CODEC.fieldOf("box").forGetter(element -> element.box),
            ShaftStyle.CODEC.fieldOf("style").forGetter(element -> element.style)
    ).apply(instance, (columns, walkY, box, style) -> new OnwardElement(columns.toArray(), walkY, box, style)));

    public static final StructurePoolElementType<OnwardElement> TYPE = () -> CODEC;

    /** A torch at most this many columns apart along the stretches that had to be dug. */
    private static final int LIGHT_SPACING = 6;

    private final int[] columns;
    private final int walkY;
    private final BoundingBox box;
    private final ShaftStyle style;
    private final LongSet walk = new LongOpenHashSet();

    /**
     * @param columns the columns walked, x and z in turn
     * @param walkY   the row a player's feet are in
     */
    public OnwardElement(int[] columns, int walkY, BoundingBox box, ShaftStyle style) {
        super(StructureTemplatePool.Projection.TERRAIN_MATCHING, Optional.empty());
        if (columns.length == 0 || columns.length % 2 != 0) {
            throw new IllegalArgumentException("a way on needs columns as pairs of x and z");
        }
        this.columns = columns.clone();
        this.walkY = walkY;
        this.box = box;
        this.style = style;
        for (int i = 0; i < columns.length; i += 2) {
            this.walk.add(columnKey(columns[i], columns[i + 1]));
        }
    }

    public static OnwardElement of(Onward.Way way, int walkY, ShaftStyle style) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int[] columns = way.columns();
        for (int i = 0; i < columns.length; i += 2) {
            minX = Math.min(minX, columns[i]);
            maxX = Math.max(maxX, columns[i]);
            minZ = Math.min(minZ, columns[i + 1]);
            maxZ = Math.max(maxZ, columns[i + 1]);
        }
        BoundingBox box = new BoundingBox(minX - 1, walkY - 1, minZ - 1, maxX + 1, walkY + ShaftRoute.HEADROOM, maxZ + 1);
        return new OnwardElement(columns, walkY, box, style);
    }

    /** True for a block of the walk itself. */
    public boolean walks(int x, int y, int z) {
        return y >= this.walkY && y < this.walkY + ShaftRoute.HEADROOM && this.walk.contains(columnKey(x, z));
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
        if (this.walkY - 1 <= level.getMinY() || this.walkY + ShaftRoute.HEADROOM > level.getMaxY()) {
            return true;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int sinceLight = LIGHT_SPACING / 2;
        for (int i = 0; i < this.columns.length; i += 2) {
            int x = this.columns[i];
            int z = this.columns[i + 1];
            sinceLight++;
            if (x < chunkBB.minX() || x > chunkBB.maxX() || z < chunkBB.minZ() || z > chunkBB.maxZ()) {
                continue;
            }
            boolean dug = false;
            for (int y = this.walkY; y < this.walkY + ShaftRoute.HEADROOM; y++) {
                BlockState there = level.getBlockState(cursor.set(x, y, z));
                if (there.hasBlockEntity() || isOpen(level, cursor, there)) {
                    continue;
                }
                level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                dug = true;
            }
            BlockState under = level.getBlockState(cursor.set(x, this.walkY - 1, z));
            if (!under.hasBlockEntity() && (!under.getFluidState().isEmpty() || under.getCollisionShape(level, cursor).isEmpty())) {
                level.setBlock(cursor, this.style.floorAt(x, this.walkY - 1, z), Block.UPDATE_CLIENTS);
            }
            this.lineAround(level, cursor, x, z);
            if (dug && sinceLight >= LIGHT_SPACING && this.hangLight(level, cursor, x, z)) {
                sinceLight = 0;
            }
        }
        return true;
    }

    /** Stone, earth and liquid against the walk become lining; open air and the structure's own blocks stay. */
    private void lineAround(WorldGenLevel level, BlockPos.MutableBlockPos cursor, int x, int z) {
        for (int y = this.walkY - 1; y <= this.walkY + ShaftRoute.HEADROOM; y++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (this.walks(x + dx, y, z + dz)) {
                        continue;
                    }
                    BlockState there = level.getBlockState(cursor.set(x + dx, y, z + dz));
                    boolean liquid = !there.getFluidState().isEmpty();
                    if (there.hasBlockEntity() || !liquid && (y < this.walkY || !NaturalBlocks.isTerrain(there))) {
                        continue;
                    }
                    BlockState lining = y < this.walkY ? this.style.floorAt(x + dx, y, z + dz) : this.style.wallAt(x + dx, y, z + dz);
                    level.setBlock(cursor, lining, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** A torch at head height on whichever side has a wall to carry it. */
    private boolean hangLight(WorldGenLevel level, BlockPos.MutableBlockPos cursor, int x, int z) {
        int y = this.walkY + 1;
        for (Side side : Side.values()) {
            if (this.walk.contains(columnKey(x + side.dx(), z + side.dz()))) {
                continue;
            }
            BlockState wall = level.getBlockState(cursor.set(x + side.dx(), y, z + side.dz()));
            if (wall.isFaceSturdy(level, cursor, ShaftStyle.direction(side.opposite()))) {
                level.setBlock(cursor.set(x, y, z), this.style.lightFacing(ShaftStyle.direction(side.opposite())), Block.UPDATE_CLIENTS);
                return true;
            }
        }
        return false;
    }

    private static boolean isOpen(WorldGenLevel level, BlockPos position, BlockState state) {
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, position).isEmpty();
    }

    private static long columnKey(int x, int z) {
        return (long) x << 32 | (z & 0xFFFFFFFFL);
    }

    @Override
    public StructurePoolElementType<?> getType() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "GroundworkWayOn[" + this.box + "]";
    }
}
