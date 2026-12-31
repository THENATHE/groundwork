package com.thenathe.groundwork.grounding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LocalGroundTest {
    private static final long SEED = 3034L;
    private static Set<Block> lendable;

    @BeforeAll
    static void startTheBlockRegistry() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Tags are not loaded in a unit test; this stands in for #groundwork:grounding/local_ground.
        lendable = Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.SAND, Blocks.RED_SAND,
                Blocks.GRAVEL, Blocks.SNOW_BLOCK, Blocks.TERRACOTTA, Blocks.MUD, Blocks.CLAY);
    }

    private static BlockState state(Block block) {
        return block.defaultBlockState();
    }

    private static GroundCensus land(Block top, Block under, Block rock) {
        return GroundCensus.uniform(state(top), state(under), state(rock), false);
    }

    private static LocalGround.Survey survey() {
        return new LocalGround.Survey(state -> lendable.contains(state.getBlock()));
    }

    /** The same census in all nine chunks. */
    private static LocalGround everywhere(GroundCensus census) {
        LocalGround.Survey survey = survey();
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                survey.add(census, (2 - Math.abs(dx)) * (2 - Math.abs(dz)));
            }
        }
        return survey.conclude(SEED, 0.0625, false);
    }

    private static Map<Block, Integer> count(LocalGround ground, GroundBlend blend) {
        Map<Block, Integer> counts = new HashMap<>();
        for (int x = 0; x < 256; x++) {
            for (int z = 0; z < 256; z++) {
                counts.merge(ground.pick(blend, x, 70, z).getBlock(), 1, Integer::sum);
            }
        }
        return counts;
    }

    @Test
    void theKernelAddsUpToItsFullWeight() {
        int weight = 0;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                weight += GroundCensus.PROBES * (2 - Math.abs(dx)) * (2 - Math.abs(dz));
            }
        }
        assertEquals(LocalGround.FULL_WEIGHT, weight);
        assertEquals(256, weight);
    }

    @Test
    void aDesertLendsSandAllTheWayDown() {
        LocalGround desert = everywhere(land(Blocks.SAND, Blocks.SAND, Blocks.SANDSTONE));
        assertEquals(state(Blocks.SAND), desert.surfaceAt(3, 70, 9));
        assertEquals(state(Blocks.SAND), desert.fillAt(3, 69, 9));
        assertEquals(state(Blocks.SANDSTONE), desert.rockAt(60));
        assertFalse(desert.waterNearby());
        assertFalse(desert.bed().isKnown());
        assertEquals(state(Blocks.GRAVEL), desert.bedAt(3, 40, 9));
    }

    @Test
    void grasslandLendsGrassOverDirt() {
        LocalGround plains = everywhere(land(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE));
        assertEquals(state(Blocks.GRASS_BLOCK), plains.cover().commonest());
        assertEquals(1, plains.cover().kinds());
        assertEquals(state(Blocks.DIRT), plains.body().commonest());
    }

    @Test
    void aMixedForestFloorComesOutInItsProportions() {
        GroundCensus forest = land(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE);
        for (int probe = 0; probe < 6; probe++) {
            forest.with(probe, state(probe < 4 ? Blocks.PODZOL : Blocks.COARSE_DIRT), state(Blocks.DIRT), false);
        }
        LocalGround ground = everywhere(forest);
        assertEquals(3, ground.cover().kinds());
        assertEquals(state(Blocks.GRASS_BLOCK), ground.cover().commonest());
        Map<Block, Integer> counts = count(ground, ground.cover());
        // 10, 4 and 2 probes of 16 over 65,536 columns. They come in patches of about sixteen, so the rarest block is
        // some 500 patches, which chance moves by a twentieth or so; each is asked to be within an eighth of its share.
        assertEquals(40960, counts.get(Blocks.GRASS_BLOCK), 5120);
        assertEquals(16384, counts.get(Blocks.PODZOL), 2048);
        assertEquals(8192, counts.get(Blocks.COARSE_DIRT), 1024);
    }

    @Test
    void aRareBlockStaysOutOfTheMixAndSingleKeepsOnlyTheCommonest() {
        GroundCensus plains = land(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE);
        // One probe in the chunk's corner neighbour only: 1 part in 256.
        LocalGround.Survey survey = survey();
        survey.add(plains, 4);
        survey.add(land(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE).with(0, state(Blocks.GRAVEL), state(Blocks.DIRT), false), 1);
        assertEquals(1, survey.conclude(SEED, 0.0625, false).cover().kinds());

        GroundCensus half = land(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE);
        for (int probe = 0; probe < 7; probe++) {
            half.with(probe, state(Blocks.PODZOL), state(Blocks.DIRT), false);
        }
        LocalGround.Survey mixed = survey();
        mixed.add(half, 4);
        assertEquals(2, mixed.conclude(SEED, 0.0625, false).cover().kinds());
        LocalGround.Survey single = survey();
        single.add(half, 4);
        LocalGround ground = single.conclude(SEED, 0.0625, true);
        assertEquals(1, ground.cover().kinds());
        assertEquals(state(Blocks.GRASS_BLOCK), ground.cover().commonest());
    }

    @Test
    void bareStoneGivesNoAnswerButStillFillsWithRock() {
        LocalGround peak = everywhere(land(Blocks.STONE, Blocks.STONE, Blocks.STONE));
        assertFalse(peak.cover().isKnown());
        assertFalse(peak.body().isKnown());
        assertEquals(state(Blocks.STONE), peak.surfaceAt(0, 120, 0));
        assertEquals(state(Blocks.STONE), peak.fillAt(0, 119, 0));
    }

    @Test
    void aPocketOfSoilOnARockFaceIsNotTheGroundOfThePlace() {
        // Two grass probes among stone: under the least evidence, and under a quarter of the dry land.
        GroundCensus cliff = land(Blocks.STONE, Blocks.STONE, Blocks.STONE);
        cliff.with(0, state(Blocks.GRASS_BLOCK), state(Blocks.DIRT), false).with(1, state(Blocks.GRASS_BLOCK), state(Blocks.DIRT), false);
        LocalGround.Survey survey = survey();
        survey.add(cliff, 4);
        assertFalse(survey.conclude(SEED, 0.0625, false).cover().isKnown());
        // The same two probes on an islet in the sea are all the dry land there is, and count.
        GroundCensus islet = GroundCensus.uniform(state(Blocks.GRAVEL), state(Blocks.GRAVEL), state(Blocks.STONE), true);
        for (int probe = 0; probe < 3; probe++) {
            islet.with(probe, state(Blocks.GRASS_BLOCK), state(Blocks.DIRT), false);
        }
        LocalGround.Survey sea = survey();
        sea.add(islet, 4);
        LocalGround ground = sea.conclude(SEED, 0.0625, false);
        assertEquals(state(Blocks.GRASS_BLOCK), ground.cover().commonest());
        assertEquals(state(Blocks.GRAVEL), ground.bed().commonest());
        assertTrue(ground.waterNearby());
    }

    @Test
    void openSeaKnowsItsBedAndNoCover() {
        LocalGround sea = everywhere(GroundCensus.uniform(state(Blocks.SAND), state(Blocks.SAND), state(Blocks.STONE), true));
        assertFalse(sea.cover().isKnown());
        assertEquals(state(Blocks.SAND), sea.bedAt(5, 40, 5));
        assertEquals(state(Blocks.STONE), sea.surfaceAt(5, 40, 5));
    }

    @Test
    void noCensusAtAllFallsBackToStoneAndDeepslate() {
        LocalGround nothing = survey().conclude(SEED, 0.0625, false);
        assertFalse(nothing.cover().isKnown());
        assertEquals(state(Blocks.STONE), nothing.fillAt(0, 64, 0));
        assertEquals(state(Blocks.DEEPSLATE), nothing.fillAt(0, -20, 0));
    }

    @Test
    void theOrderChunksAreCountedInDoesNotMatter() {
        GroundCensus sand = land(Blocks.SAND, Blocks.SAND, Blocks.SANDSTONE);
        GroundCensus grass = land(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE);
        LocalGround.Survey oneWay = survey();
        oneWay.add(sand, 2);
        oneWay.add(grass, 2);
        LocalGround.Survey otherWay = survey();
        otherWay.add(grass, 2);
        otherWay.add(sand, 2);
        LocalGround first = oneWay.conclude(SEED, 0.0625, false);
        LocalGround second = otherWay.conclude(SEED, 0.0625, false);
        assertEquals(first.cover().commonest(), second.cover().commonest());
        for (int x = -40; x < 40; x++) {
            assertEquals(first.surfaceAt(x, 64, 3 * x), second.surfaceAt(x, 64, 3 * x));
        }
    }

    @Test
    void fallingBlocksHaveAFirmStandIn() {
        LocalGround desert = everywhere(land(Blocks.SAND, Blocks.SAND, Blocks.SANDSTONE));
        assertEquals(state(Blocks.SANDSTONE), desert.firm(state(Blocks.SAND), 64));
        assertEquals(state(Blocks.RED_SANDSTONE), desert.firm(state(Blocks.RED_SAND), 64));
        assertEquals(state(Blocks.STONE), desert.firm(state(Blocks.GRAVEL), 64));
        assertEquals(state(Blocks.DIRT), desert.firm(state(Blocks.DIRT), 64));
    }

    @Test
    void walkwaysTakeThePackedFormOfTheGround() {
        assertEquals(state(Blocks.SANDSTONE), SoilDresser.trodden(state(Blocks.SAND)));
        assertEquals(state(Blocks.RED_SANDSTONE), SoilDresser.trodden(state(Blocks.RED_SAND)));
        assertEquals(state(Blocks.PACKED_MUD), SoilDresser.trodden(state(Blocks.MUD)));
        assertEquals(state(Blocks.SNOW_BLOCK), SoilDresser.trodden(state(Blocks.SNOW_BLOCK)));
        assertEquals(state(Blocks.TERRACOTTA), SoilDresser.trodden(state(Blocks.TERRACOTTA)));
    }
}
