package com.thenathe.groundwork.entrance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.groundwork.PositionMix;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The blocks a way down is built from, named in the entrance structure's file so a data pack can change them.
 *
 * @param wall    the lining of the well and the passage, mixed block by block; list a block twice to double its share
 * @param floor   the floor of the landing room and the passage, mixed the same way
 * @param stairs  the stair block on each side of the newel
 * @param landing the block on each corner of the stair
 * @param newel   the post the stair winds around
 * @param light   a wall torch of any kind
 * @param ladder  the ladder used where the passage meets the structure at another level
 */
public record ShaftStyle(List<BlockState> wall, List<BlockState> floor, BlockState stairs, BlockState landing, BlockState newel,
                         BlockState light, BlockState ladder) {
    private static final Codec<List<BlockState>> MIX = BlockState.CODEC.listOf(1, 64);
    private static final long SHAFT_BLOCK_SEED = PositionMix.seedFor("groundwork:shaft_blocks");

    public static final Codec<ShaftStyle> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            MIX.fieldOf("wall").forGetter(ShaftStyle::wall),
            MIX.fieldOf("floor").forGetter(ShaftStyle::floor),
            BlockState.CODEC.fieldOf("stairs").forGetter(ShaftStyle::stairs),
            BlockState.CODEC.fieldOf("landing").forGetter(ShaftStyle::landing),
            BlockState.CODEC.fieldOf("newel").forGetter(ShaftStyle::newel),
            BlockState.CODEC.optionalFieldOf("light", Blocks.WALL_TORCH.defaultBlockState()).forGetter(ShaftStyle::light),
            BlockState.CODEC.optionalFieldOf("ladder", Blocks.LADDER.defaultBlockState()).forGetter(ShaftStyle::ladder)
    ).apply(instance, ShaftStyle::new));

    public BlockState wallAt(int x, int y, int z) {
        return pick(this.wall, x, y, z);
    }

    public BlockState floorAt(int x, int y, int z) {
        return pick(this.floor, x, y, z);
    }

    /** The stair block rising towards the given side. */
    public BlockState stairsFacing(Direction rising) {
        return this.stairs.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? this.stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, rising) : this.stairs;
    }

    /** The torch on a wall, facing away from it. */
    public BlockState lightFacing(Direction facing) {
        return this.light.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? this.light.setValue(BlockStateProperties.HORIZONTAL_FACING, facing) : this.light;
    }

    public BlockState ladderFacing(Direction facing) {
        return this.ladder.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? this.ladder.setValue(BlockStateProperties.HORIZONTAL_FACING, facing) : this.ladder;
    }

    /** A fixed choice per position, so chunks agree and a rebuilt chunk looks the same. */
    private static BlockState pick(List<BlockState> states, int x, int y, int z) {
        return states.get(PositionMix.below(PositionMix.of(SHAFT_BLOCK_SEED, x, y, z), states.size()));
    }

    public static Direction direction(Side side) {
        return switch (side) {
            case NORTH -> Direction.NORTH;
            case EAST -> Direction.EAST;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
        };
    }

    public static Side side(Direction direction) {
        return switch (direction) {
            case EAST -> Side.EAST;
            case SOUTH -> Side.SOUTH;
            case WEST -> Side.WEST;
            default -> Side.NORTH;
        };
    }
}
