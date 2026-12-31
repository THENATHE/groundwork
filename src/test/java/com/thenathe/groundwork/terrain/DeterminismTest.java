package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.config.GroundworkSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeterminismTest {
    private static final NaturalGround HILLS = Land.dry((x, z) -> 70 + (int) Math.round(6 * Math.sin(x / 9.0) + 5 * Math.cos(z / 7.0)));

    private static StructureShape village() {
        return Land.structure(1L, true, Land.settings(), HILLS, Land.house(0, 0, 0, 9, 9, 72), Land.house(1, 16, 2, 7, 11, 75),
                Land.house(2, 3, 18, 13, 9, 68));
    }

    private static StructureShape outpost() {
        return Land.structure(2L, false, Land.settings(), HILLS, Land.house(0, 34, 8, 9, 9, 78));
    }

    @Test
    void aColumnGetsTheSameAnswerWhicheverChunkAsks() {
        TerrainShape whole = TerrainShape.of(List.of(village(), outpost()), HILLS, Land.NOISE, Land.WORLD);
        TerrainShape otherOrder = TerrainShape.of(List.of(outpost(), village()), HILLS, Land.NOISE, Land.WORLD);
        int changed = 0;
        for (int chunkX = -3; chunkX <= 4; chunkX++) {
            for (int chunkZ = -3; chunkZ <= 4; chunkZ++) {
                Rect chunk = new Rect(chunkX * 16, chunkZ * 16, chunkX * 16 + 15, chunkZ * 16 + 15);
                // A neighbouring chunk sees the border columns through its own, differently narrowed, shape.
                TerrainShape here = whole.near(chunk);
                TerrainShape neighbour = otherOrder.near(chunk.grown(1));
                for (int[] column : Land.columns(chunk.minX(), chunk.minZ(), chunk.maxX(), chunk.maxZ())) {
                    ColumnShape expected = whole.column(column[0], column[1]);
                    assertEquals(expected, here.column(column[0], column[1]));
                    assertEquals(expected, neighbour.column(column[0], column[1]));
                    changed += expected.changesBlocks() ? 1 : 0;
                }
            }
        }
        assertTrue(changed > 1000);
    }

    @Test
    void aStructureIsMeasuredTheSameEveryTime() {
        StructureShape first = village();
        StructureShape second = village();
        assertEquals(first.sites().size(), second.sites().size());
        for (int i = 0; i < first.sites().size(); i++) {
            Site a = first.sites().get(i);
            Site b = second.sites().get(i);
            assertEquals(a.level(), b.level());
            assertEquals(a.marginWidth(), b.marginWidth());
            assertEquals(a.edgeDifference(), b.edgeDifference());
            assertEquals(a.fadeLength(), b.fadeLength());
            assertEquals(a.floorBounds(), b.floorBounds());
        }
    }

    @Test
    void aFadeEndsBeforeChunksStopHearingOfTheStructure() {
        // Buildings on ground 20 below their floors, which asks for the wide fade of 24 blocks. Columns further than
        // 128 blocks from the start chunk may never hear of the structure, so the fade is cut down to end before them.
        NaturalGround ground = Land.flat(50);
        int known = 15 + 128;
        for (int eastOfStartChunk : new int[]{100, 110, 120}) {
            PieceShape far = Land.house(0, eastOfStartChunk + 15 - 8, 0, 9, 9, 70);
            assertEquals(eastOfStartChunk, far.groundFloor().getFirst().maxX() - 15);
            StructureShape structure = Land.structure(false, Land.settings(), ground, far);
            Site site = structure.sites().getFirst();
            assertEquals(eastOfStartChunk == 100 ? 24.0 : 128 - eastOfStartChunk - 3, site.fadeLength());
            assertTrue(far.groundFloor().getFirst().maxX() + site.marginWidth() + 0.5 + site.fadeLength() <= known);
            TerrainShape terrain = Land.terrain(ground, structure);
            for (int[] column : Land.columns(known + 1, -40, known + 30, 50)) {
                assertEquals(50, terrain.surface(column[0], column[1]));
            }
            assertTrue(terrain.surface(far.groundFloor().getFirst().maxX() + 4, 4) > 50);
        }
        // Right at the edge there is no room for a fade at all: the building keeps its pad.
        StructureShape atTheEdge = Land.structure(false, Land.settings(), ground, Land.house(0, 132, 0, 9, 9, 70));
        assertEquals(1, atTheEdge.buildings().size());
        assertTrue(atTheEdge.sites().isEmpty());
        assertEquals(70, Land.terrain(ground, atTheEdge).surface(141, 4));
        assertEquals(50, Land.terrain(ground, atTheEdge).surface(143, 4));
    }

    @Test
    void referencesAreWidenedByTheReach() {
        GroundworkSettings.Terrain defaults = Land.settings().build();
        assertEquals(28, StructureShape.reach(defaults, null));
        assertEquals(36, StructureShape.reach(Land.settings().radii(32, 32).build(), null));
        assertEquals(11, StructureShape.reach(Land.settings().radii(4, 4).shoreJoin(GroundworkSettings.ShoreJoin.FALLBACK, 8, 2).build(), null));
        assertEquals(14, StructureShape.reach(defaults, 10));
    }
}
