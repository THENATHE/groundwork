package com.thenathe.groundwork.entrance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.api.SurfacePart;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The surface parts known in one level, kept in memory and saved with the world.
 *
 * <p>Worldgen threads add to it when they create an entrance start; nothing in world generation reads it, so it
 * cannot make two threads disagree. It is saved in the level's data folder whenever the world saves. Should the
 * server stop without saving, entries are found again when their chunks load: an entrance start carries everything
 * an entry needs.
 */
public final class SurfacePartIndex {
    private static final Codec<SurfacePart> PART_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("kind").forGetter(SurfacePart::kind),
            Identifier.CODEC.fieldOf("structure").forGetter(SurfacePart::structure),
            Codec.LONG.xmap(ChunkPos::unpack, ChunkPos::pack).fieldOf("structure_start").forGetter(SurfacePart::structureStart),
            BlockPos.CODEC.fieldOf("structure_anchor").forGetter(SurfacePart::structureAnchor),
            BoundingBox.CODEC.fieldOf("bounds").forGetter(SurfacePart::bounds),
            BlockPos.CODEC.fieldOf("door").forGetter(SurfacePart::door),
            Direction.CODEC.fieldOf("door_facing").forGetter(SurfacePart::doorFacing),
            Identifier.CODEC.fieldOf("design").forGetter(SurfacePart::design)
    ).apply(instance, SurfacePart::new));
    private static final Codec<List<SurfacePart>> FILE_CODEC = PART_CODEC.listOf();
    private static final String FILE_NAME = "groundwork_surface_parts.dat";

    private static final Map<ResourceKey<Level>, SurfacePartIndex> BY_LEVEL = new ConcurrentHashMap<>();

    private record Key(Identifier structure, long startChunk) {
    }

    private final Map<Key, SurfacePart> parts = new ConcurrentHashMap<>();
    private final AtomicLong revision = new AtomicLong();
    private volatile boolean unsaved;

    public static SurfacePartIndex of(ServerLevel level) {
        return of(level.dimension());
    }

    public static SurfacePartIndex of(ResourceKey<Level> dimension) {
        return BY_LEVEL.computeIfAbsent(dimension, key -> new SurfacePartIndex());
    }

    /** Adds a part unless the same structure start already has one. Safe from any thread. */
    public void add(SurfacePart part) {
        if (this.parts.putIfAbsent(new Key(part.structure(), part.structureStart().pack()), part) == null) {
            this.revision.incrementAndGet();
            this.unsaved = true;
        }
    }

    public List<SurfacePart> all() {
        return List.copyOf(this.parts.values());
    }

    public List<SurfacePart> within(BoundingBox area) {
        List<SurfacePart> found = new ArrayList<>();
        for (SurfacePart part : this.parts.values()) {
            BoundingBox bounds = part.bounds();
            if (bounds.minX() <= area.maxX() && area.minX() <= bounds.maxX() && bounds.minZ() <= area.maxZ() && area.minZ() <= bounds.maxZ()) {
                found.add(part);
            }
        }
        return List.copyOf(found);
    }

    public Optional<SurfacePart> find(Identifier structure, ChunkPos structureStart) {
        return Optional.ofNullable(this.parts.get(new Key(structure, structureStart.pack())));
    }

    public long revision() {
        return this.revision.get();
    }

    /** Reads the level's saved parts, replacing whatever an earlier world left in memory. */
    public static void load(ServerLevel level) {
        SurfacePartIndex index = new SurfacePartIndex();
        Path file = file(level);
        if (Files.exists(file)) {
            try {
                CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                Tag list = root.get("parts");
                if (list != null) {
                    FILE_CODEC.parse(NbtOps.INSTANCE, list)
                            .resultOrPartial(error -> Groundwork.LOGGER.warn("Some surface parts in {} could not be read: {}", file, error))
                            .ifPresent(parts -> parts.forEach(index::add));
                }
            } catch (IOException | RuntimeException e) {
                Groundwork.LOGGER.warn("Could not read {}; surface parts are found again as their chunks load", file, e);
            }
        }
        index.unsaved = false;
        BY_LEVEL.put(level.dimension(), index);
    }

    public static void saveAll(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            SurfacePartIndex index = BY_LEVEL.get(level.dimension());
            if (index != null && index.unsaved) {
                index.save(file(level));
            }
        }
    }

    public static void forgetAll() {
        BY_LEVEL.clear();
    }

    private void save(Path file) {
        this.unsaved = false;
        try {
            CompoundTag root = new CompoundTag();
            root.putInt("version", 1);
            root.put("parts", FILE_CODEC.encodeStart(NbtOps.INSTANCE, this.all()).getOrThrow());
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(FILE_NAME + ".tmp");
            NbtIo.writeCompressed(root, temporary);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            this.unsaved = true;
            Groundwork.warnOnce("surface-parts-save", "Groundwork could not save the surface parts to " + file, e);
        }
    }

    private static Path file(ServerLevel level) {
        Path world = level.getServer().getWorldPath(LevelResource.ROOT);
        return DimensionType.getStorageFolder(level.dimension(), world).resolve("data").resolve(FILE_NAME);
    }
}
