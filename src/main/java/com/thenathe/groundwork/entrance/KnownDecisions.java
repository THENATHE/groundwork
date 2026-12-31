package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.entrance.EntrancePlanner.Context;
import com.thenathe.groundwork.entrance.EntrancePlanner.Decision;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Entrance decisions for structure starts of chunks that need not exist, remembered per world.
 *
 * <p>Making the pieces of a trial chambers takes many times as long as deciding its entrance, and the same one is asked
 * about again and again: by every mineshaft near it, and by whoever plans ahead through the API. A decision is a pure
 * function of the seed and the config, so it may be shared between threads and dropped at will. Its start is shared as
 * well and must only be read; a chunk that generates makes its own.
 */
final class KnownDecisions {
    private static final Map<ChunkGeneratorStructureState, Map<Start, Decision>> KNOWN = Collections.synchronizedMap(new WeakHashMap<>());
    private static final int KEPT = 2048;

    private record Start(StructureSet set, long chunk) {
    }

    private KnownDecisions() {
    }

    /** Forgets everything: the config or the templates it was decided with have changed. */
    static void forget() {
        KNOWN.clear();
    }

    /** The entrance of the structure of a set that starts in a chunk the set's placement allows. */
    static Decision of(StructureSet set, ChunkPos chunk, Context context, EntranceSettings settings) {
        if (!mayGetOne(set, chunk, context, settings)) {
            return Decision.NOT_A_KIND;
        }
        Map<Start, Decision> known = KNOWN.computeIfAbsent(context.state(), state -> new ConcurrentHashMap<>());
        Start start = new Start(set, chunk.pack());
        Decision decision = known.get(start);
        if (decision != null) {
            return decision;
        }
        // No lock is held while this runs: two threads may both work it out, and both get the same answer.
        decision = Decision.NOT_A_KIND;
        try {
            Climate.Sampler climate = context.state().randomState().createClimateSampler(SamplerContext.builder().enableCaches().build());
            StructureStart host = set.tryGenerateStartInChunk(context.generator(), context.registries(), context.state(), chunk, context.heightAccessor(),
                    context.templates(), context.dimension(), climate);
            if (host != null) {
                decision = EntrancePlanner.decide(host, context, settings);
            }
        } finally {
            if (known.size() >= KEPT) {
                known.clear();
            }
            known.put(start, decision);
        }
        return decision;
    }

    /**
     * Whether any structure of the set would get an entrance in the chunk by its draw. That needs no more than the seed,
     * so the pieces of those left out by the {@code oneIn} setting are never made.
     */
    private static boolean mayGetOne(StructureSet set, ChunkPos chunk, Context context, EntranceSettings settings) {
        Registry<Structure> structures = context.registries().lookupOrThrow(Registries.STRUCTURE);
        for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            Structure structure = entry.structure().value();
            EntranceSettings.Resolved resolved = structure instanceof EntranceStructure ? null
                    : settings.resolve(structures.getKey(structure), structures.wrapAsHolder(structure));
            if (resolved != null && EntrancePlanner.drawn(EntrancePlanner.randomFor(context.state().getLevelSeed(), chunk, resolved.kind()), resolved.oneIn())) {
                return true;
            }
        }
        return false;
    }
}
