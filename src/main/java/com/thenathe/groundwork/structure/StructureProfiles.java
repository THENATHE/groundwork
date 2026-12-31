package com.thenathe.groundwork.structure;

import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.config.StructureOverride;
import com.thenathe.groundwork.config.StructureRoles;
import com.thenathe.groundwork.config.StructureOverride.StructureRole;
import com.thenathe.groundwork.entrance.Entrances;
import com.thenathe.groundwork.mixin.JigsawStructureAccess;
import com.thenathe.groundwork.structure.StructureProfile.Role;
import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.terrain.Box;
import com.thenathe.groundwork.terrain.Building;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.PieceShape;
import com.thenathe.groundwork.terrain.Rect;
import com.thenathe.groundwork.terrain.Site;
import com.thenathe.groundwork.terrain.StructureShape;
import com.thenathe.groundwork.terrain.WaterRule;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import org.jspecify.annotations.Nullable;

/**
 * Classifies structure starts and caches the result per start.
 *
 * <p>The decision only uses data that exists before any terrain is shaped (the start's pieces and the natural,
 * structure-free terrain heights), so every chunk that asks gets the same answer no matter which thread asks first.
 */
public final class StructureProfiles {
    /**
     * Structures that belong in the water whatever their templates look like. A pack can rebuild the swamp hut as a
     * jigsaw piece with a solid floor, which reads as a land building; it still stands in its swamp pool by design.
     * A role set in the config takes this away again.
     */
    private static final Set<Identifier> KEEP_THEIR_WATER = Set.of(Identifier.withDefaultNamespace("swamp_hut"));

    private static final Map<StructureStart, StructureProfile> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    private StructureProfiles() {
    }

    public static void clearCache() {
        CACHE.clear();
    }

    public static StructureProfile get(StructureStart start, GroundworkSettings settings, RegistryAccess registries, NaturalHeights heights) {
        StructureProfile cached = CACHE.get(start);
        if (cached != null) {
            return cached;
        }
        // One thread works a start out and the chunks that ask meanwhile wait for it: a village's shape takes long
        // enough that working it out three times at once is worth avoiding. Nothing in there waits on a chunk.
        synchronized (start) {
            cached = CACHE.get(start);
            if (cached == null) {
                long began = GenerationTimer.now();
                cached = classify(start, settings, registries, heights);
                GenerationTimer.Part.PROFILES.addSince(began);
                CACHE.put(start, cached);
            }
            return cached;
        }
    }

    public static @Nullable StructureProfile peek(StructureStart start) {
        return CACHE.get(start);
    }

    /**
     * Cheap check used while chunks record which structures are near them: could this start possibly get slopes?
     * The answer only widens structure references, so a false "yes" costs nothing but a little bookkeeping.
     */
    public static int referenceMargin(StructureStart start, GroundworkSettings settings, RegistryAccess registries) {
        if (!settings.terrain().enabled()) {
            return 0;
        }
        Structure structure = start.getStructure();
        // A surface entrance is placed by Groundwork itself: it stands on the ground whatever its type and step say.
        boolean entrance = Entrances.isEntrance(structure);
        if (!entrance && (!(structure instanceof JigsawStructure jigsaw) || ((JigsawStructureAccess) (Object) jigsaw).groundwork$projection().isEmpty())) {
            return 0;
        }
        if (!entrance && (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES || buriesItself(structure.terrainAdaptation()))) {
            return 0;
        }
        Registry<Structure> registry = registries.lookupOrThrow(Registries.STRUCTURE);
        Identifier id = registry.getKey(structure);
        Holder<Structure> holder = registry.wrapAsHolder(structure);
        if (settings.isExcluded(id, holder)) {
            return 0;
        }
        StructureOverride override = settings.overrideFor(id, holder);
        if ((override != null && Boolean.FALSE.equals(override.terrain()))
                || StructureRoles.given(settings, id, holder).role() == StructureRole.SKIP) {
            return 0;
        }
        return StructureShape.reach(settings.terrain(), override == null ? null : override.slopeRadius());
    }

