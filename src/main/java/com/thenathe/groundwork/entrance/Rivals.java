package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.terrain.Rect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * The other structures around a start whose entrances could want the same ground, and who gets it.
 *
 * <p>The rarer kind goes first: a stronghold's castle before a trial chambers' building before a mineshaft's. A
 * start pays no attention to lesser kinds. For a greater kind it works out, from the seed, the very structure that
 * will start there and the spot its entrance will take, exactly as that start will decide it itself, and keeps its
 * own building clear of that one. Two starts of the same kind share the ground between them as {@link Claims}
 * describes, which needs no knowledge of the other.
 *
 * <p>Nothing here reads a generated chunk, so every thread and every run comes to the same answer.
 */
final class Rivals {
    /** No spot is far enough from its start to need more rings than this. */
    private static final int MOST_RINGS = 32;
    /**
     * A greater structure further off than this cannot have its building near: both buildings stay within
     * {@link EntrancePlanner#REACH_FROM_START_CHUNK} blocks of their start chunks.
     */
    private static final int GREATER_RINGS = (2 * (EntrancePlanner.REACH_FROM_START_CHUNK + 16) + EntranceKind.STRONGHOLD.largestBuilding()) / 16 + 1;
    private record HostSet(StructureSet set, String name, EntranceKind kind, boolean own, int oneIn) {
    }

    /** A chunk where a structure of a greater kind could start. */
    private record Greater(StructureSet set, int chunkX, int chunkZ) {
    }

    private final EntrancePlanner.Context context;
    private final EntranceSettings settings;
    private final EntranceKind kind;
    private final ChunkPos start;
    private final int startX;
    private final int startZ;
    private final int largestApart;
    private final List<HostSet> sameKind = new ArrayList<>();
    private final List<StructureSet> greaterKinds = new ArrayList<>();
    private final List<Claims.Rival> equals = new ArrayList<>();
    private @Nullable List<Greater> greater;
    private String ownName = "";
    private int ringsRead = -1;
    private int greaterMet;
    private boolean outranked;

    Rivals(StructureStart host, EntranceKind kind, EntrancePlanner.Context context, EntranceSettings settings) {
        this.context = context;
        this.settings = settings;
        this.kind = kind;
        this.start = host.getChunkPos();
        this.startX = this.start.getMiddleBlockX();
        this.startZ = this.start.getMiddleBlockZ();
        this.largestApart = Claims.apart(kind.largestBuilding(), kind.largestBuilding());
        Registry<Structure> structures = context.registries().lookupOrThrow(Registries.STRUCTURE);
        for (Holder<StructureSet> set : context.state().possibleStructureSets()) {
            EntranceKind setKind = null;
            int oneIn = 0;
            boolean own = false;
            for (StructureSet.StructureSelectionEntry entry : set.value().structures()) {
                Structure structure = entry.structure().value();
                own |= structure == host.getStructure();
                EntranceSettings.Resolved resolved = structure instanceof EntranceStructure ? null
                        : settings.resolve(structures.getKey(structure), structures.wrapAsHolder(structure));
                if (resolved == null || resolved.oneIn() == 0) {
                    continue;
                }
                if (setKind == null || resolved.kind().outranks(setKind)) {
                    setKind = resolved.kind();
                }
                if (resolved.kind() == kind && (oneIn == 0 || resolved.oneIn() < oneIn)) {
                    oneIn = resolved.oneIn();
                }
            }
            String name = set.unwrapKey().map(key -> key.identifier().toString()).orElse("");
            if (own && this.ownName.isEmpty()) {
                this.ownName = name;
            }
            if (setKind == kind) {
                this.sameKind.add(new HostSet(set.value(), name, setKind, own, oneIn));
            } else if (setKind != null && setKind.outranks(kind) && !own) {
                this.greaterKinds.add(set.value());
            }
        }
    }

    /** Whether a spot belongs to another structure's entrance. */
    boolean claim(Rect building) {
        int reach = Claims.reach(this.startX, this.startZ, building, this.largestApart);
        this.readRings(Math.min(MOST_RINGS, (reach >> 4) + 1));
        if (this.outranked) {
            return true;
        }
        for (Claims.Rival rival : this.equals) {
            if (!Claims.keepsTo(this.startX, this.startZ, rival, building)) {
                return true;
            }
        }
        return this.standsInAGreaterOne(building);
    }

