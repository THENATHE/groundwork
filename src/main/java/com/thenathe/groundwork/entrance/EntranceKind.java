package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.Groundwork;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/** The three kinds of underground structure that get a way in from the surface, each with its own entrance structure. */
public enum EntranceKind {
    TRIAL_CHAMBERS("trialChambers", "trial_chambers", "#minecraft:on_buried_trial_chambers_maps", 10),
    MINESHAFT("mineshafts", "mineshaft", "#minecraft:mineshaft", 10),
    STRONGHOLD("strongholds", "stronghold", "#minecraft:eye_of_ender_located", 30);

    private final String configKey;
    private final String shortName;
    private final String defaultStructures;
    private final int largestBuilding;
    private final ResourceKey<Structure> entrance;

    EntranceKind(String configKey, String shortName, String defaultStructures, int largestBuilding) {
        this.configKey = configKey;
        this.shortName = shortName;
        this.defaultStructures = defaultStructures;
        this.largestBuilding = largestBuilding;
        this.entrance = ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance/" + shortName));
    }

    /** The name of this kind's section in the config. */
    public String configKey() {
        return this.configKey;
    }

    /** The name used for this kind in an override's {@code entrance} field. */
    public String shortName() {
        return this.shortName;
    }

    public String defaultStructures() {
        return this.defaultStructures;
    }

    /** The longest side a building of this kind may have, in blocks. */
    public int largestBuilding() {
        return this.largestBuilding;
    }

    /** Whether this kind's entrance goes before the other's where both want the same ground: the rarer kind does. */
    public boolean outranks(EntranceKind other) {
        return this.precedence() > other.precedence();
    }

    private int precedence() {
        return switch (this) {
            case STRONGHOLD -> 3;
            case TRIAL_CHAMBERS -> 2;
            case MINESHAFT -> 1;
        };
    }

    /** The structure that holds this kind's surface building and way down. */
    public ResourceKey<Structure> entrance() {
        return this.entrance;
    }

    public static @Nullable EntranceKind byShortName(String name) {
        for (EntranceKind kind : values()) {
            if (kind.shortName.equalsIgnoreCase(name.trim()) || kind.configKey.equalsIgnoreCase(name.trim())) {
                return kind;
            }
        }
        return null;
    }
}