    /**
     * How far from its pieces a start can change the ground if it is shaped at all, told without working out its shape.
     * Unlike {@link #referenceMargin} it takes no view on whether that will happen.
     */
    public static int farthestReach(StructureStart start, GroundworkSettings settings, RegistryAccess registries) {
        Registry<Structure> registry = registries.lookupOrThrow(Registries.STRUCTURE);
        StructureOverride override = settings.overrideFor(registry.getKey(start.getStructure()), registry.wrapAsHolder(start.getStructure()));
        return StructureShape.reach(settings.terrain(), override == null ? null : override.slopeRadius());
    }

    private static boolean buriesItself(TerrainAdjustment adjustment) {
        return adjustment == TerrainAdjustment.BURY || adjustment == TerrainAdjustment.ENCAPSULATE;
    }

    private static StructureProfile classify(StructureStart start, GroundworkSettings settings, RegistryAccess registries, NaturalHeights heights) {
        Structure structure = start.getStructure();
        Registry<Structure> registry = registries.lookupOrThrow(Registries.STRUCTURE);
        Identifier key = registry.getKey(structure);
        Holder<Structure> holder = registry.wrapAsHolder(structure);
        String id = key == null ? structure.getClass().getSimpleName() : key.toString();

        StructureOverride override = settings.overrideFor(key, holder);
        StructureRoles.Given given = StructureRoles.given(settings, key, holder);
        StructureRole forcedRole = given.role();
        boolean roleFromTag = given.source() == StructureRoles.Source.TAG;
        boolean grounding = settings.grounding().enabled() && (override == null || !Boolean.FALSE.equals(override.grounding()));

        if (settings.isExcluded(key, holder) || (forcedRole == StructureRole.SKIP && !roleFromTag)) {
            return StructureProfile.skipped(id, "excluded in the config", false);
        }
        if (forcedRole == StructureRole.SKIP) {
            return StructureProfile.skipped(id, "in the tag #groundwork:role/skip", false);
        }
        boolean forced = forcedRole != StructureRole.AUTO || Entrances.isEntrance(structure);
        if (!forced && structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
            return StructureProfile.skipped(id, "not a surface structure (" + structure.step().getSerializedName() + ")", grounding);
        }
        if (!forced && buriesItself(structure.terrainAdaptation())) {
            return StructureProfile.skipped(id, "buries itself (terrain_adaptation " + structure.terrainAdaptation().getSerializedName() + ")", grounding);
        }
        boolean fixedHeight = structure instanceof JigsawStructure jigsaw && ((JigsawStructureAccess) (Object) jigsaw).groundwork$projection().isEmpty();
        if (!forced && fixedHeight) {
            return StructureProfile.skipped(id, "placed at a fixed height", grounding);
        }

        List<PieceTemplate> grounded = new ArrayList<>();
        boolean anyTemplate = false;
        boolean allFixedAtStart = true;
        for (StructurePiece piece : start.getPieces()) {
            PieceTemplate template = PieceTemplate.of(piece);
            if (template == null) {
                // Jigsaw pieces without a template (features, empty slots) are still placed where the start put
                // them; other kinds of piece may move while placing.
                allFixedAtStart &= piece instanceof PoolElementStructurePiece;
                continue;
            }
            anyTemplate = true;
            allFixedAtStart &= template.fixedAtStart();
            if (template.rigid() && template.anatomy().wantsLevelGround()) {
                grounded.add(template);
            }
        }
        boolean foundationsAllowed = settings.foundations().enabled() && !settings.isFoundationExcluded(key, holder)
                && (override == null || !Boolean.FALSE.equals(override.foundations()));
        if (grounded.isEmpty()) {
            String reason = anyTemplate ? "only decorations or loose parts" : "built without templates";
            return StructureProfile.skipped(id, reason, grounding);
        }

        PieceTemplate anchor = grounded.stream().filter(piece -> piece.anatomy().isWalled()).findFirst().orElse(grounded.getFirst());
        Standing standing = Standing.of(anchor, heights);
        BoundingBox anchorBox = anchor.piece().getBoundingBox();
        int anchorGround = anchor.groundTopY();
        // A land building with part of its floor over a shoreline is still a land building.
        boolean strayed = standing.inWater() && allFixedAtStart && WaterRule.standing(anchor.shape(0, 0, 0, 0, baseOffset(override)), heights)
                == WaterRule.Standing.STRAYED;
        Role role;
        String reason;
        if (forcedRole != StructureRole.AUTO) {
            role = switch (forcedRole) {
                case VILLAGE -> Role.VILLAGE;
                case FLOATING -> Role.FLOATING;
                case SUBMERGED -> Role.SUBMERGED;
                default -> Role.LAND;
            };
            reason = roleFromTag ? "role set by the tag #groundwork:role/" + forcedRole.name().toLowerCase() : "role set in the config";
        } else if (!allFixedAtStart) {
            // Igloos, shipwrecks and similar pick their height while being placed, so their final position is not
            // known yet. Foundations still check every gap for water when it is filled.
            role = Role.LAND;
            reason = "picks its height while placing, so only foundations apply";
        } else if (isVillage(holder, grounded)) {
            // A settlement is never judged by one house: each house over water is simply left out of the shaping,
            // so a fishing village keeps its stilts and a water village keeps its water.
            role = Role.VILLAGE;
            reason = "settlement";
        } else if (standing.inWater() && anchor.anatomy().isWatercraft()) {
            role = Role.FLOATING;
            reason = "a hull, a raft or a pier in the water";
        } else if (standing.inWater() && !strayed) {
            // Told by where the water line cuts the piece: one that shows two thirds of itself or more above the
            // water was built to stand in it, one that shows less lies under it.
            int rowsUnderWater = standing.waterSurface() - anchorBox.minY() + 1;
            boolean showsMostOfItself = 3 * rowsUnderWater <= anchorBox.getYSpan();
            role = showsMostOfItself ? Role.FLOATING : Role.SUBMERGED;
            reason = showsMostOfItself ? "stands in the water, most of it above the surface" : "lies under the water";
        } else if (anchorGround - standing.highestSurface() > settings.terrain().maxFillHeight() + anchorBox.getYSpan()) {
            // Further above the nearest ground than any fill reaches, by more than its own height: put there on purpose.
            role = Role.AIRBORNE;
            reason = "far above the ground";
        } else if (anchorBox.maxY() < standing.lowestSurface()) {
            role = Role.BURIED;
            reason = "entirely below the surface";
        } else {
            role = Role.LAND;
            reason = "stands on land";
        }

        boolean onLand = role == Role.LAND || role == Role.VILLAGE;
        boolean terrain = onLand && allFixedAtStart && settings.terrain().enabled()
                && (override == null || !Boolean.FALSE.equals(override.terrain()))
                && (role != Role.VILLAGE || settings.terrain().villages());
        boolean cut = onLand && settings.terrain().cutHills() && (override == null || !Boolean.FALSE.equals(override.cutHills()));
        boolean foundations = (onLand || role == Role.SUBMERGED) && foundationsAllowed;
        if (!terrain) {
            return new StructureProfile(id, role, reason, false, foundations, grounding, cut, null, Set.of(), Set.of());
        }

        ChunkPos startChunk = start.getChunkPos();
        StructureShape.Traits traits = new StructureShape.Traits(startChunk.pack() ^ ((long) id.hashCode() << 32), role == Role.VILLAGE,
                !forced && key != null && KEEP_THEIR_WATER.contains(key), cut,
                override == null ? null : override.slopeRadius(), override != null && override.slopeCurve() != null ? override.slopeCurve() : 1.0,
                startChunk.getMinBlockX(), startChunk.getMinBlockZ());
        List<PieceShape> rigid = rigidPieces(start, baseOffset(override));
        StructureShape shape = StructureShape.of(traits, rigid, settings.terrain(), heights, heights.world());
        if (shape.buildings().isEmpty()) {
            return new StructureProfile(id, role, reason, false, foundations, grounding, cut, null, Set.of(), Set.of());
        }
        if (Groundwork.DEBUG) {
            describe(id, shape, rigid, heights);
        }
        // Vanilla's beard would carve a notch above every small part too (a lamp, a villager marker), and raise a
        // lump under a piece that keeps its water. Groundwork's own ground already suits them. A piece Groundwork
        // cannot read, or one it leaves as built on dry land (a tent on posts), keeps the game's shaping: that is
        // what "as built" means for it.
        Set<BoundingBox> unbearded = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<BoundingBox> supported = Collections.newSetFromMap(new IdentityHashMap<>());
        List<StructurePiece> pieces = start.getPieces();
        for (PieceShape piece : rigid) {
            BoundingBox box = pieces.get(piece.index()).getBoundingBox();
            boolean kept = shape.keptBoxes().contains(piece.box());
            if (PieceTemplate.of(pieces.get(piece.index())) != null && (!kept || standsOverWater(piece, heights))) {
                unbearded.add(box);
            }
            if (role == Role.VILLAGE && shape.buildingOf(piece.index()) != null) {
                supported.add(box);
            }
        }
        return new StructureProfile(id, role, reason, true, foundations, grounding, cut, shape,
                Collections.unmodifiableSet(unbearded), Collections.unmodifiableSet(supported));
    }

