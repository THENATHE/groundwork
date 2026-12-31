package com.thenathe.groundwork.grounding;

import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.placement.PlacementWindow;
import com.thenathe.groundwork.terrain.NaturalGround;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dresses the soil a structure placed in the ground of the place it landed in.
 *
 * <p>Every block is settled on its own, from what it is and what lies on it:
 * <ul>
 *     <li>soil with water on it, or beside it under a block, takes the bed of the water nearby;</li>
 *     <li>surface soil (grass, sand, gravel) lying open takes the local cover, and the local body under a block;</li>
 *     <li>under soil (the dirts) takes the local body, open or not: bare earth stays earth where earth is what
 *     lies under the grass, and turns to sand where sand does;</li>
 *     <li>a walkway follows the {@code walkways} setting.</li>
 * </ul>
 * Where the place has no answer (rock, ice, open sea with no bed in sight) the block stays as built. Only blocks in
 * the placement window are read as soil, so the terrain and anything built later are never touched, and no block
 * depends on another's outcome: the order they are visited in does not matter.
 */
public final class SoilDresser {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    /** A stack of sugar cane, cactus or bamboo over soil is cleared at most this far up; taller is not a plant. */
    private static final int TALLEST_PLANT = 24;

    private SoilDresser() {
    }

    public static void dress(WorldGenLevel level, PlacementWindow window, LocalGround ground, NaturalGround heights,
                             GroundworkSettings.Grounding settings) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (LongIterator iterator = window.soilWrites().iterator(); iterator.hasNext(); ) {
            pos.set(iterator.nextLong());
            BlockState state = level.getBlockState(pos);
            if (!GroundTags.isStructureSoil(state)) {
                continue;
            }
            int x = pos.getX();
            int y = pos.getY();
            int z = pos.getZ();
            if (settings.depthLimit() >= 0 && y < heights.at(x, z).floor() - settings.depthLimit()) {
                continue;
            }
            BlockState above = level.getBlockState(beside.set(x, y + 1, z));
            BlockState below = level.getBlockState(beside.set(x, y - 1, z));
            BlockState dressed = dressed(level, ground, settings, state, above, pos, beside);
            if (settings.firmFallingBlocks() && dressed.getBlock() instanceof FallingBlock && FallingBlock.isFree(below)) {
                dressed = ground.firm(dressed, y);
            }
            if (dressed.getBlock() == state.getBlock()) {
                continue;
            }
            level.setBlock(pos, Block.updateFromNeighbourShapes(dressed, level, pos), Block.UPDATE_CLIENTS);
            if (settings.removeStrandedPlants()) {
                clearStranded(level, beside.set(x, y + 1, z));
            }
        }
    }

    private static BlockState dressed(WorldGenLevel level, LocalGround ground, GroundworkSettings.Grounding settings, BlockState state,
                                      BlockState above, BlockPos pos, BlockPos.MutableBlockPos beside) {
        boolean walkway = state.is(GroundTags.WALKWAYS);
        if (walkway && settings.walkways() == GroundworkSettings.Walkways.LEAVE) {
            return state;
        }
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        boolean covered = above.isSolidRender();
        if (above.getFluidState().is(FluidTags.WATER) || (covered && ground.waterNearby() && touchesWater(level, pos, beside))) {
            return ground.bed().isKnown() ? ground.pick(ground.bed(), x, y, z) : state;
        }
        if (covered || state.is(GroundTags.UNDER_SOIL)) {
            return ground.body().isKnown() ? ground.pick(ground.body(), x, y, z) : state;
        }
        if (!ground.cover().isKnown()) {
            return state;
        }
        if (!walkway) {
            return ground.pick(ground.cover(), x, y, z);
        }
        if (settings.walkways() == GroundworkSettings.Walkways.ALWAYS) {
            return ground.pick(ground.cover(), x, y, z);
        }
        // A trodden path is at home wherever the ground is something feet wear down to one.
        return ground.cover().commonest().is(BlockTags.TURNS_INTO_DIRT_PATH) ? state : trodden(ground.pick(ground.cover(), x, y, z));
    }

    /** What a walkway is made of on ground that does not wear down to a dirt path: the packed form of that ground. */
    static BlockState trodden(BlockState cover) {
        if (cover.is(Blocks.SAND)) {
            return Blocks.SANDSTONE.defaultBlockState();
        }
        if (cover.is(Blocks.RED_SAND)) {
            return Blocks.RED_SANDSTONE.defaultBlockState();
        }
        if (cover.is(Blocks.MUD)) {
            return Blocks.PACKED_MUD.defaultBlockState();
        }
        return cover.is(BlockTags.TURNS_INTO_DIRT_PATH) ? Blocks.DIRT_PATH.defaultBlockState() : cover;
    }

    private static boolean touchesWater(WorldGenLevel level, BlockPos pos, BlockPos.MutableBlockPos beside) {
        for (Direction side : SIDES) {
            if (level.getFluidState(beside.setWithOffset(pos, side)).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Takes away what stood on a block and cannot stand on what the block became: a flower on sand, a cactus on
     * grass. Whatever stood on that goes with it (the top of a tall flower, the rest of a cactus). Whole blocks,
     * blocks that hold data and anything tagged as kept are not plants and end the sweep.
     */
    private static void clearStranded(WorldGenLevel level, BlockPos.MutableBlockPos cursor) {
        for (int height = 0; height < TALLEST_PLANT; height++) {
            BlockState state = level.getBlockState(cursor);
            if (state.isAir() || state.isSolidRender() || state.hasBlockEntity() || state.is(GroundTags.KEPT)
                    || state.is(Blocks.WATER) || state.canSurvive(level, cursor)) {
                return;
            }
            level.setBlock(cursor, state.getFluidState().createLegacyBlock(), Block.UPDATE_CLIENTS);
            cursor.move(Direction.UP);
        }
    }
}
