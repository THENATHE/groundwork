package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.mixin.NoiseBasedChunkGeneratorAccess;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.jspecify.annotations.Nullable;

/**
 * Terrain heights before any structure shaping, straight from the chunk generator.
 *
 * <p>Every height Groundwork plans with comes from here. They depend only on the seed and the column, never on
 * which chunks happen to exist yet, so neighbouring chunks generated on different threads (C2ME) always agree and
 * slopes meet without seams. One generator column evaluation answers both the surface and the ocean floor.
 *
 * <p>Asking the generator for one column makes it set up a sampling volume, an aquifer and its caches for that
 * column alone. A lattice of columns can share one such volume, the way the game fills a whole chunk from one, and
 * {@link #prefetch} reads them that way: on the game's own Overworld a chunk's 256 columns then cost what some
 * twenty cost alone. A column read in a lattice must come out as it does alone, and a terrain mod can make that untrue,
 * so lattice reads are compared with single columns as they go: see {@link LatticeTrust}.
 *
 * <p>Results are shared between chunks through a fixed-size, lock-free {@link HeightTable} per world. Values are
 * deterministic, so a lost one only costs a recomputation.
 */
public final class NaturalHeights implements NaturalGround {
    private static final int EXPECTED_TILE = HeightTable.TILE;
    /** Water tiles are small and only asked for around raised ground; past this many they are started afresh. */
    private static final int WATER_TILES_KEPT = 1 << 15;
    private static final int[] NO_WATER = new int[0];
    /** Surface tiles are asked for along every line a cliff is looked for on; the same rule keeps them few. */
    private static final int SURFACE_TILES_KEPT = 1 << 13;
    private static final Map<RandomState, Shared> SHARED = Collections.synchronizedMap(new WeakHashMap<>());

    /** Per world: what is remembered of it, and whether lattice reads have kept agreeing with single columns. */
    private static final class Shared {
        volatile Memory memory = new Memory();
        final LatticeTrust trust = new LatticeTrust();
    }

    /** Everything remembered of one world. It is replaced as a whole when lattice reads turn out wrong. */
    private static final class Memory {
        final HeightTable table = new HeightTable();
        /** The water of the tiles asked for so far, by tile; {@link #NO_WATER} for a tile without any. */
        final Map<Long, int[]> waterTiles = new ConcurrentHashMap<>();
        /** The natural surfaces of the tiles asked for so far, by tile. */
        final Map<Long, int[]> surfaceTiles = new ConcurrentHashMap<>();
    }

    /** What reading one lattice both ways gave; for testing and for measuring what each way costs. */
    public record LatticeTrial(int columns, int differing, long latticeNanos, long singleNanos, String firstDifference) {
    }

    /** Top of the column (water included) and top of the solid ground under it. Both are block y values. */
    public record Column(int surface, int floor) {
        public int waterDepth() {
            return this.surface - this.floor;
        }

        public boolean isWet() {
            return this.surface > this.floor;
        }
    }

    private final ChunkGenerator generator;
    private final RandomState randomState;
    private final LevelHeightAccessor heightAccessor;
    private final Shared shared;

    private NaturalHeights(ChunkGenerator generator, RandomState randomState, LevelHeightAccessor heightAccessor, Shared shared) {
        this.generator = generator;
        this.randomState = randomState;
        this.heightAccessor = heightAccessor;
        this.shared = shared;
    }

    /** Resolve once per chunk; the returned object is cheap and may be used from that chunk's thread only. */
    public static NaturalHeights of(ChunkGenerator generator, RandomState randomState, LevelHeightAccessor heightAccessor) {
        Shared shared;
        synchronized (SHARED) {
            shared = SHARED.computeIfAbsent(randomState, key -> new Shared());
        }
        return new NaturalHeights(generator, randomState, heightAccessor, shared);
    }

    public static void clearCaches() {
        synchronized (SHARED) {
            SHARED.clear();
        }
    }

    public int minY() {
        return this.heightAccessor.getMinY();
    }

    public StructureShape.World world() {
        return new StructureShape.World(this.heightAccessor.getMinY(), this.heightAccessor.getMaxY(), this.generator.getSeaLevel());
    }

