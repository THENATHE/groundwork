package com.thenathe.groundwork.entrance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.api.SurfacePart;
import com.thenathe.groundwork.api.SurfaceParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class SurfacePartIndexTest {
    private static final Identifier STRONGHOLD = Identifier.parse("minecraft:stronghold");

    private static SurfacePartIndex index(String name) {
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("groundwork_test", name));
        return SurfacePartIndex.of(dimension);
    }

    private static SurfacePart part(int chunkX, int chunkZ, int x, int z) {
        return new SurfacePart(Identifier.parse("groundwork:entrance/stronghold"), STRONGHOLD, new ChunkPos(chunkX, chunkZ),
                new BlockPos(chunkX * 16 + 8, 20, chunkZ * 16 + 8), new BoundingBox(x, 70, z, x + 24, 91, z + 24),
                new BlockPos(x + 12, 71, z + 22), Direction.SOUTH, Identifier.parse("groundwork:entrance/stronghold/castle"));
    }

    @Test
    void aPartIsFoundByItsStructureStartAndByArea() {
        SurfacePartIndex index = index("find");
        SurfacePart castle = part(3, 4, 100, 200);
        index.add(castle);
        index.add(part(40, 40, 900, 900));
        assertEquals(castle, index.find(STRONGHOLD, new ChunkPos(3, 4)).orElseThrow());
        assertTrue(index.find(STRONGHOLD, new ChunkPos(3, 5)).isEmpty());
        assertTrue(index.find(Identifier.parse("minecraft:mineshaft"), new ChunkPos(3, 4)).isEmpty());
        assertEquals(2, index.all().size());
        // The y range of the asked area does not matter.
        assertEquals(1, index.within(new BoundingBox(120, -64, 220, 121, -60, 221)).size());
        assertEquals(1, index.within(new BoundingBox(0, 0, 0, 100, 0, 200)).size(), "touching the edge counts");
        assertTrue(index.within(new BoundingBox(0, 0, 0, 99, 0, 199)).isEmpty());
    }

    @Test
    void theRevisionGrowsOnlyWhenSomethingIsAdded() {
        SurfacePartIndex index = index("revision");
        long before = index.revision();
        index.add(part(1, 1, 0, 0));
        assertEquals(before + 1, index.revision());
        // A chunk loaded again reports its part again; that is not news.
        index.add(part(1, 1, 0, 0));
        assertEquals(before + 1, index.revision());
        assertEquals(1, index.all().size());
    }

    @Test
    void theApproachIsTheBlockOutsideTheDoor() {
        SurfacePart castle = part(3, 4, 100, 200);
        assertEquals(castle.door().south(), castle.approach());
        assertEquals(2, SurfaceParts.API_VERSION);
    }
}
