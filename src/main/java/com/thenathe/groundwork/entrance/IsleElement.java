package com.thenathe.groundwork.entrance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.groundwork.terrain.Rect;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.tags.BlockTags;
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
 * Raises the little island of an entrance built over water, see {@link Isle} for its shape.
 *
 * <p>It is placed before the building. In each chunk it fills every column from the bed up to the island's height
 * there: stone inside, and on top what a shore of that water is made of, sand, or gravel where it is cold enough
 * to snow, with grass on the part that stands clear of the water line. Columns where the bed is higher already are
 * left as they are, so an island near a coast simply runs into it.
 */
public final class IsleElement extends StructurePoolElement {
    public static final MapCodec<IsleElement> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BoundingBox.CODEC.fieldOf("building").forGetter(element -> element.building),
            Codec.INT.fieldOf("depth").forGetter(element -> element.depth),
            Codec.LONG.fieldOf("seed").forGetter(element -> element.isle.seed())
    ).apply(instance, IsleElement::new));

    public static final StructurePoolElementType<IsleElement> TYPE = () -> CODEC;

    /** The island is not carried deeper than this; in water deeper still its foot hangs over the bed. */
    public static final int DEEPEST = 40;
    private static final int BEACH_LAYERS = 3;

    private final BoundingBox building;
    private final int depth;
    private final Isle isle;
    private final BoundingBox box;

    /**
     * @param building the box of the building the island carries; its lowest row is the island's top
     * @param depth    how far under the island's top the bed lies at most
     */
    public IsleElement(BoundingBox building, int depth, long seed) {
        super(StructureTemplatePool.Projection.RIGID, Optional.empty());
        this.building = building;
        this.depth = Math.clamp(depth, 1, DEEPEST);
        this.isle = new Isle(new Rect(building.minX(), building.minZ(), building.maxX(), building.maxZ()), building.minY(), seed);
        int reach = Isle.reach(this.depth);
        this.box = new BoundingBox(building.minX() - reach, building.minY() - this.depth, building.minZ() - reach,
                building.maxX() + reach, building.minY(), building.maxZ() + reach);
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
        int ground = this.isle.ground();
        int lowest = Math.max(this.box.minY(), level.getMinY() + 1);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int z = Math.max(this.box.minZ(), chunkBB.minZ()); z <= Math.min(this.box.maxZ(), chunkBB.maxZ()); z++) {
            for (int x = Math.max(this.box.minX(), chunkBB.minX()); x <= Math.min(this.box.maxX(), chunkBB.maxX()); x++) {
                int top = this.isle.top(x, z);
                if (top < lowest) {
                    continue;
                }
                boolean cold = level.getBiome(cursor.set(x, ground, z)).value().coldEnoughToSnow(cursor, level.getSeaLevel());
                boolean dry = top == ground && this.isle.pastShore(x, z) <= -1.0;
                for (int y = top; y >= lowest && this.givesWay(level.getBlockState(cursor.set(x, y, z))); y--) {
                    level.setBlock(cursor, fill(top - y, dry, cold), Block.UPDATE_CLIENTS);
                }
            }
        }
        return true;
    }

    /** Water and what grows in it or lies loose on it make room for the island; the bed and anything built do not. */
    private boolean givesWay(BlockState state) {
        return state.isAir() || !state.getFluidState().isEmpty() || state.is(BlockTags.ICE) || state.is(Blocks.SNOW)
                || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS) || state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.LILY_PAD);
    }

    private static BlockState fill(int under, boolean dry, boolean cold) {
        if (under >= BEACH_LAYERS) {
            return Blocks.STONE.defaultBlockState();
        }
        if (dry) {
            return (under == 0 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState();
        }
        return (cold ? Blocks.GRAVEL : Blocks.SAND).defaultBlockState();
    }

    @Override
    public StructurePoolElementType<?> getType() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "GroundworkIsle[" + this.building + "]";
    }
}