    /**
     * Reads an area chunk by chunk, each as one lattice. The tiles lie on the chunk grid so that every caller asks
     * for the same ones, and a tile read for one building is found again by its neighbour.
     */
    @Override
    public void expect(Rect area) {
        for (int minZ = area.minZ() & -EXPECTED_TILE; minZ <= area.maxZ(); minZ += EXPECTED_TILE) {
            for (int minX = area.minX() & -EXPECTED_TILE; minX <= area.maxX(); minX += EXPECTED_TILE) {
                this.prefetch(minX, minZ, EXPECTED_TILE, 1);
            }
        }
    }

    /**
     * Remembered per world. Every column near a shore asks for the tiles around it, in every chunk that plans
     * there, and reading a whole tile again each time crowds the height table out.
     */
    @Override
    public int[] waterOf(int tileX, int tileZ) {
        Memory memory = this.shared.memory;
        long key = (long) tileX << 32 | (tileZ & 0xFFFFFFFFL);
        int[] known = memory.waterTiles.get(key);
        if (known == null) {
            int[] read = NaturalGround.super.waterOf(tileX, tileZ);
            known = read == null ? NO_WATER : read;
            if (memory.waterTiles.size() >= WATER_TILES_KEPT) {
                memory.waterTiles.clear();
            }
            memory.waterTiles.put(key, known);
        }
        return known == NO_WATER ? null : known;
    }

    /** Remembered per world, for the same reason as the water. */
    @Override
    public int[] surfacesOf(int tileX, int tileZ) {
        Memory memory = this.shared.memory;
        long key = (long) tileX << 32 | (tileZ & 0xFFFFFFFFL);
        int[] known = memory.surfaceTiles.get(key);
        if (known == null) {
            known = NaturalGround.super.surfacesOf(tileX, tileZ);
            if (memory.surfaceTiles.size() >= SURFACE_TILES_KEPT) {
                memory.surfaceTiles.clear();
            }
            memory.surfaceTiles.put(key, known);
        }
        return known;
    }

    @Override
    public Column at(int x, int z) {
        HeightTable table = this.shared.memory.table;
        Column known = this.lookUp(table, x, z);
        if (known != null) {
            return known;
        }
        long began = GenerationTimer.now();
        Column column = this.readAlone(x, z);
        GenerationTimer.Part.HEIGHTS.addSince(began);
        this.store(table, x, z, column);
        return column;
    }

    /**
     * Makes the columns of a square lattice known at less cost than asking for them one by one: {@code count}
     * columns each way, {@code step} blocks apart, from the given corner. It reads nothing when all of them are
     * known already, and leaves them to {@link #at} when the generator has no noise volume to share or lattice
     * reads have been withdrawn for this world.
     */
    public void prefetch(int minX, int minZ, int count, int step) {
        if (!(this.generator instanceof NoiseBasedChunkGenerator noiseGenerator) || this.shared.trust.isWithdrawn()) {
            return;
        }
        // Taken before the trust is asked again below: lattice values only ever go into the memory that was current
        // while lattices were still believed, and that one is thrown away when they stop being believed.
        Memory memory = this.shared.memory;
        if (this.shared.trust.isWithdrawn() || this.knowsAll(memory.table, minX, minZ, count, step)) {
            return;
        }
        long began = GenerationTimer.now();
        try {
            Column[] lattice = this.readLattice(noiseGenerator, minX, minZ, count, step);
            if (lattice != null && this.agreesWithSingleColumns(lattice, minX, minZ, count, step)) {
                for (int row = 0; row < count; row++) {
                    for (int across = 0; across < count; across++) {
                        this.store(memory.table, minX + across * step, minZ + row * step, lattice[row * count + across]);
                    }
                }
            }
        } catch (RuntimeException e) {
            this.shared.trust.withdraw();
            Groundwork.warnOnce("height-lattice", "Groundwork could not read terrain heights several columns at a time; it reads them one by one", e);
        }
        GenerationTimer.Part.HEIGHTS.addSince(began);
    }

