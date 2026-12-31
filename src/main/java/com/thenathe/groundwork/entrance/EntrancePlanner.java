package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.PositionMix;
import com.thenathe.groundwork.api.PlannedPart;
import com.thenathe.groundwork.api.SurfacePart;
import com.thenathe.groundwork.entrance.SiteChooser.OceanMode;
import com.thenathe.groundwork.entrance.SiteChooser.Outcome;
import com.thenathe.groundwork.terrain.Box;
import com.thenathe.groundwork.terrain.Dimensions;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.Rect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Gives new underground structure starts their surface entrance.
 *
 * <p>Called once per chunk, right after the game has created that chunk's structure starts. Everything decided here
 * comes from the world seed, the config, the registries and the underground start's pieces, so every thread and
 * every run decides the same.
 */
public final class EntrancePlanner {
    public static final Identifier WELL_JIGSAW = Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "well");
    public static final Identifier DOOR_JIGSAW = Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "door");

    /** A chunk hears about structures that start within 8 chunks; the terrain pass needs room for its slopes inside that. */
    static final int REACH_FROM_START_CHUNK = 96;
    /** Chunks around the building in which no other surface structure may start; villages spread much further. */
    private static final int NEIGHBOUR_CHUNKS = 2;
    private static final int VILLAGE_CHUNKS = 5;
    private static final int JOIN_REACH_UP_AND_DOWN = 8;
    /** The bed is read under the building only; around it the island's foot may have to go this much deeper. */
    private static final int ISLE_DEPTH_SLACK = 8;

    private EntrancePlanner() {
    }

    /**
     * What was decided for one underground structure start.
     *
     * @param kind  null when the structure is not of a kind that gets entrances
     * @param start the entrance's own structure start, when one is built
     * @param part  what the surface-part API reports for it
     */
    public record Decision(@Nullable EntranceKind kind, @Nullable Outcome outcome, @Nullable StructureStart start, @Nullable SurfacePart part) {
        static final Decision NOT_A_KIND = new Decision(null, null, null, null);

        public boolean built() {
            return this.start != null;
        }
    }

    /** The world generation services a decision needs. */
    public record Context(RegistryAccess registries, ChunkGenerator generator, ChunkGeneratorStructureState state,
                          StructureTemplateManager templates, LevelHeightAccessor heightAccessor, ResourceKey<Level> dimension) {
    }

    /** Adds an entrance start beside every new underground start of this chunk that gets one. */
    public static void addEntrances(ChunkAccess chunk, StructureManager structureManager, Context context, ResourceKey<Level> dimension) {
        EntranceSettings settings = Entrances.settings();
        if (!settings.enabled() || chunk.getAllStarts().isEmpty() || !Dimensions.isShaped(context.state().randomState())) {
            return;
        }
        long began = GenerationTimer.now();
        try {
            for (StructureStart host : List.copyOf(chunk.getAllStarts().values())) {
                if (host.getPieces().isEmpty() || !host.getChunkPos().equals(chunk.getPos())) {
                    continue;
                }
                Decision decision = decide(host, context, settings);
                if (!decision.built() || chunk.getStartForStructure(decision.start().getStructure()) != null) {
                    continue;
                }
                structureManager.setStartForStructure(decision.start().getStructure(), decision.start(), chunk);
                SurfacePartIndex.of(dimension).add(decision.part());
                if (Groundwork.DEBUG) {
                    SurfacePart part = decision.part();
                    Groundwork.LOGGER.info("Entrance for {} at chunk {}: {}, {} with its door at {}", part.structure(), chunk.getPos(),
                            decision.outcome().description(), part.design(), part.door());
                }
            }
        } catch (RuntimeException e) {
            Groundwork.warnOnce("entrance", "Groundwork could not plan an entrance in chunk " + chunk.getPos() + "; none was built", e);
        } finally {
            GenerationTimer.Part.ENTRANCES.addSince(began);
        }
    }

    /**
     * The entrances that the chunks of a rectangle have or will have, without asking those chunks. Each underground
     * start is made here just as the game makes it, and then decided like any other.
     */
    public static List<PlannedPart> planned(ServerLevel level, ChunkPos first, ChunkPos last, Predicate<Identifier> kinds) {
        EntranceSettings settings = Entrances.settings();
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        if (!settings.enabled() || !Dimensions.isShaped(state.randomState()) || !level.getServer().getWorldGenSettings().options().generateStructures()) {
            return List.of();
        }
        Context context = new Context(level.registryAccess(), level.getChunkSource().getGenerator(), state, level.getStructureTemplateManager(), level, level.dimension());
        List<StructureSet> sets = state.possibleStructureSets().stream().map(Holder::value).filter(set -> hasKind(set, settings, kinds)).toList();
        List<PlannedPart> parts = new ArrayList<>();
        for (int x = first.x(); x <= last.x(); x++) {
            for (int z = first.z(); z <= last.z(); z++) {
                for (StructureSet set : sets) {
                    if (!set.placement().isStructureChunk(state, x, z)) {
                        continue;
                    }
                    ChunkPos chunk = new ChunkPos(x, z);
                    try {
                        Decision decision = KnownDecisions.of(set, chunk, context, settings);
                        if (decision.built() && kinds.test(decision.part().kind())) {
                            parts.add(new PlannedPart(decision.part(), decision.start()));
                        }
                    } catch (RuntimeException e) {
                        Groundwork.warnOnce("entrance", "Groundwork could not plan an entrance in chunk " + chunk + "; none was built", e);
                    }
                }
            }
        }
        return List.copyOf(parts);
    }

    private static boolean hasKind(StructureSet set, EntranceSettings settings, Predicate<Identifier> kinds) {
        return set.structures().stream().map(StructureSet.StructureSelectionEntry::structure).anyMatch(structure -> {
            EntranceSettings.Resolved resolved = structure.value() instanceof EntranceStructure ? null
                    : settings.resolve(structure.unwrapKey().map(ResourceKey::identifier).orElse(null), structure);
            return resolved != null && kinds.test(resolved.kind().entrance().identifier());
        });
    }

    /** Works out the entrance of one underground start. The same start always gets the same answer. */
    public static Decision decide(StructureStart host, Context context, EntranceSettings settings) {
        Structure structure = host.getStructure();
        if (structure instanceof EntranceStructure || host.getPieces().isEmpty()) {
            return Decision.NOT_A_KIND;
        }
        Registry<Structure> structures = context.registries().lookupOrThrow(Registries.STRUCTURE);
        Identifier hostId = structures.getKey(structure);
        EntranceSettings.Resolved resolved = settings.resolve(hostId, structures.wrapAsHolder(structure));
        if (resolved == null || hostId == null) {
            return Decision.NOT_A_KIND;
        }
        EntranceKind kind = resolved.kind();
        Holder.Reference<Structure> entranceHolder = structures.get(kind.entrance()).orElse(null);
        if (entranceHolder == null || !(entranceHolder.value() instanceof EntranceStructure entrance)) {
            return Decision.NOT_A_KIND;
        }
        ChunkPos startChunk = host.getChunkPos();
        RandomSource random = randomFor(context.state().getLevelSeed(), startChunk, kind);
        if (!drawn(random, resolved.oneIn())) {
            return new Decision(kind, Outcome.LEFT_OUT, null, null);
        }

        StructureTemplateManager templates = context.templates();
        StructurePoolElement design = entrance.pool().value().getRandomTemplate(random);
        Rotation rotation = Rotation.getRandom(random);
        Layout layout = Layout.read(design, templates, rotation, random);

        List<Box> pieces = new ArrayList<>();
        for (StructurePiece piece : host.getPieces()) {
            pieces.add(box(piece.getBoundingBox()));
        }
        Box first = pieces.getFirst();
        int startX = startChunk.getMinBlockX();
        int startZ = startChunk.getMinBlockZ();
        Rect allowed = new Rect(startX - REACH_FROM_START_CHUNK, startZ - REACH_FROM_START_CHUNK,
                startX + 15 + REACH_FROM_START_CHUNK, startZ + 15 + REACH_FROM_START_CHUNK);
        OceanMode ocean = resolved.ocean();
        SiteChooser.Request request = new SiteChooser.Request(first, pieces, layout.building(), allowed, context.generator().getSeaLevel(),
                ocean, settings.shiftDistance(), settings.minDepth());

        NaturalHeights heights = NaturalHeights.of(context.generator(), context.state().randomState(), context.heightAccessor());
        SiteChooser.RoughGround rough = RoughSurface.of(context, heights);
        Rivals rivals = new Rivals(host, kind, context, settings);
        SiteChooser.Choice choice = SiteChooser.choose(request, rough, heights, neighbours(host, rivals, context));
        SiteChooser.Site site = choice.site();
        if (Groundwork.DEBUG) {
            int x = site != null ? site.wellX() : (first.minX() + first.maxX()) >> 1;
            int z = site != null ? site.wellZ() : (first.minZ() + first.maxZ()) >> 1;
            Groundwork.LOGGER.info("Entrance site for {} at chunk {}: {}; at {}, {} the rough level is {} and the ground {}; {}", hostId, startChunk,
                    choice.outcome().description(), x, z, rough.level(x, z), heights.at(x, z), rivals);
        }
        if (site == null) {
            return new Decision(kind, choice.outcome(), null, null);
        }

        List<Onward.Way> waysOn = entrance.carriesOn()
                ? Onward.plan(first, pieces, site.endX(), site.endZ(), site.arrival(), site.walkY()) : List.of();
        if (entrance.carriesOn() && waysOn.isEmpty()) {
            return new Decision(kind, Outcome.SKIPPED_NO_WAY_IN, null, null);
        }

        BlockPos origin = new BlockPos(site.wellX() - layout.wellX(), site.ground(), site.wellZ() - layout.wellZ());
        BoundingBox bounds = design.getBoundingBox(templates, origin, rotation);
        ShaftRoute route = new ShaftRoute(site.wellX(), site.wellZ(), site.ground() + layout.wellY(), layout.entry(), site.walkY(), site.arrival(),
                site.endX(), site.endZ());
        ShaftStyle style = entrance.shaft();
        List<StructurePiece> built = new ArrayList<>();
        // Pieces are placed in this order. The clearing goes first, so that what it takes away inside the building's
        // box is growth and never a block of the building.
        if (choice.outcome() == Outcome.ISLAND) {
            int bed = heights.at(site.wellX(), site.wellZ()).floor();
            for (int[] corner : new int[][] {{bounds.minX(), bounds.minZ()}, {bounds.maxX(), bounds.minZ()}, {bounds.minX(), bounds.maxZ()},
                    {bounds.maxX(), bounds.maxZ()}}) {
                bed = Math.min(bed, heights.at(corner[0], corner[1]).floor());
            }
            int depth = site.ground() - bed + ISLE_DEPTH_SLACK;
            IsleElement isle = new IsleElement(bounds, depth, random.nextLong());
            built.add(piece(templates, isle, isle.origin(), isle.box()));
        }
        ClearingElement clearing = new ClearingElement(bounds);
        built.add(piece(templates, clearing, clearing.origin(), clearing.box()));
        built.add(new PoolElementStructurePiece(templates, design, origin, design.getGroundLevelDelta(), rotation, bounds, LiquidSettings.IGNORE_WATERLOGGING));
        List<BoundingBox> hostBoxes = host.getPieces().stream().map(StructurePiece::getBoundingBox).toList();
        for (Box part : List.of(route.wellBox(), route.firstLegBox(), route.secondLegBox())) {
            ShaftElement element = ShaftElement.of(route, part, style, hostBoxes);
            built.add(piece(templates, element, element.origin(), element.box()));
        }
        BlockPos anchor = new BlockPos((first.minX() + first.maxX()) >> 1, first.minY(), (first.minZ() + first.maxZ()) >> 1);
        BoundingBox firstBox = host.getPieces().getFirst().getBoundingBox();
        JoinElement join = join(hostId, anchor, host, firstBox, route, style, waysOn.isEmpty(), context.heightAccessor());
        built.add(piece(templates, join, join.origin(), join.box()));
        // Each way on gets a join of its own where it ends, and is placed after the joins so that none of them lines it shut.
        for (Onward.Way way : waysOn) {
            ShaftRoute toMouth = new ShaftRoute(route.wellX(), route.wellZ(), route.topY(), route.entry(), route.walkY(), way.leaving().opposite(),
                    way.mouthX(), way.mouthZ());
            Box target = way.piece();
            JoinElement atMouth = join(hostId, anchor, host, new BoundingBox(target.minX(), target.minY(), target.minZ(), target.maxX(), target.maxY(),
                    target.maxZ()), toMouth, style, false, context.heightAccessor());
            built.add(piece(templates, atMouth, atMouth.origin(), atMouth.box()));
        }
        for (Onward.Way way : waysOn) {
            OnwardElement onward = OnwardElement.of(way, route.walkY(), style);
            built.add(piece(templates, onward, onward.origin(), onward.box()));
        }

        StructureStart start = new StructureStart(entrance, startChunk, 0, new PiecesContainer(built));
        SurfacePart part = new SurfacePart(kind.entrance().identifier(), hostId, startChunk, anchor, bounds,
                origin.offset(layout.doorX(), layout.doorY(), layout.doorZ()), layout.doorFacing(), layout.design());
        return new Decision(kind, choice.outcome(), start, part);
    }

    /** The surface part of an entrance start read back from its pieces, for a chunk loaded from disk. */
    public static @Nullable SurfacePart partOf(StructureStart start, RegistryAccess registries, StructureTemplateManager templates) {
        if (!(start.getStructure() instanceof EntranceStructure) || start.getPieces().isEmpty()) {
            return null;
        }
        Identifier kind = registries.lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
        PoolElementStructurePiece building = building(start);
        if (kind == null || building == null) {
            return null;
        }
        for (StructurePiece piece : start.getPieces()) {
            if (piece instanceof PoolElementStructurePiece pooled && pooled.getElement() instanceof JoinElement join) {
                Layout layout = Layout.read(building.getElement(), templates, building.getRotation(), RandomSource.create(0L));
                BlockPos origin = building.getPosition();
                return new SurfacePart(kind, join.structure(), start.getChunkPos(), join.anchor(), building.getBoundingBox(),
                        origin.offset(layout.doorX(), layout.doorY(), layout.doorZ()), layout.doorFacing(), layout.design());
            }
        }
        return null;
    }

    /** The building among an entrance's pieces: the one that is a design from the pool and not a part Groundwork makes itself. */
    private static @Nullable PoolElementStructurePiece building(StructureStart start) {
        for (StructurePiece piece : start.getPieces()) {
            if (piece instanceof PoolElementStructurePiece pooled && !(pooled.getElement() instanceof ClearingElement)
                    && !(pooled.getElement() instanceof IsleElement)) {
                return pooled.getElement() instanceof ShaftElement || pooled.getElement() instanceof JoinElement
                        || pooled.getElement() instanceof OnwardElement ? null : pooled;
            }
        }
        return null;
    }

    private static PoolElementStructurePiece piece(StructureTemplateManager templates, StructurePoolElement element, BlockPos origin, BoundingBox box) {
        return new PoolElementStructurePiece(templates, element, origin, 0, Rotation.NONE, box, LiquidSettings.IGNORE_WATERLOGGING);
    }

    /**
     * The join at the end of a route.
     *
     * @param first the piece the route leads to
     */
    private static JoinElement join(Identifier hostId, BlockPos anchor, StructureStart host, BoundingBox first, ShaftRoute route, ShaftStyle style,
                                    boolean opensBlind, LevelHeightAccessor world) {
        ChunkPos chunk = JoinElement.chunkOf(route);
        // A little above and below the piece too: where its room was never built, a tunnel beside it may have been.
        int minY = Math.min(first.minY(), route.floorY()) - JOIN_REACH_UP_AND_DOWN;
        int maxY = Math.max(first.maxY(), route.walkY() + ShaftRoute.HEADROOM) + JOIN_REACH_UP_AND_DOWN;
        List<BoundingBox> reaching = new ArrayList<>();
        for (StructurePiece piece : host.getPieces()) {
            BoundingBox pieceBox = piece.getBoundingBox();
            if (pieceBox.intersects(chunk.getMinBlockX(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), chunk.getMaxBlockZ())
                    && pieceBox.maxY() >= minY && pieceBox.minY() <= maxY) {
                reaching.add(pieceBox);
            }
        }
        BoundingBox box = new BoundingBox(chunk.getMinBlockX(), Math.max(minY - 2, world.getMinY() + 1), chunk.getMinBlockZ(),
                chunk.getMaxBlockX(), Math.min(maxY + 2, world.getMaxY()), chunk.getMaxBlockZ());
        return new JoinElement(hostId, anchor, first, reaching, route, box, style, opensBlind);
    }

    /**
     * Whether another surface structure could start near a spot, or the spot is another entrance's to build on, asked
     * of each structure set's placement. That needs only the seed, so it also sees structures of chunks that do not
     * exist yet.
     */
    private static SiteChooser.Neighbours neighbours(StructureStart host, Rivals rivals, Context context) {
        Registry<Structure> structures = context.registries().lookupOrThrow(Registries.STRUCTURE);
        List<Holder<StructureSet>> nearSets = new ArrayList<>();
        List<Holder<StructureSet>> villageSets = new ArrayList<>();
        for (Holder<StructureSet> set : context.state().possibleStructureSets()) {
            boolean surface = false;
            boolean village = false;
            boolean own = false;
            for (StructureSet.StructureSelectionEntry entry : set.value().structures()) {
                Structure structure = entry.structure().value();
                own |= structure == host.getStructure() || structure instanceof EntranceStructure;
                surface |= structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES;
                village |= structures.wrapAsHolder(structure).is(StructureTags.VILLAGE);
            }
            if (!own && village) {
                villageSets.add(set);
            } else if (!own && surface) {
                nearSets.add(set);
            }
        }
        Map<Long, Boolean> known = new HashMap<>();
        return building -> {
            if (rivals.claim(building)) {
                return true;
            }
            int chunkX = (building.minX() + building.maxX()) >> 5;
            int chunkZ = (building.minZ() + building.maxZ()) >> 5;
            return known.computeIfAbsent(ChunkPos.pack(chunkX, chunkZ), key -> {
                for (Holder<StructureSet> set : villageSets) {
                    if (context.state().hasStructureChunkInRange(set, chunkX, chunkZ, VILLAGE_CHUNKS)) {
                        return true;
                    }
                }
                for (Holder<StructureSet> set : nearSets) {
                    if (context.state().hasStructureChunkInRange(set, chunkX, chunkZ, NEIGHBOUR_CHUNKS)) {
                        return true;
                    }
                }
                return false;
            });
        };
    }

    /** The numbers one structure start draws for its entrance: the same for the same seed, chunk and kind. */
    static RandomSource randomFor(long seed, ChunkPos chunk, EntranceKind kind) {
        return RandomSource.create(PositionMix.of(seed, chunk.x(), chunk.z(), kind.ordinal()));
    }

    /** The first number drawn decides whether the start is the one in so many that gets an entrance. */
    static boolean drawn(RandomSource random, int oneIn) {
        double draw = random.nextDouble();
        return oneIn > 0 && draw < 1.0 / oneIn;
    }

    private static Box box(BoundingBox box) {
        return new Box(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
    }

    /**
     * What a design tells about itself once it is turned: its columns around the well, where the well and the door
     * are, measured from the piece's position.
     */
    private record Layout(Identifier design, Rect building, int wellX, int wellY, int wellZ, Side entry, int doorX, int doorY, int doorZ,
                          Direction doorFacing) {
        static Layout read(StructurePoolElement design, StructureTemplateManager templates, Rotation rotation, RandomSource random) {
            BoundingBox box = design.getBoundingBox(templates, BlockPos.ZERO, rotation);
            BlockPos well = null;
            Side entry = Side.NORTH;
            BlockPos door = null;
            Direction doorFacing = Direction.SOUTH;
            List<StructureTemplate.JigsawBlockInfo> jigsaws = new ArrayList<>(design.getShuffledJigsawBlocks(templates, BlockPos.ZERO, rotation, random));
            // The shuffle is of no use here: the lowest position wins, so the same template always reads the same.
            jigsaws.sort((a, b) -> a.pos().compareTo(b.pos()));
            for (StructureTemplate.JigsawBlockInfo jigsaw : jigsaws) {
                var orientation = jigsaw.state().getValue(JigsawBlock.ORIENTATION);
                if (WELL_JIGSAW.equals(jigsaw.name()) && well == null) {
                    well = jigsaw.pos();
                    Direction side = orientation.top().getAxis().isHorizontal() ? orientation.top() : orientation.front();
                    entry = side.getAxis().isHorizontal() ? ShaftStyle.side(side) : Side.NORTH;
                } else if (DOOR_JIGSAW.equals(jigsaw.name()) && door == null && orientation.front().getAxis().isHorizontal()) {
                    door = jigsaw.pos();
                    doorFacing = orientation.front();
                }
            }
            if (well == null) {
                well = new BlockPos((box.minX() + box.maxX()) >> 1, box.minY(), (box.minZ() + box.maxZ()) >> 1);
            }
            if (door == null) {
                door = new BlockPos((box.minX() + box.maxX()) >> 1, well.getY() + 1, box.maxZ());
            }
            Rect building = new Rect(box.minX() - well.getX(), box.minZ() - well.getZ(), box.maxX() - well.getX(), box.maxZ() - well.getZ());
            return new Layout(designId(design), building, well.getX(), well.getY() - box.minY(), well.getZ(), entry,
                    door.getX(), door.getY() - box.minY(), door.getZ(), doorFacing);
        }

        private static Identifier designId(StructurePoolElement design) {
            Identifier location = DesignNames.of(design);
            return location != null ? location : Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance/unnamed");
        }
    }
}