    private static boolean standsOverWater(PieceShape piece, NaturalHeights heights) {
        Rect area = piece.box().area();
        for (int z = area.minZ(); z <= area.maxZ(); z++) {
            for (int x = area.minX(); x <= area.maxX(); x++) {
                if (heights.at(x, z).isWet()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int baseOffset(@Nullable StructureOverride override) {
        return override != null && override.baseOffset() != null ? override.baseOffset() : 0;
    }

    /** Every rigid piece as the shaping sees it. Roads and paths follow the ground and are left out. */
    private static List<PieceShape> rigidPieces(StructureStart start, int baseOffset) {
        List<PieceShape> shapes = new ArrayList<>();
        List<StructurePiece> pieces = start.getPieces();
        for (int index = 0; index < pieces.size(); index++) {
            StructurePiece piece = pieces.get(index);
            if (piece instanceof PoolElementStructurePiece poolPiece
                    && poolPiece.getElement().getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) {
                continue;
            }
            PieceTemplate template = PieceTemplate.of(piece);
            if (template != null) {
                shapes.add(template.shape(index, 0, 0, 0, baseOffset));
            } else {
                // A feature or an empty slot: it has a box and nothing the ground could be made for.
                BoundingBox box = piece.getBoundingBox();
                shapes.add(new PieceShape(index, new Box(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()),
                        List.of(), 0, box.minY() - 1, false, false, false));
            }
        }
        return shapes;
    }

    private static void describe(String id, StructureShape shape, List<PieceShape> pieces, NaturalHeights heights) {
        for (PieceShape piece : pieces) {
            if (shape.keptBoxes().contains(piece.box())) {
                int deepest = 0;
                for (Rect rectangle : piece.groundFloor()) {
                    for (int z = rectangle.minZ(); z <= rectangle.maxZ(); z++) {
                        for (int x = rectangle.minX(); x <= rectangle.maxX(); x++) {
                            deepest = Math.max(deepest, heights.at(x, z).waterDepth());
                        }
                    }
                }
                Box box = piece.box();
                Groundwork.LOGGER.info("Shaping {} piece {} {}..{} {}..{} level {}: kept as built ({}, {} of {} columns on the ground, water up to {} deep)",
                        id, piece.index(), box.minX(), box.maxX(), box.minZ(), box.maxZ(), piece.level(),
                        piece.wantsGround() ? WaterRule.standing(piece, heights) : "not standing on the ground",
                        piece.groundFloorColumns(), piece.occupiedColumns(), deepest);
            }
        }
        for (Building building : shape.buildings()) {
            Box box = building.box();
            Site site = building.site();
            Groundwork.LOGGER.info("Shaping {} piece {} {}..{} {}..{} level {}: {}{}{}{}", id, building.piece().index(), box.minX(), box.maxX(),
                    box.minZ(), box.maxZ(), building.level(), building.pocket() ? "pocket" : "open",
                    site == null ? "" : ", margin " + site.marginWidth() + ", edge " + site.edgeDifference() + ", fade " + site.fadeLength(),
                    building.footings() ? ", footings" : "",
                    building.shoreJoin() == null ? "" : ", shore join of " + building.shoreJoin().columns() + " columns");
        }
        Groundwork.LOGGER.info("Shaping {}: {} buildings in {} sites, {} pieces kept as built", id, shape.buildings().size(), shape.sites().size(),
                shape.keptBoxes().size());
    }

    /**
     * A structure in the game's village tag is a village. One that is not tagged counts as well when its buildings
     * are a settlement: houses standing apart, as against one large building put together from many pieces.
     */
    private static boolean isVillage(Holder<Structure> holder, List<PieceTemplate> buildings) {
        if (holder.is(StructureTags.VILLAGE)) {
            return true;
        }
        List<Rect> footprints = new ArrayList<>(buildings.size());
        for (PieceTemplate building : buildings) {
            BoundingBox box = building.piece().getBoundingBox();
            footprints.add(new Rect(box.minX(), box.minZ(), box.maxX(), box.maxZ()));
        }
        return Settlement.isOne(footprints);
    }

    /**
     * The natural ground and water under the anchor piece, read at nine points: the middles of the nine parts its
     * box falls into when each side is cut in three. Every point stands for the same share of the box, so "more
     * than half of the points" means more than half of the piece.
     *
     * @param wetPoints      how many of the nine stand in natural water, however shallow
     * @param waterSurface   the water surface of the middle one of the wet points, by height
     * @param highestSurface the highest top of ground or water among the nine, and {@code lowestSurface} the lowest
     */
    private record Standing(int wetPoints, int waterSurface, int highestSurface, int lowestSurface) {
        private static final int PER_SIDE = 3;
        private static final int POINTS = PER_SIDE * PER_SIDE;

        static Standing of(PieceTemplate anchor, NaturalHeights heights) {
            BoundingBox box = anchor.piece().getBoundingBox();
            int[] wetSurfaces = new int[POINTS];
            int wetPoints = 0;
            int highest = Integer.MIN_VALUE;
            int lowest = Integer.MAX_VALUE;
            for (int stepZ = 0; stepZ < PER_SIDE; stepZ++) {
                for (int stepX = 0; stepX < PER_SIDE; stepX++) {
                    int x = box.minX() + (2 * stepX + 1) * box.getXSpan() / (2 * PER_SIDE);
                    int z = box.minZ() + (2 * stepZ + 1) * box.getZSpan() / (2 * PER_SIDE);
                    NaturalHeights.Column column = heights.at(x, z);
                    highest = Math.max(highest, column.surface());
                    lowest = Math.min(lowest, column.surface());
                    if (column.isWet()) {
                        wetSurfaces[wetPoints++] = column.surface();
                    }
                }
            }
            java.util.Arrays.sort(wetSurfaces, 0, wetPoints);
            return new Standing(wetPoints, wetPoints == 0 ? lowest : wetSurfaces[wetPoints / 2], highest, lowest);
        }

        boolean inWater() {
            return 2 * this.wetPoints > POINTS;
        }
    }
}