    private boolean knowsAll(HeightTable table, int minX, int minZ, int count, int step) {
        for (int row = 0; row < count; row++) {
            for (int across = 0; across < count; across++) {
                if (this.lookUp(table, minX + across * step, minZ + row * step) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * The columns of a lattice, row by row, read from one volume that holds exactly those columns. This is what
     * the generator does for a single column, with more columns in the volume; for 16 columns one block apart it
     * is the volume the game fills a chunk from.
     *
     * @return null when the world has no height for the generator to fill
     */
    private Column @Nullable [] readLattice(NoiseBasedChunkGenerator noiseGenerator, int minX, int minZ, int count, int step) {
        NoiseGeneratorSettings settings = noiseGenerator.generatorSettings().value();
        NoiseSettings span = settings.noiseSettings().clampToHeightAccessor(this.heightAccessor);
        if (span.height() <= 0) {
            return null;
        }
        Aquifer.FluidPicker seaAndLava = ((NoiseBasedChunkGeneratorAccess) (Object) noiseGenerator).groundwork$globalFluidPicker().get();
        DensityVolume volume = new DensityVolume(count, span.height(), count, minX, span.minY(), minZ, step, 1, step);
        Column[] lattice = new Column[count * count];
        try (NoiseChunk sampled = new NoiseChunk(this.randomState, volume, ContextMap.EMPTY, settings.noiseRouter().finalDensity(),
                settings.aquifers().orElse(null), seaAndLava)) {
            for (int row = 0; row < count; row++) {
                for (int across = 0; across < count; across++) {
                    // The volume hands out one column object over and over, so each is read before the next is asked for.
                    lattice[row * count + across] = read(sampled.prepareColumn(across, row));
                }
            }
        }
        return lattice;
    }

    /**
     * Has the lattice checked against single columns. On a difference the world goes back to single columns for
     * good and forgets what it knew; chunks planned before that keep what they were planned with.
     */
    private boolean agreesWithSingleColumns(Column[] lattice, int minX, int minZ, int count, int step) {
        long began = GenerationTimer.now();
        LatticeTrust.Difference difference = this.shared.trust.check(lattice, minX, minZ, count, step, this::readAlone);
        GenerationTimer.Part.HEIGHT_CHECKS.addSince(began);
        if (difference == null) {
            return true;
        }
        if (this.shared.trust.withdraw()) {
            this.shared.memory = new Memory();
            Groundwork.LOGGER.warn("Groundwork read the terrain at {}, {} as {} in a group of columns and as {} on its own, so another mod "
                    + "makes terrain depend on how it is asked for. Heights in this world are read one column at a time from now on, "
                    + "which is slower; ground shaped in the chunks made so far may sit a little off.",
                    difference.x(), difference.z(), difference.inLattice(), difference.alone());
        }
        return false;
    }

    /** Reads a lattice both ways without storing or believing anything. */
    public LatticeTrial tryLattice(int minX, int minZ, int count, int step) {
        if (!(this.generator instanceof NoiseBasedChunkGenerator noiseGenerator)) {
            return new LatticeTrial(0, 0, 0L, 0L, "not a noise generator");
        }
        long began = System.nanoTime();
        Column[] lattice = this.readLattice(noiseGenerator, minX, minZ, count, step);
        long latticeNanos = System.nanoTime() - began;
        if (lattice == null) {
            return new LatticeTrial(0, 0, latticeNanos, 0L, "no height");
        }
        int differing = 0;
        String firstDifference = "";
        began = System.nanoTime();
        for (int index = 0; index < lattice.length; index++) {
            int x = minX + index % count * step;
            int z = minZ + index / count * step;
            Column alone = this.readAlone(x, z);
            if (!alone.equals(lattice[index]) && differing++ == 0) {
                firstDifference = x + "," + z + " lattice " + lattice[index] + " alone " + alone;
            }
        }
        return new LatticeTrial(lattice.length, differing, latticeNanos, System.nanoTime() - began, firstDifference);
    }

    private Column readAlone(int x, int z) {
        return read(this.generator.getBaseColumn(x, z, this.heightAccessor, this.randomState));
    }

    /**
     * The top block of a generator column and its top solid block: one below what the game's world-surface and
     * ocean-floor heightmaps would say once the chunk exists. A column with nothing in it gives the block under
     * the world for both, as the game's own two methods do, so it reads as dry ground lower than anything real.
     */
    private static Column read(NoiseColumn column) {
        return new Column(column.topBlockY(), column.findTopSolidBlockY());
    }

    private @Nullable Column lookUp(HeightTable table, int x, int z) {
        return table.get(x, z, this.heightAccessor.getMinY(), this.heightAccessor.getHeight());
    }

    private void store(HeightTable table, int x, int z, Column column) {
        table.put(x, z, this.heightAccessor.getMinY(), this.heightAccessor.getHeight(), column);
    }
}
