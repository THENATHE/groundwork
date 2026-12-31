package com.thenathe.groundwork.entrance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.groundwork.terrain.Box;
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
 * One stretch of an entrance's way down: the well with its landing room, or a leg of the passage.
 *
 * <p>It is a terrain-matching jigsaw element like Groundwork's village paths, so neither vanilla's beard nor the
 * terrain pass shapes anything for it. Every block inside its box is set, air included, which is what shuts out
 * the water, lava and caves the way down passes through. The element ignores the piece position and rotation: the
 * route is stored in world coordinates.
 */
public final class ShaftElement extends StructurePoolElement {
    public static final MapCodec<ShaftElement> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT_STREAM.fieldOf("route").forGetter(element -> encodeRoute(element.route)),
            BoundingBox.CODEC.fieldOf("box").forGetter(element -> element.box),
            ShaftStyle.CODEC.fieldOf("style").forGetter(element -> element.style),
            BoundingBox.CODEC.listOf().optionalFieldOf("crossed", List.of()).forGetter(element -> element.crossed)
    ).apply(instance, (route, box, style, crossed) -> new ShaftElement(decodeRoute(route.toArray()), box, style, crossed)));

    public static final StructurePoolElementType<ShaftElement> TYPE = () -> CODEC;

    private final ShaftRoute route;
    private final BoundingBox box;
    private final ShaftStyle style;
    private final List<BoundingBox> crossed;

    /**
     * @param crossed the boxes of the underground structure's pieces this part of the way down cuts through
     */
    public ShaftElement(ShaftRoute route, BoundingBox box, ShaftStyle style, List<BoundingBox> crossed) {
        super(StructureTemplatePool.Projection.TERRAIN_MATCHING, Optional.empty());
        this.route = route;
        this.box = box;
        this.style = style;
        this.crossed = List.copyOf(crossed);
    }

    public static ShaftElement of(ShaftRoute route, Box part, ShaftStyle style, List<BoundingBox> structurePieces) {
        BoundingBox box = new BoundingBox(part.minX(), part.minY(), part.minZ(), part.maxX(), part.maxY(), part.maxZ());
        return new ShaftElement(route, box, style, structurePieces.stream().filter(box::intersects).toList());
    }

    static IntStream encodeRoute(ShaftRoute route) {
        return IntStream.of(route.wellX(), route.wellZ(), route.topY(), route.entry().ordinal(), route.walkY(), route.arrival().ordinal(),
                route.endX(), route.endZ());
    }

    static ShaftRoute decodeRoute(int[] values) {
        if (values.length != 8) {
            throw new IllegalArgumentException("an entrance route has 8 numbers, not " + values.length);
        }
        return new ShaftRoute(values[0], values[1], values[2], Side.values()[values[3] & 3], values[4], Side.values()[values[5] & 3],
                values[6], values[7]);
    }

    public ShaftRoute route() {
        return this.route;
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
        int minX = Math.max(this.box.minX(), chunkBB.minX());
        int maxX = Math.min(this.box.maxX(), chunkBB.maxX());
        int minZ = Math.max(this.box.minZ(), chunkBB.minZ());
        int maxZ = Math.min(this.box.maxZ(), chunkBB.maxZ());
        int minY = Math.max(this.box.minY(), level.getMinY() + 1);
        int maxY = Math.min(this.box.maxY(), level.getMaxY());
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    ShaftRoute.Cell cell = this.route.at(x, y, z);
                    BlockState state = this.stateOf(cell, x, y, z);
                    if (state == null || this.leftToTheStructure(level, cursor.set(x, y, z), cell.kind())) {
                        continue;
                    }
                    level.setBlock(cursor.set(x, y, z), state, Block.UPDATE_CLIENTS);
                }
            }
        }
        return true;
    }

    /**
     * Where the way down cuts through a tunnel or room of the structure, its wall is left out, so the two join. That
     * is the case for a wall block inside one of the structure's boxes that the structure has left open. Whatever
     * holds contents there is left alone too. The structure's pieces of this chunk are placed before this one, so
     * what is read here is settled.
     */
    private boolean leftToTheStructure(WorldGenLevel level, BlockPos position, ShaftRoute.Kind kind) {
        for (BoundingBox piece : this.crossed) {
            if (piece.isInside(position)) {
                BlockState there = level.getBlockState(position);
                if (there.hasBlockEntity()) {
                    // A chest, a spawner, a vault: never broken, even if it stands in the way.
                    return true;
                }
                return kind == ShaftRoute.Kind.WALL && there.getFluidState().isEmpty() && there.getCollisionShape(level, position).isEmpty();
            }
        }
        return false;
    }

    private BlockState stateOf(ShaftRoute.Cell cell, int x, int y, int z) {
        return switch (cell.kind()) {
            case NONE -> null;
            case AIR -> Blocks.AIR.defaultBlockState();
            case WALL -> this.style.wallAt(x, y, z);
            case FLOOR -> this.style.floorAt(x, y, z);
            case NEWEL -> this.style.newel();
            case LANDING -> this.style.landing();
            case TREAD -> this.style.stairsFacing(ShaftStyle.direction(cell.facing()));
            case LIGHT -> this.style.lightFacing(ShaftStyle.direction(cell.facing()));
        };
    }

    @Override
    public StructurePoolElementType<?> getType() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "GroundworkShaft[" + this.box + "]";
    }
}
