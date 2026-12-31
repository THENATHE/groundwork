package com.thenathe.groundwork.structure;

import com.thenathe.groundwork.Groundwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Sorts the blocks of a template into the few kinds {@link PieceAnatomy} tells pieces apart by. */
public final class BlockTraits {
    public static final TagKey<Block> CARRIED_TERRAIN = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "structure/carried_terrain"));

    private BlockTraits() {
    }

    public static PieceAnatomy.Trait of(BlockState state) {
        if (state.isAir() || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.BARRIER) || state.is(Blocks.LIGHT)
                || state.getBlock() instanceof JigsawBlock) {
            return PieceAnatomy.Trait.NOTHING;
        }
        if (state.getBlock() instanceof LiquidBlock) {
            return state.getFluidState().is(FluidTags.WATER) ? PieceAnatomy.Trait.WATER : PieceAnatomy.Trait.NOTHING;
        }
        if (isGrowth(state)) {
            return isTimber(state) ? PieceAnatomy.Trait.TIMBER : PieceAnatomy.Trait.FOLIAGE;
        }
        VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) {
            return PieceAnatomy.Trait.TRIM;
        }
        if (isPost(state)) {
            return PieceAnatomy.Trait.POST;
        }
        if (isFitting(state, shape)) {
            return PieceAnatomy.Trait.FITTING;
        }
        if (isCarriedTerrain(state)) {
            return PieceAnatomy.Trait.EARTH;
        }
        boolean cutFromPlanks = state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.WOODEN_STAIRS);
        return cutFromPlanks ? PieceAnatomy.Trait.WOODWORK : PieceAnatomy.Trait.MASS;
    }

    /** A fence or a wall: on its own a fitting, in a run under a real block a post that carries it. */
    public static boolean isPost(BlockState state) {
        return state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS);
    }

    /**
     * A block that hangs on a building or stands in it without carrying anything: a door, a trapdoor, a sign, a
     * lantern, a chest. It is told by its shape, so blocks from other mods are sorted the same way: a block carries
     * when it covers its whole square of floor and stands at least half a block tall, as a full block, a slab and a
     * stair do. Beds reach that size and are fittings all the same.
     */
    public static boolean isFitting(BlockState state) {
        return isFitting(state, state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }

    private static boolean isFitting(BlockState state, VoxelShape shape) {
        if (shape.isEmpty() || state.is(BlockTags.BEDS)) {
            return true;
        }
        AABB bounds = shape.bounds();
        boolean wholeSquare = bounds.minX <= 0.0 && bounds.minZ <= 0.0 && bounds.maxX >= 1.0 && bounds.maxZ >= 1.0;
        return !wholeSquare || bounds.maxY - bounds.minY < 0.5;
    }

    /**
     * Terrain a template carries with it: a block the world generator lays as ground or rock, and that the game's
     * own templates never use to build with. The list is the block tag {@code groundwork:structure/carried_terrain},
     * so a pack can add the ground of its own worlds: soil, sand, gravel and clay; rock as it lies, uncut; and the
     * ground of the Nether and the End.
     *
     * <p>Left out although the generator lays them: sandstone, terracotta, snow blocks and ice, which the game's
     * villages, wells and igloos are built of; ores, which are a deposit and not ground; soul sand and magma, which
     * templates place for what they do. Farmland and paths are soil somebody worked, and count as worked.
     */
    public static boolean isCarriedTerrain(BlockState state) {
        return state.is(CARRIED_TERRAIN);
    }

    /** Wood as it grows, leaves, and every plant, mushroom and vine: what a tree, a bush or driftwood is made of. */
    public static boolean isGrowth(BlockState state) {
        return isTimber(state) || state.is(BlockTags.LEAVES) || state.getBlock() instanceof VegetationBlock
                || state.is(Blocks.VINE) || state.is(Blocks.RED_MUSHROOM_BLOCK) || state.is(Blocks.BROWN_MUSHROOM_BLOCK)
                || state.is(Blocks.BEE_NEST) || state.is(Blocks.MOSS_CARPET) || state.is(Blocks.PALE_MOSS_CARPET)
                || state.is(Blocks.COCOA) || state.is(Blocks.BAMBOO) || state.is(Blocks.SUGAR_CANE) || state.is(Blocks.CACTUS);
    }

    private static boolean isTimber(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(Blocks.MUSHROOM_STEM) || state.is(Blocks.MANGROVE_ROOTS);
    }
}
