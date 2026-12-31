package com.thenathe.groundwork.api;

import com.thenathe.groundwork.entrance.EntrancePlanner;
import com.thenathe.groundwork.entrance.SurfacePartIndex;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Read-only access to the above-ground parts Groundwork adds to underground structures. Version 2; the contract is
 * in {@code docs/API.md}.
 *
 * <p>No method ever loads or generates a chunk. {@link #planned} works its answer out and may be called from any
 * thread. The others answer from memory; call them on the server thread.
 */
public final class SurfaceParts {
    /** Rises by one whenever something is added to this API. Also published in Fabric's object share. */
    public static final int API_VERSION = 2;
    /** The object share key under which {@link #API_VERSION} is published, for readers without a compile dependency. */
    public static final String OBJECT_SHARE_KEY = "groundwork:surface_parts_api";

    private SurfaceParts() {
    }

    /** Every surface part known in the level, in no particular order. */
    public static List<SurfacePart> all(ServerLevel level) {
        return SurfacePartIndex.of(level).all();
    }

    /** The parts whose bounds overlap the area in x and z. The area's y range is ignored. */
    public static List<SurfacePart> within(ServerLevel level, BoundingBox area) {
        return SurfacePartIndex.of(level).within(area);
    }

    /** The part of one underground structure start, if it has one. */
    public static Optional<SurfacePart> of(ServerLevel level, Identifier structure, ChunkPos structureStart) {
        return SurfacePartIndex.of(level).find(structure, structureStart);
    }

    /** A number that grows whenever a part is added in the level. */
    public static long revision(ServerLevel level) {
        return SurfacePartIndex.of(level).revision();
    }

    /**
     * The parts of all underground structures that start in a rectangle of chunks, both corners included, whether those
     * chunks exist or not. The seed alone decides them, so the answer is the same on every run and every thread, and is
     * what the chunks will get when they generate. Since version 2.
     *
     * <p>This takes some 10 to 60 ms for each structure found, so ask away from the server thread and remember the
     * answer. A building can stand up to 7 chunks from the chunk its structure starts in.
     *
     * @param kinds which entrance kinds are wanted ({@link SurfacePart#kind}); the others cost nothing
     */
    public static List<PlannedPart> planned(ServerLevel level, ChunkPos first, ChunkPos last, Predicate<Identifier> kinds) {
        return EntrancePlanner.planned(level, first, last, kinds);
    }
}
