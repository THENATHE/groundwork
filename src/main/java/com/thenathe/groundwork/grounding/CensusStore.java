package com.thenathe.groundwork.grounding;

import com.thenathe.groundwork.Groundwork;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jspecify.annotations.Nullable;

/**
 * Keeps each chunk's census with the chunk, saved in the chunk's own data.
 *
 * <p>A census has to outlive the terrain step it was taken in: the chunks next to this one may be generated in the
 * same minute or next year, and a structure reaching across the border must find the same ground either way. Kept
 * only in memory it would be gone as soon as the chunk was finished or unloaded, and the neighbours would have to
 * read ground that by then has trees and buildings on it.
 */
public final class CensusStore {
    private static final AttachmentType<GroundCensus> KEPT = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "ground_census"), GroundCensus.CODEC);

    private CensusStore() {
    }

    /** Called once while the mod starts, so the kind of data is known before any chunk is read. */
    public static void register() {
    }

    /** Only ever called for the chunk a thread is building, never for a neighbour. */
    public static void keep(ChunkAccess chunk, GroundCensus census) {
        chunk.setAttached(KEPT, census);
    }

    public static @Nullable GroundCensus of(ChunkAccess chunk) {
        return chunk.getAttached(KEPT);
    }
}
