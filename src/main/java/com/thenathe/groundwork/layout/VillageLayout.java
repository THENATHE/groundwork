package com.thenathe.groundwork.layout;

import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.PositionMix;
import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.config.StructureOverride;
import com.thenathe.groundwork.config.StructureRoles;
import com.thenathe.groundwork.config.StructureOverride.StructureRole;
import com.thenathe.groundwork.grounding.GroundBlend;
import com.thenathe.groundwork.layout.VillageSeat.Fit;
import com.thenathe.groundwork.mixin.JigsawStructureAccess;
import com.thenathe.groundwork.mixin.StructureTemplateAccess;
import com.thenathe.groundwork.structure.PieceTemplate;
import com.thenathe.groundwork.terrain.Dimensions;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.OutlineNoise;
import com.thenathe.groundwork.terrain.PieceShape;
import com.thenathe.groundwork.terrain.Rect;
import com.thenathe.groundwork.terrain.StructureShape;
import com.thenathe.groundwork.terrain.TerrainShape;
import com.thenathe.groundwork.terrain.TerrainShaper;
import com.thenathe.groundwork.terrain.WorldFloor;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Lays a freshly generated village out again with more room between its buildings.
 *
 * <p>The village keeps every building, and its centre stays where it is unless it was generated in the water.
 * Buildings the pack joined to each other, and the small parts standing against a building, move as one group,
 * outwards from the centre, so nothing connected is pulled apart. Buildings that merely ended up wall to wall are
 * separate groups, and no two buildings of different groups are left closer than {@link #BUILDING_GAP} blocks. Each
 * group picks the best of several spots along its way out: the one that needs the least earthwork, preferring the
 * full spacing.
 *
 * <p>Heights come from the village as a whole, not from each house's own patch of ground. A gentle hill is fitted
 * through the natural ground under the buildings, and every house sits within a few blocks of it, close to its own
 * ground, so neighbours never end up a cliff apart. The terrain pass then builds the ground up under every house and
 * blends it into the land around the village.
 *
 * <p>The village's own roads cannot follow the buildings, so they are taken out and new paths are laid from every
 * door to the paths already laid, starting from the village centre. The path block is the one the roads were made
 * of, so desert villages keep sandstone streets and modded villages keep their own road blocks.
 *
 * <p>A building is seated as a whole: no part of its ground floor may be over water, and its floor ends at most
 * {@code villageMaxLift} blocks from the natural ground under it. A land building generated in the water is moved to
 * the nearest dry spot, and one generated reaching over a lower building, or inside a cliff under another, is moved
 * out from under it where a spot exists. One still standing over water once every group has its place is looked for
 * a spot twice as far off, and takes the bare shore when nothing better is in reach.
 *
 * <p>All of this happens when the structure start is created, from the start's pieces and the natural terrain
 * heights only. The same village therefore comes out the same on every thread and every run. Buildings meant for
 * the water (fishing huts, piers, stilts) keep the spot and the height they were generated with, and a village with
 * water at every building is left exactly as generated.
 */
public final class VillageLayout {
    /** Pieces must stay within this many blocks of the start chunk so every chunk they touch still hears about them. */
    private static final int REFERENCE_REACH = 100;
    private static final double SPACING_STEP = 0.05;
    /** Sideways steps tried at each spacing, so a group can step off a ridge or out of a gully beside its line. */
    private static final int[] NUDGES = {0, -4, 4};
    /** How far beyond a building's walls its new spot must be free of water. */
    private static final int SHORE_MARGIN = 2;
    /** How far around a building the ground is looked at when judging a spot, to see whether it falls away. */
    private static final int LOOKAROUND = 4;
    /** A new spot whose natural ground varies more than this under one building is a cliff edge, not a hillside. */
    private static final int MAX_RELIEF = 20;
    /** Ground falling away this far right outside a building means part of it would hang over a drop. */
    private static final int MAX_DROP = 12;
    private static final int RING_MARGIN = 2;
    private static final int RING_STEP = 4;
    /** Ground this much lower around a building, or this much uneven under it, still counts as a good spot. */
    private static final int EASY_DROP = 4;
    /** The cost of giving up the full spacing, per unit of spacing factor, against blocks of earthwork. */
    private static final double SPACING_COST = 20.0;
    private static final double NUDGE_COST = 0.5;
    /** Houses sit at most this far above or below the village's hill, whatever the ground under them does. */
    private static final int LEVEL_SPREAD = 4;
    /** How far around a building the coarse grid is checked for water before its spot is checked column by column. */
    private static final int WATER_LOOKOUT = 6;
    /**
     * A floor this far above water within {@link #WATER_LOOKOUT} blocks of the walls still counts as a good spot.
     * Higher than that the bank between house and water has no room to slope, and the house would stand on a sheer
     * face over the lake, so the spot counts as one over a drop.
     */
    private static final int MAX_BANK = 5;
    private static final int NO_WATER = Integer.MIN_VALUE;
    private static final int GRID_STEP = 4;
    private static final int PATH_TILE_BITS = 5;
    private static final int ROUTE_MARGIN = 12;
    private static final long MAX_ROUTE_AREA = 400L * 400L;
    /** Buildings smaller than this (lamp posts, villager markers) do not get a path to their "door". */
    private static final int MIN_DOOR_AREA = 16;
    /** A share of a path's edge blocks is left as ground, so paths look trodden rather than paved. */
    private static final double WORN_EDGE = 0.15;
    private static final long WORN_EDGE_SEED = PositionMix.seedFor("groundwork:worn_path_edges");
    /**
     * The steepest slope left between two neighbouring houses: one block up per block across. The block of level
     * ground around each house's walls is not part of that slope, so one block of the room between them is taken
     * off, and houses wall to wall may still differ by one.
     */
    private static final double MAX_GRADE = 1.0;
    /** Houses further apart than this do not constrain each other's heights. */
    private static final double MAX_GRADE_REACH = 24.0;
    private static final int EVEN_OUT_ROUNDS = 40;
    /**
     * How hard a pair of houses pulls on each other while heights are evened out: fully up to this many blocks of
     * ground between them (less one), and less in proportion beyond. On a steep hill not every pair can meet its
     * grade. A step left between two houses three blocks apart stands as a face between them; the same step between
     * two houses ten blocks apart is only a slope, so the near pair gets its way first.
     */
    private static final double FULL_PULL_GAP = 4.0;
    /**
     * A block has to make up this share of a village's street blocks to be laid in its paths. The game's streets
     * hold a few stray blocks (terracotta in the desert, dirt elsewhere) that never pass a twentieth of a village's
     * street blocks; an eighth is more than twice that, and still lets a street of four blocks keep all four.
     */
    private static final double LEAST_STREET_SHARE = 0.125;
    /** How far a group that fits nowhere along its line may be moved to the nearest spot where it does fit. */
    private static final int NEAREST_SPOT_REACH = 24;
    private static final int NEAREST_SPOT_STEP = 2;
    /**
     * How far a land building left standing over water may be moved to get it ashore. Twice the usual reach: a
     * building at the village's edge, 80 blocks out, can still go this far inwards or along the shore, and
     * {@link #REFERENCE_REACH} stops it going more than 20 further out.
     */
    private static final int ASHORE_REACH = 48;
    /**
     * How far a group may go that would otherwise be left against a neighbour. In a village of large houses on a
     * slope or by a lake, every spot within {@link #ASHORE_REACH} can be taken: a house of 13 by 17 needs a free
     * patch of 19 by 23. Half as far again finds room at the village's edge; {@link #REFERENCE_REACH} still holds.
     */
    private static final int CROWD_REACH = 72;
    /**
     * How far a group with no room on the village's own land is looked for room on other land, a narrow strip of
     * it included. A village on an island too small for it then stands on both sides of the channel. Further off
     * than this a house would no longer belong to the village, and the island is widened for it instead.
     */
    private static final int LAND_IN_SIGHT = 64;
    /** How far along the shore a group with no land to go to may be set into the water, to widen the island. */
    private static final int WIDEN_REACH = 32;
    /** Against one block of water to fill under a building, how much a block of distance costs when widening. */
    private static final double WIDEN_DISTANCE_COST = 4.0;
    /**
     * The shore is only widened for a village on an island too small for it: one whose land is less than this many
     * times the room its buildings need. Buildings do not pack a shoreline without waste, so an island with just
     * the room on paper is still too small.
     */
    private static final double ISLAND_ROOM = 1.5;
    /** A village whose centre was generated in the water is tried this many blocks apart on its way ashore. */
    private static final int COME_ASHORE_STEP = 8;
    /** The whole village has come ashore when no more than this share of its land buildings is still over water. */
    private static final double ASHORE_ENOUGH = 0.1;
    /**
     * The least room left between two buildings that are not joined: three blocks, the width of a path trunk. Each
     * building then has the block of level ground around its walls to itself, and one block is left between the two
     * for the ground to step from one level to the other, so no building stands in a slot against its neighbour.
     */
    static final int BUILDING_GAP = 3;
    /**
     * A step left between the floors of two close neighbours, beyond the slope their gap can hold, is a terrace
     * once it is this tall. On steep ground the outer of the two is then given more room, so the hill between
     * them carries the step as a slope.
     */
    private static final double TERRACE = 3.0;
    /** Only neighbours this close stand as a terrace; further apart the same step is a hillside. */
    private static final double TERRACE_REACH = 8.0;
    /** The most room a group is given for one terrace, and how many groups of a village may be given some. */
    private static final int MOST_ROOM = 12;
    private static final int ROOM_MOVES = 12;

    private VillageLayout() {
    }

    public static @Nullable PiecesContainer apply(@Nullable PiecesContainer original, Holder<Structure> holder, ChunkGenerator generator,
                                        RandomState randomState, StructureTemplateManager templates, LevelHeightAccessor heightAccessor,
                                        ChunkPos startChunk) {
        GroundworkSettings settings = Groundwork.settings();
        if (Groundwork.DEBUG && holder.is(StructureTags.VILLAGE)) {
            debug(startChunk, "village start; spreads " + settings.terrain().spreadsVillages() + ", shaped dimension " + Dimensions.isShaped(randomState)
                    + ", eligible " + isVillage(holder, settings));
        }
        if (original == null || !settings.terrain().spreadsVillages() || !Dimensions.isShaped(randomState) || !isVillage(holder, settings)) {
            return original;
        }
        long began = GenerationTimer.now();
        try {
            // A village on islands over the void is not shaped (see WorldFloor), so it is not spread out either.
            if (generator instanceof NoiseBasedChunkGenerator noiseGenerator && WorldFloor.isMissing(noiseGenerator, randomState, heightAccessor)) {
                debug(startChunk, "kept as generated: this world has no floor");
                return original;
            }
            Layout layout = Layout.of(original.pieces(), generator, randomState, heightAccessor, startChunk);
            if (layout == null) {
                debug(startChunk, "not a road-and-building jigsaw layout");
                return original;
            }
            List<StructurePiece> laidOut = layout.spread(settings.terrain().villageSpacing(), settings.terrain().villageMaxLift(), templates);
            debug(startChunk, laidOut == null ? "kept as generated: " + layout.rejection : layout.summary());
            return laidOut == null ? original : new PiecesContainer(laidOut);
        } catch (RuntimeException e) {
            Groundwork.warnOnce("layout", "Groundwork could not spread out a village; it keeps its original layout", e);
            return original;
        } finally {
            GenerationTimer.Part.LAYOUT.addSince(began);
        }
    }

    private static void debug(ChunkPos startChunk, String message) {
        if (Groundwork.DEBUG) {
            Groundwork.LOGGER.info("Village layout at chunk {}: {}", startChunk, message);
        }
    }

    private static boolean isVillage(Holder<Structure> holder, GroundworkSettings settings) {
        Structure structure = holder.value();
        if (!(structure instanceof JigsawStructure jigsaw) || ((JigsawStructureAccess) (Object) jigsaw).groundwork$projection().isEmpty()) {
            return false;
        }
        if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES
                || structure.terrainAdaptation() == TerrainAdjustment.BURY || structure.terrainAdaptation() == TerrainAdjustment.ENCAPSULATE) {
            return false;
        }
        Identifier id = holder.unwrapKey().map(ResourceKey::identifier).orElse(null);
        if (settings.isExcluded(id, holder)) {
            return false;
        }
        StructureOverride override = settings.overrideFor(id, holder);
        if (override != null && Boolean.FALSE.equals(override.terrain())) {
            return false;
        }
        StructureRole role = StructureRoles.given(settings, id, holder).role();
        return role == StructureRole.VILLAGE || (role == StructureRole.AUTO && holder.is(StructureTags.VILLAGE));
    }

    /**
     * One group of touching buildings, moved sideways as a whole so that nothing touching is pulled apart and no two
     * groups can overlap.
     */
    private static final class Cluster {
        final List<PoolElementStructurePiece> pieces = new ArrayList<>();
        /** The pieces that are buildings: the ones that need room around them. */
        final Set<PoolElementStructurePiece> buildings = new HashSet<>();
        final List<Stack> stacks = new ArrayList<>();
        BoundingBox box;
        int dx;
        int dz;
        /** Kept exactly where it was generated, because it fits nowhere else: by water, or with no room. */
        boolean pinned;
        /** Set into the water by the shore because no land had room for it: its ground widens the island. */
        boolean widensShore;

        BoundingBox moved() {
            return this.box.moved(this.dx, 0, this.dz);
        }

        /**
         * True when the two groups stand too close where they are now: any two pieces touching, or two buildings
         * with less than {@link #BUILDING_GAP} between them. Piece by piece, since a group's overall box has gaps
         * that another group may sit in.
         */
        boolean crowds(Cluster other) {
            if (VillageSpacing.gap(this.moved(), other.moved()) >= BUILDING_GAP) {
                return false;
            }
            for (PoolElementStructurePiece piece : this.pieces) {
                BoundingBox mine = piece.getBoundingBox().moved(this.dx, 0, this.dz);
                for (PoolElementStructurePiece otherPiece : other.pieces) {
                    boolean twoBuildings = this.buildings.contains(piece) && other.buildings.contains(otherPiece);
                    if (VillageSpacing.gap(mine, otherPiece.getBoundingBox().moved(other.dx, 0, other.dz)) < (twoBuildings ? BUILDING_GAP : 1)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /**
     * Pieces standing on or inside each other (a bell on the meeting point, a villager marker in a house): they keep
     * their heights relative to each other. Pieces that merely stand side by side are separate stacks, so each can
     * sit on its own ground.
     */
    private static final class Stack {
        final List<PoolElementStructurePiece> pieces = new ArrayList<>();
        final Cluster cluster;
        BoundingBox box;
        @Nullable PieceTemplate base;
        /** Every piece of the stack that stands on the ground (a house and its deck, say). */
        final List<PieceTemplate> grounded = new ArrayList<>();
        int dy;
        /** The natural ground height under the main piece's new spot. */
        int naturalFloor;
        /** Kept at the height it was generated at, because it stands by water. */
        boolean fixed;

        Stack(Cluster cluster) {
            this.cluster = cluster;
        }

        BoundingBox moved() {
            return this.box.moved(this.cluster.dx, this.dy, this.cluster.dz);
        }

        /** Where the stack stands, at the height it was generated at. */
        BoundingBox placed() {
            return this.box.moved(this.cluster.dx, 0, this.cluster.dz);
        }
    }

    private record Door(int x, int z, BoundingBox building) {
    }

    /** One spot a group could move to, and roughly what it costs. */
    private record Candidate(int dx, int dz, double cost) {
    }

    /**
     * The ground at a spot, from the coarse grid.
     *
     * @param floor        median ground height under the building
     * @param relief       how uneven the ground under it is
     * @param lowestAround the lowest ground just around it
     */
    private record Spot(int floor, int relief, int lowestAround) {
    }

    private record RoadSurface(List<BlockState> blocks, List<Integer> weights) {
    }

    private static final class Layout {
        private final List<Cluster> clusters;
        private final Cluster centre;
        private final List<PoolElementStructurePiece> roads;
        private final NaturalHeights heights;
        private final OutlineNoise outline;
        private final int seaLevel;
        private final int startMinX;
        private final int startMinZ;
        private final Set<Long> prefetched = new HashSet<>();
        private final Set<Long> exactChunks = new HashSet<>();
        /** How far beyond a building's walls a spot must be free of water; 0 while a last spot ashore is looked for. */
        private int shoreMargin = SHORE_MARGIN;
        /** How far the whole village was moved before anything else, to bring a centre generated in the water ashore. */
        private int shiftX;
        private int shiftZ;
        String rejection = "";
        int pinned;
        int moved;
        int rehomed;
        /** Groups given more room on steep ground, and how far they went in all. */
        int givenRoom;
        int roomGiven;
        int acrossWater;
        int widening;
        private final VillageHill hill = new VillageHill();
        /** Whether the village stands on an island too small for it; null until a group needs to know. */
        private @Nullable Boolean onSmallIsland;

        private Layout(List<Cluster> clusters, Cluster centre, List<PoolElementStructurePiece> roads, NaturalHeights heights, OutlineNoise outline, int seaLevel,
                       ChunkPos startChunk) {
            this.clusters = clusters;
            this.centre = centre;
            this.roads = roads;
            this.heights = heights;
            this.outline = outline;
            this.seaLevel = seaLevel;
            this.startMinX = startChunk.getMinBlockX();
            this.startMinZ = startChunk.getMinBlockZ();
        }

        static @Nullable Layout of(List<StructurePiece> pieces, ChunkGenerator generator, RandomState randomState, LevelHeightAccessor heightAccessor,
                                   ChunkPos startChunk) {
            List<PoolElementStructurePiece> rigid = new ArrayList<>();
            List<PoolElementStructurePiece> roads = new ArrayList<>();
            for (StructurePiece piece : pieces) {
                if (!(piece instanceof PoolElementStructurePiece poolPiece)) {
                    // Not a plain jigsaw village; leave it as it is.
                    return null;
                }
                if (poolPiece.getElement().getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) {
                    roads.add(poolPiece);
                } else {
                    rigid.add(poolPiece);
                }
            }
            if (roads.isEmpty() || rigid.size() < 2 || pieces.getFirst() != rigid.getFirst()) {
                return null;
            }
            List<Cluster> clusters = cluster(rigid);
            Cluster centre = null;
            for (Cluster cluster : clusters) {
                if (cluster.pieces.contains(rigid.getFirst())) {
                    centre = cluster;
                }
            }
            NaturalHeights heights = NaturalHeights.of(generator, randomState, heightAccessor);
            return new Layout(clusters, centre, roads, heights, TerrainShaper.outlineNoise(randomState), generator.getSeaLevel(), startChunk);
        }

        /**
         * Groups the rigid pieces that belong together, so a house and everything attached to it move as one.
         * Two buildings belong together when the jigsaw joined them (a hall and its annex, the segments of a wall)
         * or when one stands inside the other. Buildings that were only generated wall to wall are separate groups,
         * and so are two of which one reaches over the other; each finds its own spot. A small part (a villager
         * marker, a lamp) belongs to one building: the one it is in or beside, not one far above or below it.
         */
        private static List<Cluster> cluster(List<PoolElementStructurePiece> rigid) {
            int count = rigid.size();
            boolean[] building = new boolean[count];
            for (int i = 0; i < count; i++) {
                BoundingBox box = rigid.get(i).getBoundingBox();
                PieceTemplate template = PieceTemplate.of(rigid.get(i));
                building[i] = template != null && template.anatomy().wantsLevelGround() && box.getXSpan() * box.getZSpan() >= MIN_DOOR_AREA;
            }
            Groups groups = new Groups(count);
            for (int i = 0; i < count; i++) {
                for (int j = i + 1; j < count; j++) {
                    if (building[i] && building[j] && belongTogether(rigid.get(i), rigid.get(j))) {
                        groups.join(i, j);
                    }
                }
            }
            // Small parts last, each to one building, so a lamp between two houses does not tie the houses together.
            boolean[] housed = new boolean[count];
            for (int i = 0; i < count; i++) {
                if (building[i]) {
                    continue;
                }
                int home = -1;
                int homeRank = Integer.MAX_VALUE;
                for (int j = 0; j < count; j++) {
                    if (!building[j]) {
                        continue;
                    }
                    int rank = VillageSpacing.partRank(rigid.get(i).getBoundingBox(), rigid.get(j).getBoundingBox(), VillageSpacing.joined(rigid.get(i), rigid.get(j)));
                    if (rank < homeRank) {
                        home = j;
                        homeRank = rank;
                    }
                }
                if (home >= 0) {
                    groups.join(i, home);
                    housed[i] = true;
                }
            }
            for (int i = 0; i < count; i++) {
                for (int j = i + 1; j < count; j++) {
                    BoundingBox a = rigid.get(i).getBoundingBox();
                    BoundingBox b = rigid.get(j).getBoundingBox();
                    if (!building[i] && !building[j] && !housed[i] && !housed[j] && touches(a, b) && spaceBetween(a, b) <= 1) {
                        groups.join(i, j);
                    }
                }
            }
            List<Cluster> clusters = new ArrayList<>();
            Cluster[] clusterOfGroup = new Cluster[count];
            for (int i = 0; i < count; i++) {
                int group = groups.of(i);
                if (clusterOfGroup[group] == null) {
                    clusterOfGroup[group] = new Cluster();
                    clusters.add(clusterOfGroup[group]);
                }
                Cluster cluster = clusterOfGroup[group];
                PoolElementStructurePiece piece = rigid.get(i);
                cluster.pieces.add(piece);
                if (building[i]) {
                    cluster.buildings.add(piece);
                }
                cluster.box = cluster.box == null ? piece.getBoundingBox() : BoundingBox.encapsulating(cluster.box, piece.getBoundingBox());
            }
            for (Cluster cluster : clusters) {
                // Buildings the jigsaw joined keep their heights to each other too: their doors and walls line up.
                Groups stacked = unite(cluster.pieces, (a, b) -> sharesGround(a.getBoundingBox(), b.getBoundingBox())
                        || (cluster.buildings.contains(a) && cluster.buildings.contains(b) && VillageSpacing.joined(a, b)));
                Stack[] stackOfGroup = new Stack[cluster.pieces.size()];
                for (int i = 0; i < cluster.pieces.size(); i++) {
                    int group = stacked.of(i);
                    if (stackOfGroup[group] == null) {
                        stackOfGroup[group] = new Stack(cluster);
                        cluster.stacks.add(stackOfGroup[group]);
                    }
                    Stack stack = stackOfGroup[group];
                    PoolElementStructurePiece piece = cluster.pieces.get(i);
                    stack.pieces.add(piece);
                    stack.box = stack.box == null ? piece.getBoundingBox() : BoundingBox.encapsulating(stack.box, piece.getBoundingBox());
                    PieceTemplate template = PieceTemplate.of(piece);
                    if (template != null && template.rigid() && template.anatomy().wantsLevelGround()) {
                        stack.grounded.add(template);
                        if (stack.base == null || template.footprintCount() > stack.base.footprintCount()) {
                            stack.base = template;
                        }
                    }
                }
            }
            return clusters;
        }

        private static boolean belongTogether(PoolElementStructurePiece a, PoolElementStructurePiece b) {
            BoundingBox first = a.getBoundingBox();
            BoundingBox second = b.getBoundingBox();
            return first.intersects(second) || (VillageSpacing.joined(a, b) && !reachesOver(first, second));
        }

        private static Groups unite(List<PoolElementStructurePiece> pieces, BiPredicate<PoolElementStructurePiece, PoolElementStructurePiece> joined) {
            Groups groups = new Groups(pieces.size());
            for (int i = 0; i < pieces.size(); i++) {
                for (int j = i + 1; j < pieces.size(); j++) {
                    if (joined.test(pieces.get(i), pieces.get(j))) {
                        groups.join(i, j);
                    }
                }
            }
            return groups;
        }

        /**
         * Which group each piece of a list is in. Every piece starts in a group of its own, numbered like the
         * piece; joining two pieces moves everything in the first one's group over to the second one's. A village
         * has a few hundred pieces at most, so going through all of them for every join costs nothing that shows.
         */
        private static final class Groups {
            private final int[] groupOf;

            Groups(int count) {
                this.groupOf = new int[count];
                for (int piece = 0; piece < count; piece++) {
                    this.groupOf[piece] = piece;
                }
            }

            int of(int piece) {
                return this.groupOf[piece];
            }

            void join(int piece, int other) {
                int leaving = this.groupOf[piece];
                int joining = this.groupOf[other];
                for (int each = 0; leaving != joining && each < this.groupOf.length; each++) {
                    if (this.groupOf[each] == leaving) {
                        this.groupOf[each] = joining;
                    }
                }
            }
        }

        /**
         * Boxes that share ground: one stands on or inside the other. Boxes that only overlap at the edges, as a
         * house on a terrace overlaps the one below it, belong to separate stacks that can be levelled on their own;
         * {@link #keepApart} makes sure they never move into each other.
         */
        private static boolean sharesGround(BoundingBox a, BoundingBox b) {
            long overlap = (long) overlapX(a, b) * overlapZ(a, b);
            if (overlap <= 0) {
                return false;
            }
            long smaller = Math.min((long) a.getXSpan() * a.getZSpan(), (long) b.getXSpan() * b.getZSpan());
            return a.intersects(b) || overlap * 2 >= smaller;
        }

        /**
         * Boxes that overlap seen from above while one is wholly above the other and does not stand on it: a house
         * on a terrace reaching over the roof of the one below, or a building set into a cliff under another. One
         * that covers at least half of the other from right on top of it (a deck on a house) stands on it.
         */
        private static boolean reachesOver(BoundingBox a, BoundingBox b) {
            long overlap = (long) overlapX(a, b) * overlapZ(a, b);
            if (overlap <= 0 || a.intersects(b)) {
                return false;
            }
            long smaller = Math.min((long) a.getXSpan() * a.getZSpan(), (long) b.getXSpan() * b.getZSpan());
            return overlap * 2 < smaller || spaceBetween(a, b) > 1;
        }

        /** How many blocks of height lie between two boxes; negative when their heights overlap. */
        private static int spaceBetween(BoundingBox a, BoundingBox b) {
            return Math.max(a.minY() - b.maxY(), b.minY() - a.maxY()) - 1;
        }

        private static int overlapX(BoundingBox a, BoundingBox b) {
            return Math.max(0, Math.min(a.maxX(), b.maxX()) - Math.max(a.minX(), b.minX()) + 1);
        }

        private static int overlapZ(BoundingBox a, BoundingBox b) {
            return Math.max(0, Math.min(a.maxZ(), b.maxZ()) - Math.max(a.minZ(), b.minZ()) + 1);
        }

        /** Seen from above: the boxes overlap, share a wall or meet at a corner. */
        private static boolean touches(BoundingBox a, BoundingBox b) {
            return a.intersects(b.minX() - 1, b.minZ() - 1, b.maxX() + 1, b.maxZ() + 1);
        }

        /**
         * Puts every group on its best spot and settles all heights. Returns the new piece list, or null to keep the
         * village exactly as generated when no group can be laid out at all (a fishing village with water all round).
         */
        @Nullable List<StructurePiece> spread(double spacing, int maxLift, StructureTemplateManager templates) {
            this.comeAshore();
            this.fitHill();
            BoundingBox centreBox = this.centre.box;
            double centreX = (centreBox.minX() + centreBox.maxX()) / 2.0;
            double centreZ = (centreBox.minZ() + centreBox.maxZ()) / 2.0;
            // Outermost groups first. Each group only has to avoid the groups placed before it and the original spots
            // of the rest, so the spot it was generated on is always still free for it to fall back to.
            List<Cluster> order = new ArrayList<>(this.clusters);
            order.sort(Comparator.comparingDouble((Cluster cluster) -> -Math.hypot(middleX(cluster.box) - centreX, middleZ(cluster.box) - centreZ)));
            for (Cluster cluster : order) {
                this.placeCluster(cluster, spacing, centreX, centreZ);
            }
            // A group that found no room may find some now that its neighbours have moved on.
            // The centre group gives way to no neighbour, but it too comes out of the water where it can.
            for (Cluster cluster : order) {
                if (!cluster.pinned) {
                    continue;
                }
                boolean foundRoom = cluster != this.centre && this.moveToNearestSpot(cluster, centreX, centreZ, NEAREST_SPOT_REACH);
                if (foundRoom || this.moveAshore(cluster, centreX, centreZ) || this.moveOutOfTheCrowd(cluster, centreX, centreZ)
                        || this.moveToLandInSight(cluster, centreX, centreZ) || this.widenTheShore(cluster)) {
                    this.pinned--;
                } else {
                    this.pin(cluster);
                }
            }
            if (this.pinned == this.clusters.size()) {
                this.rejection = "every group is by water";
                return null;
            }
            this.makeRoomOnSteepGround(maxLift, centreX, centreZ);
            this.levelHeights(maxLift);
            return this.build(templates);
        }

        String summary() {
            String ashore = this.shiftX == 0 && this.shiftZ == 0 ? "" : "whole village moved " + this.shiftX + " " + this.shiftZ + " to bring its centre ashore, ";
            return ashore + this.moved + " of " + this.clusters.size() + " groups moved, " + this.rehomed + " of them to the nearest spot that fits, "
                    + this.pinned + " kept in place, " + this.acrossWater + " moved to other land in sight, " + this.widening
                    + " set into the water to widen the shore, " + this.givenRoom + " given " + this.roomGiven + " blocks more room on steep ground";
        }

        /**
         * A village whose centre was generated in the water is moved ashore as a whole before anything else, so its
         * buildings keep their places around the centre instead of each looking for its own dry spot along a shore
         * the others have already filled. The nearest move is taken that leaves the centre dry and no more than
         * {@link #ASHORE_ENOUGH} of the land buildings over water, or else the one that leaves the least of them
         * there. Everything after this treats the moved village as the one that was generated.
         */
        private void comeAshore() {
            if (!meantForLand(this.centre) || !this.standsOverWater(this.centre)) {
                return;
            }
            double landArea = 0.0;
            for (Cluster cluster : this.clusters) {
                if (meantForLand(cluster)) {
                    landArea += area(cluster);
                }
            }
            VillageSeat.Offset best = VillageSeat.wayAshore(ASHORE_REACH, COME_ASHORE_STEP, ASHORE_ENOUGH * landArea, this::wetArea);
            this.shiftX = best == null ? 0 : best.dx();
            this.shiftZ = best == null ? 0 : best.dz();
            for (Cluster cluster : this.clusters) {
                cluster.dx = this.shiftX;
                cluster.dz = this.shiftZ;
            }
        }

        /**
         * The area of the land buildings that would stand over water, or out of the structure's reach, with the
         * whole village moved this far. Infinite when the centre itself would.
         */
        private double wetArea(int dx, int dz) {
            double wet = 0.0;
            for (Cluster cluster : this.clusters) {
                cluster.dx = dx;
                cluster.dz = dz;
                if (meantForLand(cluster) && (!this.withinReach(cluster.moved()) || !this.isDry(cluster))) {
                    if (cluster == this.centre) {
                        return Double.POSITIVE_INFINITY;
                    }
                    wet += area(cluster);
                }
            }
            // The coarse grid can miss a pond or the water's edge; the centre is read exactly before it is trusted.
            this.centre.dx = dx;
            this.centre.dz = dz;
            return this.seatAll(this.centre) == Fit.WET ? Double.POSITIVE_INFINITY : wet;
        }

        private static double area(Cluster cluster) {
            return (double) cluster.box.getXSpan() * cluster.box.getZSpan();
        }

        /** True when no building of the group has water under it or just beside it where the group now stands, by the coarse grid. */
        private boolean isDry(Cluster cluster) {
            for (Stack stack : cluster.stacks) {
                if (stack.base != null && this.survey(stack) == null) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Tries the group at every spacing from the configured one back to where it was generated, each straight out
         * from the centre and a little to either side, and keeps the spot that needs the least earthwork. Giving up
         * spacing costs a little, so a group only stops short of the full spacing when that spares real work.
         */
        private void placeCluster(Cluster cluster, double spacing, double centreX, double centreZ) {
            double offsetX = middleX(cluster.box) - centreX;
            double offsetZ = middleZ(cluster.box) - centreZ;
            double length = Math.hypot(offsetX, offsetZ);
            boolean canMove = cluster != this.centre && length >= 1.0;
            double sideX = canMove ? -offsetZ / length : 0.0;
            double sideZ = canMove ? offsetX / length : 0.0;
            int steps = canMove ? (int) Math.ceil((spacing - 1.0) / SPACING_STEP - 1.0E-6) : 0;
            List<Candidate> candidates = new ArrayList<>();
            for (int step = 0; step <= steps; step++) {
                double factor = canMove ? Math.max(1.0, spacing - step * SPACING_STEP) : 1.0;
                boolean spreading = factor > 1.0 + 1.0E-6;
                for (int nudge : NUDGES) {
                    if (nudge != 0 && !spreading) {
                        continue;
                    }
                    cluster.dx = this.shiftX + (int) Math.round(offsetX * (factor - 1.0) + sideX * nudge);
                    cluster.dz = this.shiftZ + (int) Math.round(offsetZ * (factor - 1.0) + sideZ * nudge);
                    if (!this.withinReach(cluster.moved()) || this.touchesAnother(cluster)) {
                        continue;
                    }
                    double earthwork = this.earthwork(cluster);
                    if (!Double.isNaN(earthwork)) {
                        double cost = earthwork + (spacing - factor) * SPACING_COST + Math.abs(nudge) / 4.0 * NUDGE_COST;
                        candidates.add(new Candidate(cluster.dx, cluster.dz, cost));
                    }
                }
            }
            candidates.sort(Comparator.comparingDouble(Candidate::cost));
            // A spot over a drop or across a cliff is only taken when every other one is by water: the terrain pass
            // builds the ground up under it, but a gentler spot needs far less.
            Candidate steep = null;
            for (Candidate candidate : candidates) {
                cluster.dx = candidate.dx();
                cluster.dz = candidate.dz();
                Fit fit = this.seatAll(cluster);
                if (fit == Fit.GOOD) {
                    this.settle(cluster);
                    return;
                }
                if (fit == Fit.STEEP && steep == null) {
                    steep = candidate;
                }
            }
            if (steep != null) {
                cluster.dx = steep.dx();
                cluster.dz = steep.dz();
                this.seatAll(cluster);
                this.settle(cluster);
                return;
            }
            // Nothing along its line fits: every spot is by water, or under the building it was generated beneath.
            if (!canMove || !this.moveToNearestSpot(cluster, centreX, centreZ, NEAREST_SPOT_REACH)) {
                this.pin(cluster);
                this.pinned++;
            }
        }

        /**
         * Leaves a group where it was generated. Its buildings by the water keep their heights too; the rest are
         * levelled with their neighbours.
         */
        private void pin(Cluster cluster) {
            cluster.dx = this.shiftX;
            cluster.dz = this.shiftZ;
            cluster.pinned = true;
            for (Stack stack : cluster.stacks) {
                stack.dy = 0;
                stack.fixed = stack.base != null && this.seat(stack) == Fit.WET;
            }
        }

        /**
         * Moves a group to the nearest spot where it fits: ashore for a building generated in the water, out from
         * under the building it was generated beneath. Of two spots equally near, the one closer to the village
         * centre wins, so the village stays together. A spot over a drop is only taken when no other is found.
         * Buildings meant for the water are never moved. Returns false, with the group nowhere in particular, when
         * it cannot be moved.
         */
        private boolean moveToNearestSpot(Cluster cluster, double centreX, double centreZ, int reach) {
            if (!meantForLand(cluster)) {
                return false;
            }
            VillageSeat.Offset spot = VillageSeat.nearestSpot(reach, NEAREST_SPOT_STEP, middleX(cluster.box) - centreX, middleZ(cluster.box) - centreZ,
                    (dx, dz) -> {
                        cluster.dx = this.shiftX + dx;
                        cluster.dz = this.shiftZ + dz;
                        // The coarse grid rules most wet spots out before any column is read exactly.
                        if (!this.withinReach(cluster.moved()) || this.touchesAnother(cluster) || Double.isNaN(this.earthwork(cluster))) {
                            return Fit.WET;
                        }
                        return this.seatAll(cluster);
                    });
            if (spot == null) {
                return false;
            }
            cluster.dx = this.shiftX + spot.dx();
            cluster.dz = this.shiftZ + spot.dz();
            this.seatAll(cluster);
            this.settleOnNearestSpot(cluster);
            return true;
        }

        /**
         * The last try for a land building that every group has settled around and that still has natural water
         * under its ground floor: the user's first wish for it is dry land, before any footing or shore join. The
         * search goes on to {@link #ASHORE_REACH}. If even that finds no spot with a dry shore all round, a spot
         * that is dry under the whole ground floor is taken, water's edge or not. Returns false, with the group
         * nowhere in particular, when it has to stay in the water; the water rule of the shaping then decides.
         */
        private boolean moveAshore(Cluster cluster, double centreX, double centreZ) {
            cluster.dx = this.shiftX;
            cluster.dz = this.shiftZ;
            if (!meantForLand(cluster) || !this.standsOverWater(cluster)) {
                return false;
            }
            if (Groundwork.DEBUG) {
                Groundwork.LOGGER.info("Village group generated at {}..{} {}..{} stands over water; looking for dry land up to {} blocks off",
                        cluster.box.minX(), cluster.box.maxX(), cluster.box.minZ(), cluster.box.maxZ(), ASHORE_REACH);
            }
            if (this.moveToNearestSpot(cluster, centreX, centreZ, ASHORE_REACH)) {
                return true;
            }
            this.shoreMargin = 0;
            try {
                return this.moveToNearestSpot(cluster, centreX, centreZ, ASHORE_REACH);
            } finally {
                this.shoreMargin = SHORE_MARGIN;
            }
        }

        /**
         * The last try for a group that would be left against a neighbour: wall to wall, or closer than buildings
         * should stand. It is looked for room up to {@link #CROWD_REACH} away. Returns false, with the group
         * nowhere in particular, when it has to stay.
         */
        private boolean moveOutOfTheCrowd(Cluster cluster, double centreX, double centreZ) {
            cluster.dx = this.shiftX;
            cluster.dz = this.shiftZ;
            return cluster != this.centre && this.touchesAnother(cluster) && this.moveToNearestSpot(cluster, centreX, centreZ, CROWD_REACH);
        }

        /**
         * For a group that stands over water or against a neighbour and found no room near by: any dry land
         * within sight will do, across a channel if need be, and a narrow strip of it too. Returns false, with the
         * group nowhere in particular, when there is none.
         */
        private boolean moveToLandInSight(Cluster cluster, double centreX, double centreZ) {
            cluster.dx = this.shiftX;
            cluster.dz = this.shiftZ;
            if (cluster == this.centre || !(this.standsOverWater(cluster) || this.touchesAnother(cluster))) {
                return false;
            }
            int before = this.rehomed;
            this.shoreMargin = 0;
            try {
                if (!this.moveToNearestSpot(cluster, centreX, centreZ, LAND_IN_SIGHT)) {
                    return false;
                }
            } finally {
                this.shoreMargin = SHORE_MARGIN;
            }
            this.rehomed = before;
            this.acrossWater++;
            return true;
        }

        /**
         * The last resort for a group left against a neighbour on an island with no land in sight: it is set into
         * the water at the island's edge, where the least water has to be filled and not too far from where it was
         * generated. The terrain pass builds ground under it down to the bed, with a doorstep and a slope into the
         * water around it, so the island grows by a shore and the village keeps its buildings apart. Returns false,
         * with the group nowhere in particular, when no such spot is free.
         */
        private boolean widenTheShore(Cluster cluster) {
            cluster.dx = this.shiftX;
            cluster.dz = this.shiftZ;
            if (cluster == this.centre || !meantForLand(cluster) || !this.touchesAnother(cluster) || !this.isOnSmallIsland()) {
                return false;
            }
            int bestDx = 0;
            int bestDz = 0;
            double bestCost = Double.POSITIVE_INFINITY;
            for (int dx = -WIDEN_REACH; dx <= WIDEN_REACH; dx += NEAREST_SPOT_STEP) {
                for (int dz = -WIDEN_REACH; dz <= WIDEN_REACH; dz += NEAREST_SPOT_STEP) {
                    double distanceCost = WIDEN_DISTANCE_COST * Math.hypot(dx, dz);
                    if (dx * dx + dz * dz > WIDEN_REACH * WIDEN_REACH || distanceCost >= bestCost) {
                        continue;
                    }
                    cluster.dx = this.shiftX + dx;
                    cluster.dz = this.shiftZ + dz;
                    if (!this.withinReach(cluster.moved()) || this.touchesAnother(cluster)) {
                        continue;
                    }
                    double water = this.waterToFill(cluster);
                    if (!Double.isNaN(water) && water + distanceCost < bestCost) {
                        bestCost = water + distanceCost;
                        bestDx = dx;
                        bestDz = dz;
                    }
                }
            }
            if (bestCost == Double.POSITIVE_INFINITY) {
                return false;
            }
            cluster.dx = this.shiftX + bestDx;
            cluster.dz = this.shiftZ + bestDz;
            cluster.widensShore = true;
            for (Stack stack : cluster.stacks) {
                stack.fixed = stack.base != null && this.seat(stack) == Fit.WET;
            }
            if (Groundwork.DEBUG) {
                Groundwork.LOGGER.info("Village group generated at {}..{} {}..{} has no land to go to; moved {} {} into the water by the shore",
                        cluster.box.minX(), cluster.box.maxX(), cluster.box.minZ(), cluster.box.maxZ(), bestDx, bestDz);
            }
            this.settle(cluster);
            this.widening++;
            return true;
        }

        /**
         * True when the village stands on an island too small for it: the dry land its centre stands on, followed
         * on the coarse grid as far as the village's buildings may go, is less than {@link #ISLAND_ROOM} times the
         * room its land buildings need, each group's box with half of {@link #BUILDING_GAP} on every side. A
         * village on a mainland shore has that much land behind it, however crowded its shore is, and no shore is
         * widened for it. Worked out once, and only when a group has come to its last resort.
         */
        private boolean isOnSmallIsland() {
            if (this.onSmallIsland == null) {
                int needed = 0;
                for (Cluster cluster : this.clusters) {
                    if (meantForLand(cluster)) {
                        needed += (cluster.box.getXSpan() + BUILDING_GAP) * (cluster.box.getZSpan() + BUILDING_GAP);
                    }
                }
                int enough = (int) Math.ceil(ISLAND_ROOM * needed);
                BoundingBox centreBox = this.centre.box.moved(this.shiftX, 0, this.shiftZ);
                int[] centre = {centreBox.minX(), centreBox.minZ(), centreBox.maxX(), centreBox.maxZ()};
                int[] reach = {this.startMinX - REFERENCE_REACH, this.startMinZ - REFERENCE_REACH, this.startMinX + 15 + REFERENCE_REACH,
                        this.startMinZ + 15 + REFERENCE_REACH};
                int land = VillageSeat.landInReach(centre, reach, GRID_STEP, enough, (x, z) -> this.isWet(this.ground(x, z)));
                this.onSmallIsland = land > 0 && land < enough;
                if (Groundwork.DEBUG) {
                    Groundwork.LOGGER.info("Village land: {} blocks of dry land joined to its centre, counted up to the {} that make it no small island",
                            land, enough);
                }
            }
            return this.onSmallIsland;
        }

        /**
         * The blocks of water under the ground floors of a group where it stands now, read on the coarse grid. NaN
         * when no building of the group touches dry land there: ground made in open water widens nothing.
         */
        private double waterToFill(Cluster cluster) {
            double water = 0.0;
            boolean touchesLand = false;
            for (Stack stack : cluster.stacks) {
                if (stack.base == null) {
                    continue;
                }
                for (int[] rectangle : stack.base.footprintRectangles()) {
                    for (int x = ceilToGrid(rectangle[0] + cluster.dx - SHORE_MARGIN); x <= rectangle[2] + cluster.dx + SHORE_MARGIN; x += GRID_STEP) {
                        for (int z = ceilToGrid(rectangle[1] + cluster.dz - SHORE_MARGIN); z <= rectangle[3] + cluster.dz + SHORE_MARGIN; z += GRID_STEP) {
                            NaturalHeights.Column column = this.ground(x, z);
                            if (this.isWet(column)) {
                                water += column.waterDepth() * GRID_STEP * GRID_STEP;
                            } else {
                                touchesLand = true;
                            }
                        }
                    }
                }
            }
            return touchesLand ? water : Double.NaN;
        }

        /** True when a building of the group has natural water under its ground floor where the group now stands. */
        private boolean standsOverWater(Cluster cluster) {
            for (Stack stack : cluster.stacks) {
                if (stack.base != null && VillageSeat.overWater(stack.base.footprintRectangles(), cluster.dx, cluster.dz, 0, this::isWetExactly)) {
                    return true;
                }
            }
            return false;
        }

        private void settleOnNearestSpot(Cluster cluster) {
            if (Groundwork.DEBUG) {
                Groundwork.LOGGER.info("Village group generated at {}..{} {}..{} fits nowhere along its line; moved {} {} to the nearest spot",
                        cluster.box.minX(), cluster.box.maxX(), cluster.box.minZ(), cluster.box.maxZ(), cluster.dx - this.shiftX, cluster.dz - this.shiftZ);
            }
            for (Stack stack : cluster.stacks) {
                stack.fixed = false;
            }
            this.settle(cluster);
            this.rehomed++;
        }

        /**
         * True when no building of a group is built for water. A boat, a raft, a pier or a hut raised on legs is
         * meant to be where it is, water and all.
         */
        private static boolean meantForLand(Cluster cluster) {
            for (Stack stack : cluster.stacks) {
                for (PieceTemplate piece : stack.grounded) {
                    if (piece.anatomy().isWatercraft() || piece.anatomy().standsOnLegs()) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void settle(Cluster cluster) {
            cluster.pinned = false;
            if (cluster.dx != this.shiftX || cluster.dz != this.shiftZ) {
                this.moved++;
            }
        }

        private boolean withinReach(BoundingBox moved) {
            return moved.minX() >= this.startMinX - REFERENCE_REACH && moved.maxX() <= this.startMinX + 15 + REFERENCE_REACH
                    && moved.minZ() >= this.startMinZ - REFERENCE_REACH && moved.maxZ() <= this.startMinZ + 15 + REFERENCE_REACH;
        }

        private boolean touchesAnother(Cluster cluster) {
            for (Cluster other : this.clusters) {
                if (other != cluster && cluster.crowds(other)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Roughly how many blocks of ground a spot needs moved, from the coarse height grid: lifting or lowering each
         * house to the village's hill, building up where the ground falls away around it, and evening out uneven
         * ground under it. NaN when the spot is by water.
         */
        private double earthwork(Cluster cluster) {
            double total = 0.0;
            for (Stack stack : cluster.stacks) {
                if (stack.base == null) {
                    continue;
                }
                Spot spot = this.survey(stack);
                if (spot == null) {
                    return Double.NaN;
                }
                double hill = this.hillAt(middleX(stack.box) + cluster.dx, middleZ(stack.box) + cluster.dz);
                double planned = Math.clamp(spot.floor(), hill - LEVEL_SPREAD, hill + LEVEL_SPREAD);
                total += Math.abs(planned - spot.floor())
                        + 0.5 * Math.max(0.0, planned - spot.lowestAround() - EASY_DROP)
                        + 0.5 * Math.max(0, spot.relief() - EASY_DROP);
            }
            return total;
        }

        /** The ground under a stack's main building and just around it, from the coarse grid. Null by water. */
        private @Nullable Spot survey(Stack stack) {
            int[] outline = outline(stack.base.footprintRectangles());
            int minX = outline[0] + stack.cluster.dx;
            int minZ = outline[1] + stack.cluster.dz;
            int maxX = outline[2] + stack.cluster.dx;
            int maxZ = outline[3] + stack.cluster.dz;
            List<Integer> floors = new ArrayList<>();
            int lowestAround = Integer.MAX_VALUE;
            for (int x = ceilToGrid(minX - LOOKAROUND); x <= maxX + LOOKAROUND; x += GRID_STEP) {
                for (int z = ceilToGrid(minZ - LOOKAROUND); z <= maxZ + LOOKAROUND; z += GRID_STEP) {
                    NaturalHeights.Column column = this.ground(x, z);
                    boolean inside = x >= minX && x <= maxX && z >= minZ && z <= maxZ;
                    if (this.isWet(column)) {
                        boolean onShore = x >= minX - this.shoreMargin && x <= maxX + this.shoreMargin && z >= minZ - this.shoreMargin && z <= maxZ + this.shoreMargin;
                        if (onShore) {
                            return null;
                        }
                    } else if (inside) {
                        floors.add(column.floor());
                    } else {
                        lowestAround = Math.min(lowestAround, column.floor());
                    }
                }
            }
            NaturalHeights.Column middle = this.ground((minX + maxX) >> 1, (minZ + maxZ) >> 1);
            if (this.isWet(middle)) {
                return null;
            }
            floors.add(middle.floor());
            floors.sort(Integer::compare);
            int floor = floors.get(floors.size() / 2);
            return new Spot(floor, floors.getLast() - floors.getFirst(), lowestAround == Integer.MAX_VALUE ? floor : lowestAround);
        }

        /** Seats every building of a group on its spot, read exactly: the worst fit of any of them. */
        private Fit seatAll(Cluster cluster) {
            Fit worst = Fit.GOOD;
            for (Stack stack : cluster.stacks) {
                Fit fit = this.seat(stack);
                if (fit == Fit.WET) {
                    return Fit.WET;
                }
                if (fit == Fit.STEEP) {
                    worst = Fit.STEEP;
                }
            }
            return worst;
        }

        /** Fits the village's hill through the natural ground under every building where it was generated. */
        private void fitHill() {
            for (Cluster cluster : this.clusters) {
                for (Stack stack : cluster.stacks) {
                    if (stack.base == null) {
                        continue;
                    }
                    Spot spot = this.survey(stack);
                    if (spot != null) {
                        this.hill.add(middleX(stack.box) + cluster.dx, middleZ(stack.box) + cluster.dz, spot.floor(), (double) stack.box.getXSpan() * stack.box.getZSpan());
                    }
                }
            }
            this.hill.settle();
        }

        /** The village's hill at a spot, or the natural ground there when no building is near enough to tell. */
        private double hillAt(double x, double z) {
            double height = this.hill.at(x, z);
            return Double.isNaN(height) ? this.ground((int) Math.floor(x), (int) Math.floor(z)).floor() : height;
        }

        /**
         * Sets every house's floor. Each starts at its own natural ground, kept within {@link #LEVEL_SPREAD} of the
         * village's hill; then neighbours are nudged towards each other until no two differ by more than one block
         * per block of ground between them (plus one). Evening out wins over the hill: a house may end up anywhere
         * between its own ground and the hill, and a few blocks beyond, but never more than {@code maxLift} from its
         * own ground. Neighbours that cannot meet within that keep a step between them. Houses at the water's edge
         * never move. Small parts follow the ground the terrain pass will shape around them.
         */
        private void levelHeights(int maxLift) {
            List<Stack> seated = this.seated();
            int count = seated.size();
            double[] hill = new double[count];
            double[] floor = this.settledFloors(seated, hill, maxLift);
            boolean[] fixed = new boolean[count];
            for (int i = 0; i < count; i++) {
                Stack stack = seated.get(i);
                fixed[i] = stack.fixed;
                stack.dy = (int) floor[i] - stack.base.groundTopY();
                if (Groundwork.DEBUG) {
                    BoundingBox box = stack.moved();
                    Groundwork.LOGGER.info("Village house {} {}..{} {}..{} {}..{}: natural {}, hill {}, floor {} (generated at {}){}", i, box.minX(), box.maxX(),
                            box.minZ(), box.maxZ(), box.minY(), box.maxY(), stack.naturalFloor, Math.round(hill[i]), stack.base.groundTopY() + stack.dy,
                            stack.base.groundTopY(), fixed[i] ? " (kept in place)" : stack.cluster.pinned ? " (left where generated)" : "");
                }
            }
            TerrainShape shaped = this.shapedGround(seated);
            for (Cluster cluster : this.clusters) {
                for (Stack stack : cluster.stacks) {
                    if (stack.base == null) {
                        stack.dy = this.smallPartRise(stack, shaped);
                        for (Stack other : cluster.stacks) {
                            if (other != stack && overlapX(stack.box, other.box) > 0 && overlapZ(stack.box, other.box) > 0) {
                                stack.dy = clearOf(stack, other, stack.dy);
                            }
                        }
                    }
                    if (Groundwork.DEBUG && stack.base == null) {
                        BoundingBox box = stack.moved();
                        Groundwork.LOGGER.info("Village part {}..{} {}..{} {}..{}: {}{}", box.minX(), box.maxX(), box.minY(), box.maxY(), box.minZ(), box.maxZ(),
                                stack.pieces.getFirst().getElement(), cluster.pinned ? " (kept in place)" : "");
                    }
                }
            }
        }

        /**
         * On ground too steep for two close neighbours to meet within the lift limit, a step is left between their
         * floors: a terrace wall. Here the outer one of such a pair is moved straight away from the other, far
         * enough for the ground between them to take the step as a slope, when there is a good spot to move it to
         * and the village as a whole ends up with less of a step for it. Worst pair first, a few groups at most.
         */
        private void makeRoomOnSteepGround(int maxLift, double centreX, double centreZ) {
            List<Stack> seated = this.seated();
            double[] hill = new double[seated.size()];
            double[] floor = this.settledFloors(seated, hill, maxLift);
            double steps = terraces(seated, floor);
            Set<Long> triedPairs = new HashSet<>();
            for (int move = 0; move < ROOM_MOVES; move++) {
                int[] pair = worstTerrace(seated, floor, triedPairs);
                if (pair == null) {
                    return;
                }
                triedPairs.add((long) pair[0] << 32 | pair[1]);
                Stack first = seated.get(pair[0]);
                Stack second = seated.get(pair[1]);
                boolean firstIsOuter = this.fromCentre(first, centreX, centreZ) >= this.fromCentre(second, centreX, centreZ);
                Stack outer = firstIsOuter ? first : second;
                Stack inner = firstIsOuter ? second : first;
                double step = Math.abs(floor[pair[0]] - floor[pair[1]]) - Math.max(1.0, gap(first.moved(), second.moved()) - 1.0);
                double[] roomier = this.withMoreRoom(outer, inner, step, seated, steps, maxLift);
                if (roomier == null && this.fromCentre(inner, centreX, centreZ) > 1.0) {
                    roomier = this.withMoreRoom(inner, outer, step, seated, steps, maxLift);
                }
                if (roomier != null) {
                    floor = roomier;
                    steps = terraces(seated, floor);
                    triedPairs.clear();
                }
            }
        }

        private double fromCentre(Stack stack, double centreX, double centreZ) {
            return stack.cluster == this.centre ? 0.0 : Math.hypot(middleX(stack.moved()) - centreX, middleZ(stack.moved()) - centreZ);
        }

        /**
         * Moves a stack's group away from another stack by enough to hold a step, and a little further if that does
         * not do. Returns the floors of the village with the group in its new place, or null with the group back
         * where it was when no spot leaves the village with less of a step.
         */
        private double @Nullable [] withMoreRoom(Stack stack, Stack from, double step, List<Stack> seated, double steps, int maxLift) {
            Cluster cluster = stack.cluster;
            if (cluster == this.centre || cluster == from.cluster || cluster.pinned || !meantForLand(cluster)) {
                return null;
            }
            double awayX = middleX(stack.moved()) - middleX(from.moved());
            double awayZ = middleZ(stack.moved()) - middleZ(from.moved());
            double length = Math.hypot(awayX, awayZ);
            if (length < 1.0) {
                return null;
            }
            int fromDx = cluster.dx;
            int fromDz = cluster.dz;
            double[] hill = new double[seated.size()];
            for (int room = (int) Math.ceil(step); room <= MOST_ROOM; room += 2) {
                cluster.dx = fromDx + (int) Math.round(awayX / length * room);
                cluster.dz = fromDz + (int) Math.round(awayZ / length * room);
                if (!this.withinReach(cluster.moved()) || this.touchesAnother(cluster) || this.seatAll(cluster) != Fit.GOOD) {
                    continue;
                }
                double[] floor = this.settledFloors(seated, hill, maxLift);
                if (terraces(seated, floor) < steps - 0.5) {
                    if (fromDx == this.shiftX && fromDz == this.shiftZ) {
                        this.moved++;
                    }
                    this.givenRoom++;
                    this.roomGiven += room;
                    return floor;
                }
            }
            cluster.dx = fromDx;
            cluster.dz = fromDz;
            this.seatAll(cluster);
            return null;
        }

        /** The two neighbours in different groups with the tallest terrace between them, or null when there is none. */
        private static int @Nullable [] worstTerrace(List<Stack> seated, double[] floor, Set<Long> tried) {
            int[] worst = null;
            double worstStep = TERRACE;
            for (int i = 0; i < seated.size(); i++) {
                for (int j = i + 1; j < seated.size(); j++) {
                    if (seated.get(i).cluster == seated.get(j).cluster || tried.contains((long) i << 32 | j)) {
                        continue;
                    }
                    double gap = gap(seated.get(i).moved(), seated.get(j).moved());
                    double step = VillageSeat.stepLeft(floor[i] - floor[j], gap);
                    if (gap <= TERRACE_REACH && step >= worstStep) {
                        worst = new int[]{i, j};
                        worstStep = step;
                    }
                }
            }
            return worst;
        }

        /**
         * How much of a step the village's floors leave between neighbours in all. A step counts in full between
         * close neighbours and less the further apart they stand, as it does when the floors are evened out.
         */
        private static double terraces(List<Stack> seated, double[] floor) {
            double total = 0.0;
            for (int i = 0; i < seated.size(); i++) {
                for (int j = i + 1; j < seated.size(); j++) {
                    double gap = gap(seated.get(i).moved(), seated.get(j).moved());
                    if (gap <= MAX_GRADE_REACH) {
                        total += VillageSeat.stepLeft(floor[i] - floor[j], gap) * Math.min(1.0, FULL_PULL_GAP / (gap + 1.0));
                    }
                }
            }
            return total;
        }

        /** Every stack with a main building, the ones whose floors are levelled. */
        private List<Stack> seated() {
            List<Stack> seated = new ArrayList<>();
            for (Cluster cluster : this.clusters) {
                for (Stack stack : cluster.stacks) {
                    if (stack.base != null) {
                        seated.add(stack);
                    }
                }
            }
            return seated;
        }

        /**
         * The floor every house would get where the groups stand now, in whole blocks. Nothing is moved.
         *
         * @param hill filled with the height of the village's hill at each house
         */
        private double[] settledFloors(List<Stack> seated, double[] hill, int maxLift) {
            int count = seated.size();
            double[] floor = new double[count];
            boolean[] fixed = new boolean[count];
            VillageSeat.Range[] range = new VillageSeat.Range[count];
            for (int i = 0; i < count; i++) {
                Stack stack = seated.get(i);
                fixed[i] = stack.fixed;
                if (!fixed[i]) {
                    stack.naturalFloor = this.exactFloor(stack);
                }
                hill[i] = this.hillAt(middleX(stack.box) + stack.cluster.dx, middleZ(stack.box) + stack.cluster.dz);
                range[i] = VillageSeat.floorRange(stack.naturalFloor, hill[i], LEVEL_SPREAD, maxLift);
                double byTheHill = Math.clamp(stack.naturalFloor, hill[i] - LEVEL_SPREAD, hill[i] + LEVEL_SPREAD);
                floor[i] = fixed[i] ? this.keptFloor(stack) : this.levelled(stack, range[i], byTheHill);
            }
            for (int round = 0; round < EVEN_OUT_ROUNDS; round++) {
                boolean changed = false;
                for (int i = 0; i < count; i++) {
                    for (int j = i + 1; j < count; j++) {
                        if (fixed[i] && fixed[j]) {
                            continue;
                        }
                        double gap = gap(seated.get(i).moved(), seated.get(j).moved());
                        if (gap > MAX_GRADE_REACH) {
                            continue;
                        }
                        double allowed = Math.max(1.0, MAX_GRADE * (gap - 1.0));
                        double difference = floor[i] - floor[j];
                        double excess = Math.abs(difference) - allowed;
                        if (excess <= 0.01) {
                            continue;
                        }
                        double towardsJ = -Math.signum(difference);
                        double pull = excess * Math.min(1.0, FULL_PULL_GAP / (gap + 1.0));
                        if (fixed[i]) {
                            floor[j] -= towardsJ * pull;
                        } else if (fixed[j]) {
                            floor[i] += towardsJ * pull;
                        } else {
                            floor[i] += towardsJ * pull / 2.0;
                            floor[j] -= towardsJ * pull / 2.0;
                        }
                        changed = true;
                    }
                }
                changed |= keepApart(seated, floor, fixed);
                for (int i = 0; i < count; i++) {
                    if (!fixed[i]) {
                        // Neighbours may also pull a house anywhere between its own ground and the hill.
                        floor[i] = this.levelled(seated.get(i), range[i], floor[i]);
                    }
                }
                if (!changed) {
                    break;
                }
            }
            // Never into each other, whatever the hill and the neighbours want: settled again in whole blocks.
            for (int i = 0; i < count; i++) {
                floor[i] = Math.round(floor[i]);
            }
            for (int round = 0; round < EVEN_OUT_ROUNDS && keepApart(seated, floor, fixed); round++) {
                for (int i = 0; i < count; i++) {
                    floor[i] = Math.round(floor[i]);
                }
            }
            return floor;
        }

        /**
         * The natural ground a house stands on at its final spot: the median of every dry column under its ground
         * floor. Spots are compared on a coarse grid, which is close enough to choose between them, but the lift
         * limit is promised against the ground itself, and on a slope the grid's median can be two blocks off it.
         */
        private int exactFloor(Stack stack) {
            List<Integer> floors = new ArrayList<>();
            for (int[] rectangle : stack.base.footprintRectangles()) {
                int minX = rectangle[0] + stack.cluster.dx;
                int minZ = rectangle[1] + stack.cluster.dz;
                int maxX = rectangle[2] + stack.cluster.dx;
                int maxZ = rectangle[3] + stack.cluster.dz;
                this.heights.expect(new Rect(minX, minZ, maxX, maxZ));
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        NaturalHeights.Column column = this.heights.at(x, z);
                        if (!column.isWet()) {
                            floors.add(column.floor());
                        }
                    }
                }
            }
            if (floors.isEmpty()) {
                return stack.naturalFloor;
            }
            floors.sort(Integer::compare);
            return floors.get(floors.size() / 2);
        }

        /**
         * The floor of a building that stays by the water. Where it was generated that is the height the game gave
         * it. In a village that came ashore as a whole it stands somewhere else, and takes the height the game
         * would have given it there: the top of the columns under its ground floor, water included. So does a
         * building set into the water to widen the shore, one block higher.
         */
        private int keptFloor(Stack stack) {
            if (this.shiftX == 0 && this.shiftZ == 0 && !stack.cluster.widensShore) {
                return stack.base.groundTopY();
            }
            List<Integer> tops = new ArrayList<>();
            int waterline = NO_WATER;
            for (int[] rectangle : stack.base.footprintRectangles()) {
                for (int x = rectangle[0]; x <= rectangle[2]; x++) {
                    for (int z = rectangle[1]; z <= rectangle[3]; z++) {
                        boolean wet = this.isWetExactly(x + stack.cluster.dx, z + stack.cluster.dz);
                        int top = this.heights.at(x + stack.cluster.dx, z + stack.cluster.dz).surface();
                        tops.add(top);
                        if (wet) {
                            waterline = Math.max(waterline, top);
                        }
                    }
                }
            }
            tops.sort(Integer::compare);
            int middle = tops.get(tops.size() / 2);
            // Ground made to widen a shore stands a block out of the water, as a beach does.
            return stack.cluster.widensShore && waterline != NO_WATER ? Math.max(middle, waterline + 1) : middle;
        }

        /**
         * Two stacks whose boxes still overlap from above where they stand (a house on a terrace over the edge of
         * the one below, left together because nothing else had room) may come closer in height, but never so close
         * that the boxes meet, and never further apart. Moves any pair that breaks this back into line, and returns
         * whether anything moved.
         */
        private static boolean keepApart(List<Stack> seated, double[] floor, boolean[] fixed) {
            boolean moved = false;
            for (int i = 0; i < seated.size(); i++) {
                for (int j = 0; j < seated.size(); j++) {
                    Stack upper = seated.get(i);
                    Stack lower = seated.get(j);
                    BoundingBox upperBox = upper.placed();
                    BoundingBox lowerBox = lower.placed();
                    if (i == j || upperBox.minY() <= lowerBox.maxY() || overlapX(upperBox, lowerBox) == 0 || overlapZ(upperBox, lowerBox) == 0) {
                        continue;
                    }
                    // The upper stack may sink towards the lower one, but never rise away from it: the part of it
                    // that reaches over the lower one would be left hanging in the air. It keeps at least one block
                    // of ground above the lower box, because the lower piece clears its whole box when placed.
                    int gapBetween = upper.box.minY() - lower.box.maxY() - 1;
                    double room = Math.max(0, gapBetween - 1);
                    double upperRise = floor[i] - upper.base.groundTopY();
                    double lowerRise = floor[j] - lower.base.groundTopY();
                    double sink = lowerRise - upperRise;
                    double excess = sink > room ? sink - room : Math.min(0.0, sink);
                    if (Math.abs(excess) <= 0.01 || (fixed[i] && fixed[j])) {
                        continue;
                    }
                    // A positive excess pushes the upper stack up and the lower one down; a negative one the reverse.
                    if (fixed[i]) {
                        floor[j] -= excess;
                    } else if (fixed[j]) {
                        floor[i] += excess;
                    } else {
                        floor[i] += excess / 2.0;
                        floor[j] -= excess / 2.0;
                    }
                    moved = true;
                }
            }
            return moved;
        }

        /** A small part's rise, limited so its box never meets another stack's box it overlaps from above or below. */
        private static int clearOf(Stack part, Stack other, int rise) {
            if (part.box.minY() > other.box.maxY()) {
                return Math.max(rise, other.dy - (part.box.minY() - other.box.maxY() - 1));
            }
            if (part.box.maxY() < other.box.minY()) {
                return Math.min(rise, other.dy + (other.box.minY() - part.box.maxY() - 1));
            }
            // Side by side in the same space: only possible for parts generated inside each other; keep them together.
            return other.dy;
        }

        /**
         * A floor kept within its range, and never sunk below the sea on dry land. A beach one block under the sea
         * line counts too: the terrain pass never digs below the water line, so a floor sunk under it would leave
         * the beach standing inside the house.
         */
        private double levelled(Stack stack, VillageSeat.Range range, double floor) {
            double result = range.clamp(floor);
            if (stack.naturalFloor >= this.seaLevel) {
                result = Math.max(result, this.seaLevel);
            } else if (stack.naturalFloor >= this.seaLevel - 1) {
                result = Math.max(result, stack.naturalFloor);
            }
            return result;
        }

        /**
         * Lamps, villager markers and other small parts keep their height above the ground, measured against the
         * ground the terrain pass will leave at their new spot. By water they keep their height. Read exactly, not
         * from the coarse grid, so a lamp is never left in a pit or on a post.
         */
        private int smallPartRise(Stack stack, TerrainShape shaped) {
            int x = centreX(stack.box);
            int z = centreZ(stack.box);
            NaturalHeights.Column before = this.heights.at(x, z);
            NaturalHeights.Column after = this.heights.at(x + stack.cluster.dx, z + stack.cluster.dz);
            if (this.isWet(before) || this.isWet(after)) {
                return 0;
            }
            return shaped.surface(x + stack.cluster.dx, z + stack.cluster.dz) - before.floor();
        }

        /** The ground as the terrain pass will shape it around the houses, now that their heights are settled. */
        private TerrainShape shapedGround(List<Stack> seated) {
            GroundworkSettings.Terrain settings = Groundwork.settings().terrain();
            List<PieceShape> houses = new ArrayList<>();
            for (Stack stack : seated) {
                for (PieceTemplate template : stack.grounded) {
                    houses.add(template.shape(houses.size(), stack.cluster.dx, stack.dy, stack.cluster.dz, 0));
                }
            }
            StructureShape.Traits traits = new StructureShape.Traits(0L, true, false, settings.cutHills(), null, 1.0, this.startMinX, this.startMinZ);
            StructureShape village = StructureShape.of(traits, houses, settings, this.heights, this.heights.world());
            return TerrainShape.of(List.of(village), this.heights, this.outline, this.heights.world());
        }

        /** Horizontal distance between two boxes; 0 when they touch or overlap. */
        private static double gap(BoundingBox a, BoundingBox b) {
            int dx = Math.max(0, Math.max(a.minX() - b.maxX(), b.minX() - a.maxX()) - 1);
            int dz = Math.max(0, Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ()) - 1);
            return Math.sqrt(dx * dx + dz * dz);
        }

        /**
         * Seats a stack's main building on the natural ground of its new spot: the median ground height under its
         * ground floor, read exactly where the coarse grid could miss something. Small parts always fit; they are
         * set after the houses.
         */
        private Fit seat(Stack stack) {
            if (stack.base == null) {
                return Fit.GOOD;
            }
            int dx = stack.cluster.dx;
            int dz = stack.cluster.dz;
            List<Integer> floors = new ArrayList<>();
            List<int[]> groundFloor = stack.base.footprintRectangles();
            boolean byWater = false;
            int waterline = NO_WATER;
            for (int[] rectangle : groundFloor) {
                int minX = rectangle[0] + dx;
                int minZ = rectangle[1] + dz;
                int maxX = rectangle[2] + dx;
                int maxZ = rectangle[3] + dz;
                // Water is looked for a little beyond the walls too, so no house ends up on a pond's edge.
                for (int x = ceilToGrid(minX - this.shoreMargin); x <= maxX + this.shoreMargin; x += GRID_STEP) {
                    for (int z = ceilToGrid(minZ - this.shoreMargin); z <= maxZ + this.shoreMargin; z += GRID_STEP) {
                        NaturalHeights.Column column = this.ground(x, z);
                        if (this.isWet(column)) {
                            return Fit.WET;
                        }
                        if (x >= minX && x <= maxX && z >= minZ && z <= maxZ) {
                            floors.add(column.floor());
                        }
                    }
                }
                NaturalHeights.Column middle = this.ground((minX + maxX) >> 1, (minZ + maxZ) >> 1);
                if (this.isWet(middle)) {
                    return Fit.WET;
                }
                floors.add(middle.floor());
                int water = this.waterNear(minX, minZ, maxX, maxZ);
                byWater |= water != NO_WATER;
                waterline = Math.max(waterline, water);
            }
            // Near water the coarse grid can miss a pond's edge, so every column under the ground floor is read.
            if (byWater && VillageSeat.overWater(groundFloor, dx, dz, this.shoreMargin, this::isWetExactly)) {
                return Fit.WET;
            }
            // The coarse grid can step over a cliff edge under a building, so its corners are read exactly too, and
            // so is a ring just outside its walls, where a deck or a corner could hang over a drop.
            int lowestAround = Integer.MAX_VALUE;
            for (PieceTemplate piece : stack.grounded) {
                int[] outline = outline(piece.footprintRectangles());
                for (int[] corner : new int[][]{{outline[0], outline[1]}, {outline[2], outline[1]}, {outline[0], outline[3]}, {outline[2], outline[3]}}) {
                    NaturalHeights.Column column = this.heights.at(corner[0] + dx, corner[1] + dz);
                    if (this.isWet(column)) {
                        return Fit.WET;
                    }
                    floors.add(column.floor());
                }
                for (int[] point : ring(outline, RING_MARGIN, RING_STEP)) {
                    NaturalHeights.Column column = this.heights.at(point[0] + dx, point[1] + dz);
                    if (!this.isWet(column)) {
                        lowestAround = Math.min(lowestAround, column.floor());
                    }
                }
            }
            floors.sort(Integer::compare);
            stack.naturalFloor = floors.get(floors.size() / 2);
            boolean straddlesCliff = floors.getLast() - floors.getFirst() > MAX_RELIEF;
            boolean overDrop = lowestAround != Integer.MAX_VALUE && stack.naturalFloor - lowestAround > MAX_DROP;
            overDrop |= waterline != NO_WATER && stack.naturalFloor - waterline > MAX_BANK;
            return straddlesCliff || overDrop ? Fit.STEEP : Fit.GOOD;
        }

        /** Points around a rectangle, {@code margin} blocks outside it, about {@code step} blocks apart. */
        private static List<int[]> ring(int[] outline, int margin, int step) {
            int minX = outline[0] - margin;
            int minZ = outline[1] - margin;
            int maxX = outline[2] + margin;
            int maxZ = outline[3] + margin;
            List<int[]> points = new ArrayList<>();
            for (int x = minX; x <= maxX; x += step) {
                points.add(new int[]{x, minZ});
                points.add(new int[]{x, maxZ});
            }
            for (int z = minZ + step; z < maxZ; z += step) {
                points.add(new int[]{minX, z});
                points.add(new int[]{maxX, z});
            }
            points.add(new int[]{maxX, minZ});
            points.add(new int[]{maxX, maxZ});
            return points;
        }

        /**
         * The highest water surface the coarse height grid shows within a few blocks, ground at the water line
         * included, or {@link #NO_WATER}.
         */
        private int waterNear(int minX, int minZ, int maxX, int maxZ) {
            int surface = NO_WATER;
            for (int x = ceilToGrid(minX - WATER_LOOKOUT); x <= maxX + WATER_LOOKOUT; x += GRID_STEP) {
                for (int z = ceilToGrid(minZ - WATER_LOOKOUT); z <= maxZ + WATER_LOOKOUT; z += GRID_STEP) {
                    NaturalHeights.Column column = this.ground(x, z);
                    if (column.isWet() || column.floor() <= this.seaLevel) {
                        surface = Math.max(surface, column.surface());
                    }
                }
            }
            return surface;
        }

        /**
         * Whether one column is water, read exactly. Only used near water, where the coarse grid can miss a pond's
         * edge; the column's chunk is read whole, in one go, as the terrain pass does by the shore.
         */
        private boolean isWetExactly(int x, int z) {
            int chunkX = x >> 4;
            int chunkZ = z >> 4;
            if (this.exactChunks.add((long) chunkX << 32 | (chunkZ & 0xFFFFFFFFL))) {
                this.heights.prefetch(chunkX << 4, chunkZ << 4, 16, 1);
            }
            return this.isWet(this.heights.at(x, z));
        }

        /** The rectangle around all of a building's ground floor: {minX, minZ, maxX, maxZ}. */
        private static int[] outline(List<int[]> rectangles) {
            int[] outline = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int[] rectangle : rectangles) {
                outline[0] = Math.min(outline[0], rectangle[0]);
                outline[1] = Math.min(outline[1], rectangle[1]);
                outline[2] = Math.max(outline[2], rectangle[2]);
                outline[3] = Math.max(outline[3], rectangle[3]);
            }
            return outline;
        }

        /** Any water at the surface, or ground below the water line (where swamps and beaches make pools). */
        private boolean isWet(NaturalHeights.Column column) {
            return column.isWet() || column.floor() < this.seaLevel - 1;
        }

        /** The natural column at the grid point nearest to a block, read with the rest of its chunk's grid. */
        private NaturalHeights.Column ground(int x, int z) {
            int gridX = Math.round(x / (float) GRID_STEP) * GRID_STEP;
            int gridZ = Math.round(z / (float) GRID_STEP) * GRID_STEP;
            int chunkMinX = gridX & ~15;
            int chunkMinZ = gridZ & ~15;
            if (this.prefetched.add((long) chunkMinX << 32 | (chunkMinZ & 0xFFFFFFFFL))) {
                // The same 5 by 5 grid the terrain pass reads for this chunk later, so this costs nothing extra.
                this.heights.prefetch(chunkMinX, chunkMinZ, 5, GRID_STEP);
            }
            return this.heights.at(gridX, gridZ);
        }

        private List<StructurePiece> build(StructureTemplateManager templates) {
            List<Door> doors = new ArrayList<>();
            List<Door> centreExits = new ArrayList<>();
            List<StructurePiece> result = new ArrayList<>();
            int lowestY = Integer.MAX_VALUE;
            int highestY = Integer.MIN_VALUE;
            for (Cluster cluster : this.clusters) {
                for (Stack stack : cluster.stacks) {
                    for (PoolElementStructurePiece piece : stack.pieces) {
                        piece.move(cluster.dx, stack.dy, cluster.dz);
                        BoundingBox box = piece.getBoundingBox();
                        lowestY = Math.min(lowestY, box.minY());
                        highestY = Math.max(highestY, box.minY() + 4);
                        List<JigsawJunction> kept = new ArrayList<>();
                        for (JigsawJunction junction : piece.getJunctions()) {
                            if (junction.getDestProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) {
                                // Where this piece met a road: its door. The road itself is gone.
                                Door door = new Door(junction.getSourceX() + cluster.dx, junction.getSourceZ() + cluster.dz, box);
                                if (piece == this.centre.pieces.getFirst()) {
                                    // The start piece (the meeting point) is where every path leads.
                                    centreExits.add(door);
                                } else if (box.getXSpan() * box.getZSpan() >= MIN_DOOR_AREA) {
                                    doors.add(door);
                                }
                            } else {
                                kept.add(new JigsawJunction(junction.getSourceX() + cluster.dx, junction.getSourceGroundY() + stack.dy,
                                        junction.getSourceZ() + cluster.dz, junction.getDeltaY(), junction.getDestProjection()));
                            }
                        }
                        piece.getJunctions().clear();
                        piece.getJunctions().addAll(kept);
                    }
                }
            }
            // The start piece stays first: vanilla and other mods treat the first piece as the structure's centre.
            result.add(this.centre.pieces.getFirst());
            for (Cluster cluster : this.clusters) {
                for (PoolElementStructurePiece piece : cluster.pieces) {
                    if (piece != this.centre.pieces.getFirst()) {
                        result.add(piece);
                    }
                }
            }
            RoadSurface surface = this.roadSurface();
            for (PathElement element : this.layPaths(doors, centreExits, surface, lowestY - 6, highestY)) {
                result.add(new PoolElementStructurePiece(templates, element, element.origin(), element.getGroundLevelDelta(), Rotation.NONE,
                        element.box(), JigsawStructure.DEFAULT_LIQUID_SETTINGS));
            }
            return result;
        }

        private List<PathElement> layPaths(List<Door> doors, List<Door> centreExits, RoadSurface surface, int minY, int maxY) {
            BoundingBox area = null;
            for (Cluster cluster : this.clusters) {
                area = area == null ? cluster.moved() : BoundingBox.encapsulating(area, cluster.moved());
            }
            area = area.inflatedBy(ROUTE_MARGIN, 0, ROUTE_MARGIN);
            if (PathRouter.area(area.minX(), area.minZ(), area.maxX(), area.maxZ()) > MAX_ROUTE_AREA) {
                return List.of();
            }
            PathRouter router = new PathRouter(area.minX(), area.minZ(), area.maxX(), area.maxZ());
            for (Cluster cluster : this.clusters) {
                for (PoolElementStructurePiece piece : cluster.pieces) {
                    BoundingBox box = piece.getBoundingBox();
                    if (box.getXSpan() * box.getZSpan() > 1) {
                        router.addBuilding(box);
                    }
                }
            }
            for (Door door : doors) {
                router.openDoor(door.x(), door.z());
            }
            for (Door exit : centreExits) {
                router.openDoor(exit.x(), exit.z());
            }
            BoundingBox centreBox = this.centre.moved();
            int targetX = centreX(centreBox);
            int targetZ = centreZ(centreBox);
            if (centreExits.isEmpty()) {
                centreExits = List.of(new Door(targetX, centreBox.maxZ() + 1, centreBox));
                router.openDoor(targetX, centreBox.maxZ() + 1);
            }
            for (Door exit : centreExits) {
                router.markUsed(exit.x(), exit.z());
            }
            // Nearest doors first, so the paths grow outwards from the centre and later ones join earlier ones.
            doors.sort(Comparator.comparingDouble(door -> Math.hypot(door.x() - targetX, door.z() - targetZ)));
            List<int[]> routes = new ArrayList<>();
            for (Door door : doors) {
                Door nearestExit = centreExits.stream()
                        .min(Comparator.comparingDouble(exit -> Math.hypot(exit.x() - door.x(), exit.z() - door.z()))).orElseThrow();
                int[] route = router.route(door.x(), door.z(), nearestExit.x(), nearestExit.z());
                for (int i = 0; i + 1 < route.length; i += 2) {
                    router.markUsed(route[i], route[i + 1]);
                }
                routes.add(route);
            }
            for (Door exit : centreExits) {
                routes.add(new int[]{exit.x(), exit.z()});
            }
            return tile(brush(router, routes), surface, minY, maxY);
        }

        /** Widens the routes: shared trunks three blocks wide, single paths a plus-shaped brush with worn edges. */
        private static LongSet brush(PathRouter router, List<int[]> routes) {
            LongSet cells = new LongOpenHashSet();
            for (int[] route : routes) {
                for (int i = 0; i + 1 < route.length; i += 2) {
                    int x = route[i];
                    int z = route[i + 1];
                    boolean trunk = router.usage(x, z) >= 2;
                    for (int ox = -1; ox <= 1; ox++) {
                        for (int oz = -1; oz <= 1; oz++) {
                            boolean centre = ox == 0 && oz == 0;
                            boolean edge = ox != 0 && oz != 0;
                            if ((edge && !trunk) || router.isBuilding(x + ox, z + oz)) {
                                continue;
                            }
                            if (!centre && worn(x + ox, z + oz)) {
                                continue;
                            }
                            cells.add(pack(x + ox, z + oz));
                        }
                    }
                }
            }
            return cells;
        }

        private static boolean worn(int x, int z) {
            return PositionMix.fraction(PositionMix.of(WORN_EDGE_SEED, x, z)) < WORN_EDGE;
        }

        /** Splits the path cells into pieces of at most 32 by 32 blocks, so each chunk only looks at nearby paths. */
        private static List<PathElement> tile(LongSet cells, RoadSurface surface, int minY, int maxY) {
            long[] sorted = cells.toLongArray();
            Arrays.sort(sorted);
            Map<Long, IntArrayList> tiles = new TreeMap<>();
            for (long cell : sorted) {
                int x = (int) (cell >> 32);
                int z = (int) cell;
                long tile = (long) (x >> PATH_TILE_BITS) << 32 | ((z >> PATH_TILE_BITS) & 0xFFFFFFFFL);
                IntArrayList list = tiles.computeIfAbsent(tile, key -> new IntArrayList());
                list.add(x);
                list.add(z);
            }
            List<PathElement> elements = new ArrayList<>();
            for (IntArrayList list : tiles.values()) {
                elements.add(new PathElement(list.toIntArray(), surface.blocks(), surface.weights(), minY, maxY));
            }
            return elements;
        }

        private static long pack(int x, int z) {
            return (long) x << 32 | (z & 0xFFFFFFFFL);
        }

        /**
         * The blocks the village's streets were made of, such as dirt paths, a coarse and rooted dirt mix, or smooth
         * sandstone, with how much of the paths each is to make up. Only what one walks on counts: plain grass and
         * other living ground in the street pieces is left out, and so are the fields some streets have beside
         * them (farmland, and crops, which have no body). A village whose streets hold nothing else gets dirt paths.
         */
        private RoadSurface roadSurface() {
            GroundBlend.Weights streetBlocks = new GroundBlend.Weights();
            for (PoolElementStructurePiece road : this.roads) {
                PieceTemplate template = PieceTemplate.of(road);
                if (template == null) {
                    continue;
                }
                List<StructureTemplate.Palette> palettes = ((StructureTemplateAccess) template.template()).groundwork$palettes();
                if (palettes.isEmpty()) {
                    continue;
                }
                for (StructureTemplate.StructureBlockInfo info : palettes.getFirst().blocks()) {
                    BlockState state = info.state();
                    if (state.isAir() || state.is(Blocks.JIGSAW) || state.is(Blocks.STRUCTURE_VOID) || state.canBeReplaced()
                            || !state.getFluidState().isEmpty() || state.hasProperty(BlockStateProperties.SNOWY)
                            || state.is(Blocks.FARMLAND) || state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
                        continue;
                    }
                    streetBlocks.add(state.getBlock().defaultBlockState(), 1);
                }
            }
            GroundBlend mix = streetBlocks.blend(LEAST_STREET_SHARE, false);
            if (!mix.isKnown()) {
                return new RoadSurface(List.of(Blocks.DIRT_PATH.defaultBlockState()), List.of(1));
            }
            List<BlockState> blocks = new ArrayList<>();
            List<Integer> weights = new ArrayList<>();
            for (int kind = 0; kind < mix.kinds(); kind++) {
                blocks.add(mix.kind(kind));
                weights.add(mix.rolls(kind));
            }
            return new RoadSurface(blocks, weights);
        }

        private static double middleX(BoundingBox box) {
            return (box.minX() + box.maxX()) / 2.0;
        }

        private static double middleZ(BoundingBox box) {
            return (box.minZ() + box.maxZ()) / 2.0;
        }

        private static int centreX(BoundingBox box) {
            return (box.minX() + box.maxX()) >> 1;
        }

        private static int centreZ(BoundingBox box) {
            return (box.minZ() + box.maxZ()) >> 1;
        }

        private static int ceilToGrid(int value) {
            return Math.floorDiv(value + GRID_STEP - 1, GRID_STEP) * GRID_STEP;
        }
    }
}
