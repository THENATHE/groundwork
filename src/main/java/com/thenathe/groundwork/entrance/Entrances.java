package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.api.SurfacePart;
import com.thenathe.groundwork.api.SurfaceParts;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * The surface entrances feature as the rest of Groundwork sees it: its registration, its settings and nothing else.
 *
 * <p>The feature lives in this package and {@code api}, and reaches the rest of the mod only through the natural
 * heights, the settings file and the structure profiles, so it can become a build module of its own.
 */
public final class Entrances {
    private static volatile EntranceSettings settings = EntranceSettings.defaults();

    private Entrances() {
    }

    public static EntranceSettings settings() {
        return settings;
    }

    /** Re-reads the {@code entrances} section of the config. */
    public static void reload(Path configFile, Consumer<String> warn) {
        settings = EntranceSettings.load(configFile, warn);
        KnownDecisions.forget();
    }

    /** Drops what was decided with templates that may have changed. */
    public static void forgetDecisions() {
        KnownDecisions.forget();
    }

    public static void register() {
        Registry.register(BuiltInRegistries.STRUCTURE_TYPE, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance"), EntranceStructure.TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_POOL_ELEMENT, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance_shaft"), ShaftElement.TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_POOL_ELEMENT, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance_isle"), IsleElement.TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_POOL_ELEMENT, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance_join"), JoinElement.TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_POOL_ELEMENT, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance_way_on"), OnwardElement.TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_POOL_ELEMENT, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance_clearing"), ClearingElement.TYPE);
        FabricLoader.getInstance().getObjectShare().put(SurfaceParts.OBJECT_SHARE_KEY, SurfaceParts.API_VERSION);

        ServerLevelEvents.LOAD.register((server, level) -> SurfacePartIndex.load(level));
        ServerLifecycleEvents.AFTER_SAVE.register((server, flush, force) -> SurfacePartIndex.saveAll(server));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SurfacePartIndex.forgetAll());
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> rememberParts(level, chunk));
    }

    /** A loaded chunk's entrance starts are entered in the index again, in case the server stopped before saving it. */
    private static void rememberParts(ServerLevel level, LevelChunk chunk) {
        if (chunk.getAllStarts().isEmpty()) {
            return;
        }
        for (StructureStart start : chunk.getAllStarts().values()) {
            if (start.getStructure() instanceof EntranceStructure) {
                SurfacePart part = EntrancePlanner.partOf(start, level.registryAccess(), level.getStructureTemplateManager());
                if (part != null) {
                    SurfacePartIndex.of(level).add(part);
                }
            }
        }
    }

    /** True for the structures Groundwork places itself as surface entrances. */
    public static boolean isEntrance(Structure structure) {
        return structure instanceof EntranceStructure;
    }
}
