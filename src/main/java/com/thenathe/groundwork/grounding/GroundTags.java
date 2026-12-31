package com.thenathe.groundwork.grounding;

import com.thenathe.groundwork.Groundwork;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** The block tags a data pack uses to steer grounding. All of them live under {@code groundwork:grounding/}. */
public final class GroundTags {
    /** Blocks a structure brings as the surface of its ground: grass, sand, gravel. */
    public static final TagKey<Block> SURFACE_SOIL = tag("surface_soil");
    /** Blocks a structure brings as the earth under that surface: the dirts. */
    public static final TagKey<Block> UNDER_SOIL = tag("under_soil");
    /** Trodden path blocks, which have a setting of their own. */
    public static final TagKey<Block> WALKWAYS = tag("walkways");
    /** Never changed and never cleared away, whatever the other tags say. */
    public static final TagKey<Block> KEPT = tag("kept");
    /** Natural blocks the terrain around a structure may lend it. */
    public static final TagKey<Block> LOCAL_GROUND = tag("local_ground");

    private GroundTags() {
    }

    /** True for a block grounding may change when a structure placed it. */
    public static boolean isStructureSoil(BlockState state) {
        return (state.is(SURFACE_SOIL) || state.is(UNDER_SOIL) || state.is(WALKWAYS)) && !state.is(KEPT);
    }

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "grounding/" + name));
    }
}
