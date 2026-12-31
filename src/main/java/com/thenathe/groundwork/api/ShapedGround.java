package com.thenathe.groundwork.api;

import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.structure.StructureProfile;
import com.thenathe.groundwork.structure.StructureProfiles;
import com.thenathe.groundwork.terrain.Dimensions;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.OutlineNoise;
import com.thenathe.groundwork.terrain.Rect;
import com.thenathe.groundwork.terrain.StructureShape;
import com.thenathe.groundwork.terrain.TerrainShape;
import com.thenathe.groundwork.terrain.TerrainShaper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * The ground as Groundwork will shape it around some structures, answered from the seed without any chunk. Since
 * version 2.
 *
 * <p>Make one for each piece of work and use it from one thread; making one is cheap. Any thread will do.
 */
public final class ShapedGround {
    private final ServerLevel level;
    private final GroundworkSettings settings;
    private final NaturalHeights heights;
    private final OutlineNoise noise;
    private final List<Near> starts;
    private final Map<Long, TerrainShape> byChunk = new HashMap<>();

    /** A start and the columns it can have a say in. Its shape is only worked out once one of those is asked for. */
    private record Near(StructureStart start, Rect reach) {
    }

    private ShapedGround(ServerLevel level, GroundworkSettings settings, List<Near> starts) {
        RandomState randomState = level.getChunkSource().randomState();
        this.level = level;
        this.settings = settings;
        this.heights = NaturalHeights.of(level.getChunkSource().getGenerator(), randomState, level);
        this.noise = TerrainShaper.outlineNoise(randomState);
        this.starts = starts;
    }

    /**
     * The ground around these structure starts. Give every start that can reach the area in question: where two
     * structures are close, their ground is made together. Starts Groundwork makes no ground for are ignored.
     */
    public static ShapedGround around(ServerLevel level, Collection<StructureStart> starts) {
        GroundworkSettings settings = Groundwork.settings();
        List<Near> near = new ArrayList<>();
        if (settings.terrain().enabled() && Dimensions.isShaped(level.getChunkSource().randomState())) {
            for (StructureStart start : starts) {
                BoundingBox box = start.getBoundingBox();
                Rect pieces = new Rect(box.minX(), box.minZ(), box.maxX(), box.maxZ());
                near.add(new Near(start, pieces.grown(StructureProfiles.farthestReach(start, settings, level.registryAccess()))));
            }
        }
        return new ShapedGround(level, settings, near);
    }

    /** Whether the ground anywhere in a chunk may differ from the natural ground. */
    public boolean reaches(ChunkPos chunk) {
        return !this.near(chunk.x(), chunk.z()).isEmpty();
    }

    /** The y of the topmost solid block of a column once it is shaped, under any water. Caves and carvers are not known. */
    public int top(int x, int z) {
        TerrainShape near = this.near(x >> 4, z >> 4);
        return near.isEmpty() ? this.heights.at(x, z).floor() : near.surface(x, z);
    }

    private TerrainShape near(int chunkX, int chunkZ) {
        return this.byChunk.computeIfAbsent(ChunkPos.pack(chunkX, chunkZ), key -> {
            Rect columns = new Rect(chunkX << 4, chunkZ << 4, (chunkX << 4) + 15, (chunkZ << 4) + 15);
            List<StructureShape> shapes = new ArrayList<>();
            for (Near other : this.starts) {
                if (other.reach().intersects(columns)) {
                    StructureProfile profile = StructureProfiles.get(other.start(), this.settings, this.level.registryAccess(), this.heights);
                    if (profile.terrain()) {
                        shapes.add(profile.shape());
                    }
                }
            }
            TerrainShape near = TerrainShape.of(shapes, this.heights, this.noise, this.heights.world()).near(columns);
            if (!near.isEmpty()) {
                this.heights.expect(columns);
            }
            return near;
        });
    }
}
