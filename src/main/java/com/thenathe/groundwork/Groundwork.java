package com.thenathe.groundwork;

import com.thenathe.groundwork.command.GroundworkCommand;
import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.config.SettingsLoader;
import com.thenathe.groundwork.entrance.Entrances;
import com.thenathe.groundwork.grounding.CensusStore;
import com.thenathe.groundwork.layout.PathElement;
import com.thenathe.groundwork.structure.PieceAnatomies;
import com.thenathe.groundwork.structure.StructureProfiles;
import com.thenathe.groundwork.terrain.Dimensions;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.WorldFloor;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Groundwork: structures that sit naturally in their terrain.
 *
 * <p>Three passes, each switchable in the config:
 * <ol>
 *     <li><b>terrain</b>, while a chunk's terrain generates: slopes, fills and cut-back hills around structures;</li>
 *     <li><b>foundations</b>, right after a structure is placed: air gaps under its floor are filled;</li>
 *     <li><b>grounding</b>, right after that: the structure's soil is dressed in the ground blocks found around it.</li>
 * </ol>
 * Everything runs on the logical server, so it works the same in singleplayer and on dedicated servers, and
 * players joining a server do not need the mod.
 */
public final class Groundwork implements ModInitializer {
    public static final String MOD_ID = "groundwork";
    public static final Logger LOGGER = LoggerFactory.getLogger("Groundwork");
    /** Logs Groundwork's per-structure decisions; for testing ({@code -Dgroundwork.debug=true}). */
    public static final boolean DEBUG = Boolean.getBoolean("groundwork.debug");

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile GroundworkSettings settings = GroundworkSettings.defaults();

    public static GroundworkSettings settings() {
        return settings;
    }

    public static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json");
    }

    /** Loads the config and drops every cached decision, so the next generated chunk uses the new settings. */
    public static GroundworkSettings reload() {
        GroundworkSettings loaded = SettingsLoader.load(configFile(), message -> LOGGER.warn("{}", message));
        settings = loaded;
        Entrances.reload(configFile(), message -> LOGGER.warn("{}", message));
        Dimensions.setExcluded(loaded.excludedDimensions());
        StructureProfiles.clearCache();
        PieceAnatomies.forget();
        return loaded;
    }

    /** Worldgen must never crash because of Groundwork; problems are logged once per kind and the chunk stays vanilla. */
    public static void warnOnce(String kind, String message, Throwable error) {
        if (WARNED.add(kind)) {
            LOGGER.warn("{} (further problems of this kind are not logged)", message, error);
        }
    }

    @Override
    public void onInitialize() {
        PathElement.register();
        CensusStore.register();
        Entrances.register();
        reload();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> reload());
        // Templates and tags can change with a data pack reload, so footprints are worked out again.
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            StructureProfiles.clearCache();
            PieceAnatomies.forget();
            Entrances.forgetDecisions();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            StructureProfiles.clearCache();
            PieceAnatomies.forget();
            NaturalHeights.clearCaches();
            WorldFloor.clearCache();
        });
        ServerLevelEvents.LOAD.register((server, level) -> Dimensions.register(level));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> GroundworkCommand.register(dispatcher));
    }
}