    private boolean standsInAGreaterOne(Rect building) {
        if (this.greaterKinds.isEmpty()) {
            return false;
        }
        if (this.greater == null) {
            this.greater = this.greaterStarts();
        }
        Rect kept = building.grown(Claims.BETWEEN);
        int reach = EntrancePlanner.REACH_FROM_START_CHUNK;
        for (Greater other : this.greater) {
            int minX = other.chunkX() << 4;
            int minZ = other.chunkZ() << 4;
            // The other's building lies within its reach of its start chunk; only then is it worth working out.
            if (kept.maxX() < minX - reach || kept.minX() > minX + 15 + reach || kept.maxZ() < minZ - reach || kept.minZ() > minZ + 15 + reach) {
                continue;
            }
            BoundingBox theirs = this.buildingOf(other);
            if (theirs != null && kept.maxX() >= theirs.minX() && kept.minX() <= theirs.maxX() && kept.maxZ() >= theirs.minZ()
                    && kept.minZ() <= theirs.maxZ()) {
                this.greaterMet++;
                return true;
            }
        }
        return false;
    }

    private List<Greater> greaterStarts() {
        List<Greater> found = new ArrayList<>();
        for (int chunkZ = this.start.z() - GREATER_RINGS; chunkZ <= this.start.z() + GREATER_RINGS; chunkZ++) {
            for (int chunkX = this.start.x() - GREATER_RINGS; chunkX <= this.start.x() + GREATER_RINGS; chunkX++) {
                for (StructureSet set : this.greaterKinds) {
                    if (set.placement().isStructureChunk(this.context.state(), chunkX, chunkZ)) {
                        found.add(new Greater(set, chunkX, chunkZ));
                    }
                }
            }
        }
        return found;
    }

    /** The building the other start's entrance gets, worked out the way that start will work it out itself; null for none. */
    private @Nullable BoundingBox buildingOf(Greater other) {
        try {
            EntrancePlanner.Decision decision = KnownDecisions.of(other.set(), new ChunkPos(other.chunkX(), other.chunkZ()), this.context, this.settings);
            return decision.built() ? decision.part().bounds() : null;
        } catch (RuntimeException e) {
            // A structure that cannot be worked out here will not get an entrance from its own chunk either.
            return null;
        }
    }

    private void readRings(int rings) {
        while (this.ringsRead < rings) {
            int ring = ++this.ringsRead;
            for (int dz = -ring; dz <= ring; dz++) {
                boolean edge = Math.abs(dz) == ring;
                for (int dx = -ring; dx <= ring; dx += edge || ring == 0 ? 1 : 2 * ring) {
                    this.readChunk(this.start.x() + dx, this.start.z() + dz, ring == 0);
                }
            }
        }
    }

    private void readChunk(int chunkX, int chunkZ, boolean ownChunk) {
        long seed = this.context.state().getLevelSeed();
        for (HostSet other : this.sameKind) {
            if (ownChunk && other.own() || !other.set().placement().isStructureChunk(this.context.state(), chunkX, chunkZ)
                    || !EntrancePlanner.drawn(EntrancePlanner.randomFor(seed, new ChunkPos(chunkX, chunkZ), this.kind), other.oneIn())) {
                continue;
            }
            if (ownChunk) {
                // Two structures of one kind starting in one chunk have no line between them to share: the first by name builds.
                this.outranked |= other.name().compareTo(this.ownName) < 0;
            } else {
                this.equals.add(new Claims.Rival((chunkX << 4) + 8, (chunkZ << 4) + 8, this.largestApart));
            }
        }
    }

    @Override
    public String toString() {
        return (this.outranked ? "another structure of the kind starts in the same chunk" : this.equals.size() + " of its kind within "
                + this.ringsRead + " chunks " + this.equals) + ", " + (this.greater == null ? 0 : this.greater.size())
                + " possible greater starts, moved aside for one " + this.greaterMet + " times";
    }
}
