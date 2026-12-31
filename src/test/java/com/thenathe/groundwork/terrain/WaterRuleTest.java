package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.config.GroundworkSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

class WaterRuleTest {
    private static final Land.Settings SETTINGS = Land.settings();
    /** A tower 7 by 13 with its floor one block above the water line. */
    private static final PieceShape TOWER = Land.house(0, 0, 0, 7, 13, Land.WATER_LINE + 1);
    /** A shore running north to south: land from x = 3 eastwards, a lake four deep to the west. */
    private static final NaturalGround SHORE = Land.withWater((x, z) -> x < 3 ? Land.WATER_LINE - 4 : Land.WATER_LINE + 1);

    /** Water forty deep with no land anywhere. */
    private static final NaturalGround OPEN_SEA = Land.withWater((x, z) -> Land.WATER_LINE - 40);

    /** A lake two deep with the tower standing in it, and land from the given x eastwards. */
    private static NaturalGround shallows(int landFromX) {
        return Land.withWater((x, z) -> x < landFromX ? Land.WATER_LINE - 2 : Land.WATER_LINE + 1);
    }

    private static PieceShape islandTower(int sizeX, int sizeZ) {
        return Land.house(0, 0, 0, sizeX, sizeZ, Land.WATER_LINE);
    }

    private static WaterRule.Standing standing(PieceShape piece, NaturalGround ground) {
        return WaterRule.standing(piece, ground);
    }

    @Test
    void strayedOrMeantForWater() {
        // Most of its floor on land.
        assertEquals(WaterRule.Standing.STRAYED, standing(TOWER, SHORE));
        // In water two deep, with four blocks of water between it and the shore.
        assertEquals(WaterRule.Standing.STRAYED, standing(islandTower(7, 13), shallows(11)));
        // A hut on four posts.
        List<Rect> posts = List.of(new Rect(0, 0, 0, 0), new Rect(6, 0, 6, 0), new Rect(0, 6, 0, 6), new Rect(6, 6, 6, 6));
        PieceShape hut = new PieceShape(0, new Box(0, 62, 0, 6, 70, 6), posts, 49, Land.WATER_LINE, true, false, false);
        assertEquals(WaterRule.Standing.MEANT_FOR_WATER, standing(hut, shallows(11)));
        // The same hut far from any water is a building on dry land.
        assertEquals(WaterRule.Standing.DRY, standing(hut, Land.flat(64)));
        // A boat hull, wherever it lies.
        PieceShape boat = new PieceShape(0, TOWER.box(), TOWER.groundFloor(), 91, Land.WATER_LINE, true, true, false);
        assertEquals(WaterRule.Standing.MEANT_FOR_WATER, standing(boat, shallows(11)));
        // A solid house is a land building however deep the water under it and however far the shore: five deep
        // beside the shore, shallow water ten blocks out, the open sea.
        assertEquals(WaterRule.Standing.STRAYED,
                standing(islandTower(7, 13), Land.withWater((x, z) -> x < 9 ? Land.WATER_LINE - 5 : Land.WATER_LINE + 1)));
        assertEquals(WaterRule.Standing.STRAYED, standing(islandTower(7, 13), shallows(17)));
        assertEquals(WaterRule.Standing.STRAYED, standing(islandTower(7, 13), OPEN_SEA));
        // The hut on posts and the boat stay meant for water out there.
        assertEquals(WaterRule.Standing.MEANT_FOR_WATER, standing(hut, OPEN_SEA));
        assertEquals(WaterRule.Standing.MEANT_FOR_WATER, standing(boat, OPEN_SEA));
        // A floor under the water.
        assertEquals(WaterRule.Standing.MEANT_FOR_WATER, standing(Land.house(0, 0, 0, 7, 13, Land.WATER_LINE - 2), SHORE));
        // Dry land.
        assertEquals(WaterRule.Standing.DRY, standing(TOWER, Land.flat(64)));
    }

    @Test
    void aFootingStaysUnderTheFloorAndTheBlockAroundIt() {
        StructureShape structure = Land.structure(true, SETTINGS, SHORE, TOWER);
        Building tower = structure.buildings().getFirst();
        assertTrue(tower.footings());
        assertNull(tower.shoreJoin());
        TerrainShape terrain = Land.terrain(SHORE, structure);
        int footings = 0;
        for (int[] column : Land.columns(-30, -30, 2, 42)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            if (!tower.onPad(column[0], column[1])) {
                // Beyond the footing only its doorstep and the slope from it into the lake.
                boolean nearBy = TOWER.floorDistanceSquared(column[0], column[1]) <= 8 * 8;
                assertTrue(!shaped.changesBlocks() || nearBy && shaped.top() <= TOWER.level(), "water changed at " + column[0] + ", " + column[1]);
                continue;
            }
            footings++;
            assertTrue(shaped.replacesWater());
            assertEquals(TOWER.level(), shaped.top());
            // A whole column from the lake bed up.
            assertEquals(Land.WATER_LINE - 4 + 1, shaped.solidFrom());
        }
        assertEquals(4 * 15, footings);
    }

