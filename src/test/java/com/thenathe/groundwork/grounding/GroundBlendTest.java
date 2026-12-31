package com.thenathe.groundwork.grounding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GroundBlendTest {
    @BeforeAll
    static void startTheBlockRegistry() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static BlockState state(Block block) {
        return block.defaultBlockState();
    }

    @Test
    void theRollsAreDealtOutInProportionCommonestFirst() {
        GroundBlend.Weights weights = new GroundBlend.Weights();
        weights.add(state(Blocks.COARSE_DIRT), 1);
        weights.add(state(Blocks.DIRT_PATH), 5);
        weights.add(state(Blocks.ROOTED_DIRT), 2);
        GroundBlend blend = weights.blend(0.0, false);

        assertEquals(3, blend.kinds());
        assertSame(state(Blocks.DIRT_PATH), blend.kind(0));
        assertSame(state(Blocks.ROOTED_DIRT), blend.kind(1));
        assertSame(state(Blocks.COARSE_DIRT), blend.kind(2));
        assertEquals(160, blend.rolls(0));
        assertEquals(64, blend.rolls(1));
        assertEquals(32, blend.rolls(2));
        // Each kind has one unbroken run of rolls, in order.
        assertSame(state(Blocks.DIRT_PATH), blend.pick(0));
        assertSame(state(Blocks.DIRT_PATH), blend.pick(159));
        assertSame(state(Blocks.ROOTED_DIRT), blend.pick(160));
        assertSame(state(Blocks.ROOTED_DIRT), blend.pick(223));
        assertSame(state(Blocks.COARSE_DIRT), blend.pick(224));
        assertSame(state(Blocks.COARSE_DIRT), blend.pick(255));
    }

    @Test
    void everyRollPicksSomethingWhenSharesDoNotDivideEvenly() {
        GroundBlend.Weights weights = new GroundBlend.Weights();
        weights.add(state(Blocks.SAND), 1);
        weights.add(state(Blocks.GRAVEL), 1);
        weights.add(state(Blocks.CLAY), 1);
        GroundBlend blend = weights.blend(0.0, false);
        int rolls = 0;
        for (int kind = 0; kind < blend.kinds(); kind++) {
            // A third of 256 is 85 and a bit.
            assertEquals(85.5, blend.rolls(kind), 0.5);
            rolls += blend.rolls(kind);
        }
        assertEquals(256, rolls);
    }

    @Test
    void aStrayBlockIsLeftOutAndALoneBlockTakesEveryRoll() {
        GroundBlend.Weights street = new GroundBlend.Weights();
        street.add(state(Blocks.SMOOTH_SANDSTONE), 95);
        street.add(state(Blocks.TERRACOTTA), 5);
        GroundBlend blend = street.blend(0.125, false);
        assertEquals(1, blend.kinds());
        assertEquals(256, blend.rolls(0));
        for (int roll = 0; roll < 256; roll++) {
            assertSame(state(Blocks.SMOOTH_SANDSTONE), blend.pick(roll));
        }
        assertFalse(new GroundBlend.Weights().blend(0.125, false).isKnown());
    }
}
