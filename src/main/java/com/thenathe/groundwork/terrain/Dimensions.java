package com.thenathe.groundwork.terrain;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Which dimensions Groundwork works in. Terrain generation only hands over a {@link RandomState}, so each loaded
 * dimension's random state is mapped to its id when the level loads.
 */
public final class Dimensions {
    private static final Map<RandomState, String> IDS = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile List<String> excluded = List.of();

    private Dimensions() {
    }

    public static void register(ServerLevel level) {
        IDS.put(level.getChunkSource().randomState(), level.dimension().identifier().toString());
    }

    public static void setExcluded(List<String> dimensionIds) {
        excluded = List.copyOf(dimensionIds);
    }

    public static boolean isShaped(RandomState randomState) {
        List<String> current = excluded;
        if (current.isEmpty()) {
            return true;
        }
        String id = IDS.get(randomState);
        return id == null || !current.contains(id);
    }
}