    @Test
    void aBaseGoesDownToTheBedHoweverDeep() {
        // A single structure, which no layout can move, in the open sea: deeper than any fill limit.
        PieceShape piece = islandTower(7, 13);
        StructureShape structure = Land.structure(false, SETTINGS, OPEN_SEA, piece);
        Building tower = structure.buildings().getFirst();
        assertTrue(tower.footings());
        assertNull(tower.shoreJoin());
        TerrainShape terrain = Land.terrain(OPEN_SEA, structure);
        int base = 0;
        for (int[] column : Land.columns(-30, -30, 40, 45)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            if (!tower.onPad(column[0], column[1])) {
                // Around the base only the small rise at the surface: nothing of the deep is filled in.
                assertTrue(!shaped.changesBlocks() || shaped.top() >= Land.WATER_LINE - 4, "deep water filled at " + column[0] + ", " + column[1]);
                assertTrue(!shaped.changesBlocks() || piece.floorDistanceSquared(column[0], column[1]) <= 8 * 8, "far out at " + column[0] + ", " + column[1]);
                continue;
            }
            base++;
            assertTrue(shaped.replacesWater());
            assertEquals(piece.level(), shaped.top());
            // A whole column: every block from the bed to the level, none left as water.
            assertEquals(Land.WATER_LINE - 40 + 1, shaped.solidFrom());
            for (int y = shaped.solidFrom(); y <= shaped.top(); y++) {
                assertTrue(shaped.solidAt(y));
            }
        }
        // The ground floor and one block around it, solid: nine by fifteen, never a wall one block thick.
        assertEquals(9 * 15, base);
    }

    @Test
    void oneDeepColumnNoLongerCostsABuildingItsFooting() {
        NaturalGround ground = Land.withWater((x, z) -> x == 0 && z == 5 ? Land.WATER_LINE - 9 : x < 3 ? Land.WATER_LINE - 4 : Land.WATER_LINE + 1);
        StructureShape structure = Land.structure(true, SETTINGS, ground, TOWER);
        assertTrue(structure.buildings().getFirst().footings());
        TerrainShape terrain = Land.terrain(ground, structure);
        assertTrue(terrain.column(0, 5).replacesWater());
        assertEquals(Land.WATER_LINE - 9 + 1, terrain.column(0, 5).solidFrom());
        // Nor is a deep column in the block around the floor left out.
        NaturalGround deepBeside = Land.withWater((x, z) -> x == -1 && z == 5 ? Land.WATER_LINE - 20 : x < 3 ? Land.WATER_LINE - 4 : Land.WATER_LINE + 1);
        TerrainShape skirt = Land.terrain(deepBeside, Land.structure(true, SETTINGS, deepBeside, TOWER));
        assertEquals(Land.WATER_LINE - 20 + 1, skirt.column(-1, 5).solidFrom());
        assertTrue(skirt.column(-1, 6).replacesWater());
    }

    @Test
    void withFootingsSwitchedOffNoWaterIsChanged() {
        Land.Settings never = Land.settings().waterFootings(GroundworkSettings.WaterFootings.NEVER, 8);
        for (NaturalGround ground : List.of(SHORE, shallows(11), OPEN_SEA)) {
            PieceShape piece = ground == SHORE ? TOWER : islandTower(7, 13);
            TerrainShape terrain = Land.terrain(ground, Land.structure(true, never, ground, piece));
            for (int[] column : Land.columns(-30, -30, 40, 42)) {
                if (ground.at(column[0], column[1]).isWet()) {
                    assertFalse(terrain.column(column[0], column[1]).changesBlocks());
                }
            }
        }
    }

    @Test
    void theFootingDepthIsLoadedAndNotRead() {
        // It used to be the deepest water a footing was built in, and 0 meant none at all.
        for (int depth : new int[]{0, 4, 16}) {
            Land.Settings settings = Land.settings().waterFootings(GroundworkSettings.WaterFootings.FOOTPRINT, depth);
            StructureShape structure = Land.structure(false, settings, OPEN_SEA, islandTower(7, 13));
            assertTrue(structure.buildings().getFirst().footings());
            assertTrue(Land.terrain(OPEN_SEA, structure).column(3, 6).replacesWater());
        }
    }

