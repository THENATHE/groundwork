package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.Groundwork;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Tells the ground the world generator made from blocks that somebody built. */
final class NaturalBlocks {
    static final TagKey<Block> TUNNEL_TERRAIN = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance/tunnel_terrain"));

    private NaturalBlocks() {
    }

    /**
     * True for stone, earth, ores and the like: what a tunnel may line without touching a structure's own blocks.
     * The list is the block tag {@code groundwork:entrance/tunnel_terrain}, so a pack can add its own underground.
     */
    static boolean isTerrain(BlockState state) {
        return state.is(TUNNEL_TERRAIN);
    }

    /** True for trees, giant mushrooms and other growth that stands tall enough to lean on a wall. */
    static boolean isTallGrowth(BlockState state) {
        return isTrunk(state) || state.is(BlockTags.LEAVES) || state.is(Blocks.BROWN_MUSHROOM_BLOCK) || state.is(Blocks.RED_MUSHROOM_BLOCK)
                || state.is(Blocks.VINE) || state.is(Blocks.BEE_NEST) || state.is(Blocks.COCOA) || state.is(Blocks.BAMBOO);
    }

    /** True for what a tree or giant mushroom stands on: taking these away takes the growth they carry with them. */
    static boolean isTrunk(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(Blocks.MUSHROOM_STEM) || state.is(Blocks.MANGROVE_ROOTS);
    }
}
