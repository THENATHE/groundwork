package com.thenathe.groundwork.grounding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GroundCensusTest {
    @BeforeAll
    static void startTheBlockRegistry() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static GroundCensus mixed() {
        BlockState snowyGrass = Blocks.GRASS_BLOCK.defaultBlockState().setValue(BlockStateProperties.SNOWY, true);
        return GroundCensus.uniform(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Blocks.STONE.defaultBlockState(), false)
                .with(3, snowyGrass, Blocks.DIRT.defaultBlockState(), false)
                .with(9, Blocks.GRAVEL.defaultBlockState(), Blocks.CLAY.defaultBlockState(), true)
                .with(15, Blocks.SAND.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState(), true);
    }

    @Test
    void aSavedCensusReadsBackProbeForProbe() {
        GroundCensus census = mixed();
        JsonElement saved = GroundCensus.CODEC.encodeStart(JsonOps.INSTANCE, census).getOrThrow();
        GroundCensus back = GroundCensus.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        for (int probe = 0; probe < GroundCensus.PROBES; probe++) {
            assertEquals(census.top(probe), back.top(probe), "top " + probe);
            assertEquals(census.under(probe), back.under(probe), "under " + probe);
            assertEquals(census.rock(probe), back.rock(probe), "rock " + probe);
            assertEquals(census.isWet(probe), back.isWet(probe), "wet " + probe);
        }
    }

    @Test
    void eachDifferentBlockIsSavedOnce() {
        JsonObject saved = GroundCensus.CODEC.encodeStart(JsonOps.INSTANCE, mixed()).getOrThrow().getAsJsonObject();
        // grass, snowy grass, gravel, sand, dirt, clay, sandstone, stone
        assertEquals(8, saved.getAsJsonArray("blocks").size());
    }

    @Test
    void aCensusCutShortIsRefusedNotHalfRead() {
        JsonObject saved = GroundCensus.CODEC.encodeStart(JsonOps.INSTANCE, mixed()).getOrThrow().getAsJsonObject();
        saved.getAsJsonArray("probes").remove(0);
        DataResult<GroundCensus> result = GroundCensus.CODEC.parse(JsonOps.INSTANCE, saved);
        assertTrue(result.isError());
    }

    @Test
    void aCensusNamingABlockItDoesNotListIsRefused() {
        JsonObject saved = GroundCensus.CODEC.encodeStart(JsonOps.INSTANCE, mixed()).getOrThrow().getAsJsonObject();
        saved.getAsJsonArray("blocks").remove(7);
        assertTrue(GroundCensus.CODEC.parse(JsonOps.INSTANCE, saved).isError());
        assertFalse(GroundCensus.CODEC.parse(JsonOps.INSTANCE, GroundCensus.CODEC.encodeStart(JsonOps.INSTANCE, mixed()).getOrThrow()).isError());
    }
}