    @Test
    void aStructureThatBelongsInTheWaterKeepsAllOfIt() {
        // A swamp hut rebuilt with a solid floor: on the shore, in the shallows and in the open sea.
        for (NaturalGround ground : List.of(SHORE, shallows(11), OPEN_SEA)) {
            PieceShape piece = ground == SHORE ? TOWER : islandTower(7, 13);
            StructureShape structure = Land.waterStructure(SETTINGS, ground, piece);
            Building hut = structure.buildings().getFirst();
            assertFalse(hut.footings());
            assertNull(hut.shoreJoin());
            TerrainShape terrain = Land.terrain(ground, structure);
            for (int[] column : Land.columns(-30, -30, 40, 42)) {
                if (ground.at(column[0], column[1]).isWet()) {
                    assertFalse(terrain.column(column[0], column[1]).changesBlocks());
                }
            }
        }
        // Its dry half is still shaped.
        assertTrue(Land.terrain(SHORE, Land.waterStructure(SETTINGS, SHORE, TOWER)).column(5, 5).changesBlocks());
    }

    @Test
    void whatIsMeantForWaterKeepsItInDeepWaterToo() {
        List<Rect> posts = List.of(new Rect(0, 0, 0, 0), new Rect(6, 0, 6, 0), new Rect(0, 6, 0, 6), new Rect(6, 6, 6, 6));
        PieceShape hut = new PieceShape(0, new Box(0, 62, 0, 6, 70, 6), posts, 49, Land.WATER_LINE, true, false, false);
        PieceShape boat = new PieceShape(0, TOWER.box(), TOWER.groundFloor(), 91, Land.WATER_LINE, true, true, false);
        PieceShape sunken = Land.house(0, 0, 0, 7, 13, Land.WATER_LINE - 12);
        for (PieceShape piece : List.of(hut, boat, sunken)) {
            StructureShape structure = Land.structure(false, SETTINGS, OPEN_SEA, piece);
            assertTrue(structure.buildings().isEmpty());
            assertEquals(List.of(piece.box()), structure.keptBoxes());
            TerrainShape terrain = Land.terrain(OPEN_SEA, structure);
            for (int[] column : Land.columns(-12, -12, 20, 26)) {
                assertFalse(terrain.column(column[0], column[1]).changesBlocks(), "column " + column[0] + ", " + column[1]);
            }
        }
    }

    @Test
    void waterUnderEavesAndInAYardIsLeftAlone() {
        // The lake reaches under the west eaves but not under the floor or the block around it.
        PieceShape house = Land.houseWithEaves(0, 0, 0, 9, 9, Land.WATER_LINE + 1, 3);
        NaturalGround ground = Land.withWater((x, z) -> x < -1 ? Land.WATER_LINE - 2 : Land.WATER_LINE + 1);
        TerrainShape terrain = Land.terrain(ground, Land.structure(true, SETTINGS, ground, house, Land.house(1, -20, 0, 9, 9, Land.WATER_LINE + 1)));
        for (int[] column : Land.columns(-40, -30, 30, 40)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            if (ground.at(column[0], column[1]).isWet() && !shaped.replacesWater()) {
                assertFalse(shaped.changesBlocks(), "water changed at " + column[0] + ", " + column[1]);
            }
        }
        assertFalse(terrain.column(-3, 4).changesBlocks());
    }

    @Test
    void anIslandBuildingIsJoinedToTheShoreByOneStrip() {
        for (int[] size : new int[][]{{7, 13}, {9, 13}}) {
            PieceShape piece = islandTower(size[0], size[1]);
            NaturalGround ground = shallows(size[0] + 4);
            StructureShape structure = Land.structure(true, SETTINGS, ground, piece);
            Building tower = structure.buildings().getFirst();
            assertTrue(tower.footings());
            ShoreJoin join = tower.shoreJoin();
            assertNotNull(join);
            int width = size[0] == 7 ? 3 : 5;
            TerrainShape terrain = Land.terrain(ground, structure);
            int strip = 0;
            for (int[] column : Land.columns(-30, -30, 50, 50)) {
                ColumnShape shaped = terrain.column(column[0], column[1]);
                if (tower.onPad(column[0], column[1]) || join.topAt(column[0], column[1]) == null || !shaped.changesBlocks()
                        || !ground.at(column[0], column[1]).isWet()) {
                    continue;
                }
                strip++;
                assertTrue(shaped.replacesWater());
                assertTrue(shaped.top() >= Land.WATER_LINE, "dry on top");
                assertTrue(piece.floorDistanceSquared(column[0], column[1]) <= 6 * 6);
            }
            // It runs east from the pad to the shore, three columns of water long.
            assertEquals(width * 3, strip);
            assertTrue(width <= size[0]);
            for (int x = size[0] + 1; x <= size[0] + 3; x++) {
                int across = 0;
                for (int z = -10; z < 30; z++) {
                    across += join.topAt(x, z) != null && terrain.column(x, z).replacesWater() ? 1 : 0;
                }
                assertEquals(width, across);
            }
        }
    }

