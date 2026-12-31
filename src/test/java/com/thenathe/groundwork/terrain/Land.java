package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.config.GroundworkSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/** Made-up terrain, pieces and settings for the shaping tests. No game classes are involved. */
final class Land {
    static final int SEA_LEVEL = 63;
    /** The top block of the sea and of every made-up lake. */
    static final int WATER_LINE = SEA_LEVEL - 1;
    static final StructureShape.World WORLD = new StructureShape.World(-64, 319, SEA_LEVEL);
    static final OutlineNoise NOISE = new OutlineNoise(42L);

    private Land() {
    }

    static NaturalGround flat(int height) {
        return (x, z) -> new NaturalHeights.Column(height, height);
    }

    /** Dry ground at the given heights. */
    static NaturalGround dry(IntBinaryOperator height) {
        return (x, z) -> {
            int floor = height.applyAsInt(x, z);
            return new NaturalHeights.Column(floor, floor);
        };
    }

    /** Ground at the given heights with water standing up to the water line wherever it is lower. */
    static NaturalGround withWater(IntBinaryOperator height) {
        return (x, z) -> {
            int floor = height.applyAsInt(x, z);
            return new NaturalHeights.Column(Math.max(floor, WATER_LINE), floor);
        };
    }

    /** A solid house: its ground floor fills its box seen from above, and its box starts at its level. */
    static PieceShape house(int index, int minX, int minZ, int sizeX, int sizeZ, int level) {
        Rect floor = new Rect(minX, minZ, minX + sizeX - 1, minZ + sizeZ - 1);
        return new PieceShape(index, new Box(floor.minX(), level, floor.minZ(), floor.maxX(), level + 8, floor.maxZ()),
                List.of(floor), sizeX * sizeZ, level, true, false, false);
    }

    /** A house whose box reaches further than its ground floor on every side: eaves. */
    static PieceShape houseWithEaves(int index, int minX, int minZ, int sizeX, int sizeZ, int level, int eaves) {
        PieceShape house = house(index, minX, minZ, sizeX, sizeZ, level);
        Box box = house.box();
        return new PieceShape(index, new Box(box.minX() - eaves, box.minY(), box.minZ() - eaves, box.maxX() + eaves, box.maxY(), box.maxZ() + eaves),
                house.groundFloor(), house.occupiedColumns(), level, true, false, false);
    }

    static Settings settings() {
        return new Settings();
    }

    /** The default settings with single values changed. */
    static final class Settings {
        private int slopeRadius = 16;
        private int wideSlopeRadius = 24;
        private double roughness = 1.0;
        private boolean cutHills = true;
        private int maxFillHeight = 24;
        private int villageRadius = 6;
        private int bigStep = 8;
        private GroundworkSettings.WaterFootings waterFootings = GroundworkSettings.WaterFootings.FOOTPRINT;
        private int waterFootingDepth = 8;
        private GroundworkSettings.ShoreJoin shoreJoin = GroundworkSettings.ShoreJoin.FALLBACK;
        private int shoreJoinDistance = 6;
        private int shoreJoinDepth = 2;
        private int cliffHeight = 4;

        Settings radii(int slope, int wide) {
            this.slopeRadius = slope;
            this.wideSlopeRadius = wide;
            return this;
        }

        Settings roughness(double value) {
            this.roughness = value;
            return this;
        }

        Settings cutHills(boolean value) {
            this.cutHills = value;
            return this;
        }

        Settings maxFillHeight(int value) {
            this.maxFillHeight = value;
            return this;
        }

        Settings villageRadius(int value) {
            this.villageRadius = value;
            return this;
        }

        Settings bigStep(int value) {
            this.bigStep = value;
            return this;
        }

        Settings waterFootings(GroundworkSettings.WaterFootings mode, int depth) {
            this.waterFootings = mode;
            this.waterFootingDepth = depth;
            return this;
        }

        Settings shoreJoin(GroundworkSettings.ShoreJoin mode, int distance, int depth) {
            this.shoreJoin = mode;
            this.shoreJoinDistance = distance;
            this.shoreJoinDepth = depth;
            return this;
        }

        Settings cliffHeight(int value) {
            this.cliffHeight = value;
            return this;
        }

        GroundworkSettings.Terrain build() {
            return new GroundworkSettings.Terrain(true, this.slopeRadius, this.wideSlopeRadius, this.roughness, this.cutHills, this.maxFillHeight, 48,
                    true, this.villageRadius, 1.3, false, 6, this.bigStep, this.waterFootings, this.waterFootingDepth, this.shoreJoin,
                    this.shoreJoinDistance, this.shoreJoinDepth, this.cliffHeight);
        }
    }

    /** One structure whose start chunk is the chunk at the origin. */
    static StructureShape structure(boolean village, Settings settings, NaturalGround ground, PieceShape... pieces) {
        return structure(1L, village, settings, ground, pieces);
    }

    /** A structure that belongs in the water as a whole, as a swamp hut does. */
    static StructureShape waterStructure(Settings settings, NaturalGround ground, PieceShape... pieces) {
        GroundworkSettings.Terrain terrain = settings.build();
        StructureShape.Traits traits = new StructureShape.Traits(1L, false, true, terrain.cutHills(), null, 1.0, 0, 0);
        return StructureShape.of(traits, List.of(pieces), terrain, ground, WORLD);
    }

    static StructureShape structure(long key, boolean village, Settings settings, NaturalGround ground, PieceShape... pieces) {
        GroundworkSettings.Terrain terrain = settings.build();
        StructureShape.Traits traits = new StructureShape.Traits(key, village, false, terrain.cutHills(), null, 1.0, 0, 0);
        return StructureShape.of(traits, List.of(pieces), terrain, ground, WORLD);
    }

    static TerrainShape terrain(NaturalGround ground, StructureShape... structures) {
        return TerrainShape.of(List.of(structures), ground, NOISE, WORLD);
    }

    /** Every column of a square around the origin's neighbourhood, for sweeping a property over an area. */
    static List<int[]> columns(int minX, int minZ, int maxX, int maxZ) {
        List<int[]> columns = new ArrayList<>();
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                columns.add(new int[]{x, z});
            }
        }
        return columns;
    }
}