    @Test
    void aStripWithOneColumnTooDeepIsNotMade() {
        PieceShape piece = islandTower(7, 13);
        NaturalGround ground = Land.withWater((x, z) -> x == 9 && z == 6 ? Land.WATER_LINE - 3 : x < 11 ? Land.WATER_LINE - 2 : Land.WATER_LINE + 1);
        StructureShape structure = Land.structure(true, SETTINGS, ground, piece);
        assertTrue(structure.buildings().getFirst().footings());
        assertNull(structure.buildings().getFirst().shoreJoin());
        // Nor with the join switched off, nor when the shore is further than the join reaches.
        Land.Settings never = Land.settings().shoreJoin(GroundworkSettings.ShoreJoin.NEVER, 6, 2);
        assertNull(Land.structure(true, never, shallows(11), piece).buildings().getFirst().shoreJoin());
        Land.Settings near = Land.settings().shoreJoin(GroundworkSettings.ShoreJoin.FALLBACK, 3, 2);
        Building outOfReach = Land.structure(true, near, shallows(11), piece).buildings().getFirst();
        assertTrue(outOfReach.footings());
        assertNull(outOfReach.shoreJoin());
    }

    @Test
    void aBuildingWithADryPadColumnGetsNoStrip() {
        // The shore touches the skirt at one corner.
        NaturalGround ground = Land.withWater((x, z) -> x == 7 && z == 13 ? Land.WATER_LINE + 1 : Land.WATER_LINE - 2);
        StructureShape structure = Land.structure(true, SETTINGS, ground, islandTower(7, 13));
        assertTrue(structure.buildings().getFirst().footings());
        assertNull(structure.buildings().getFirst().shoreJoin());
    }

    @Test
    void noCutLetsWaterIn() {
        // A floor below the water line on a bank beside the lake, and a pond up the hill beside another house.
        NaturalGround ground = (x, z) -> {
            if (x < -4) {
                return new NaturalHeights.Column(Land.WATER_LINE, Land.WATER_LINE - 3);
            }
            if (x >= 30 && x < 34 && z >= 0 && z < 6) {
                return new NaturalHeights.Column(74, 72);
            }
            return new NaturalHeights.Column(x < 14 ? 68 : 76, x < 14 ? 68 : 76);
        };
        TerrainShape terrain = Land.terrain(ground, Land.structure(true, SETTINGS, ground,
                Land.house(0, 0, 0, 9, 9, Land.WATER_LINE - 2), Land.house(1, 20, 0, 9, 9, 70)));
        int cuts = 0;
        for (int[] column : Land.columns(-30, -30, 60, 40)) {
            ColumnShape shaped = terrain.column(column[0], column[1]);
            if (!shaped.cut()) {
                continue;
            }
            cuts++;
            assertTrue(shaped.top() >= Land.WATER_LINE, "below the water line at " + column[0] + ", " + column[1]);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    NaturalHeights.Column neighbour = ground.at(column[0] + dx, column[1] + dz);
                    assertTrue(!neighbour.isWet() || shaped.top() >= neighbour.surface(), "water let in at " + column[0] + ", " + column[1]);
                }
            }
        }
        assertTrue(cuts > 100);
    }

    @Test
    void aPieceMeantForWaterKeepsEveryColumn() {
        // A boat lying off the shore beside a house whose bank reaches towards it.
        PieceShape house = Land.house(0, 4, 0, 9, 9, Land.WATER_LINE + 5);
        PieceShape boat = new PieceShape(1, new Box(-9, Land.WATER_LINE - 1, 0, -1, Land.WATER_LINE + 4, 4),
                List.of(new Rect(-9, 0, -1, 4)), 45, Land.WATER_LINE - 2, true, true, false);
        NaturalGround ground = Land.withWater((x, z) -> x < 1 ? Land.WATER_LINE - 3 : Land.WATER_LINE + 1);
        StructureShape structure = Land.structure(false, SETTINGS, ground, house, boat);
        assertEquals(1, structure.buildings().size());
        assertEquals(List.of(boat.box()), structure.keptBoxes());
        TerrainShape terrain = Land.terrain(ground, structure);
        for (int[] column : Land.columns(-10, -1, 0, 5)) {
            assertFalse(terrain.column(column[0], column[1]).changesBlocks(), "column " + column[0] + ", " + column[1]);
        }
        assertTrue(terrain.column(2, 4).raised());
    }
}
