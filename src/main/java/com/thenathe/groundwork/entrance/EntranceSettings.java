package com.thenathe.groundwork.entrance;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.thenathe.groundwork.config.StructurePattern;
import com.thenathe.groundwork.entrance.SiteChooser.OceanMode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * The {@code entrances} section of {@code config/groundwork.json}, as an immutable snapshot.
 *
 * <p>A config written before entrances existed has no such section and gets the defaults, so it loads unchanged.
 */
public record EntranceSettings(
        boolean enabled,
        OceanMode ocean,
        int shiftDistance,
        int minDepth,
        Map<EntranceKind, KindSettings> kinds,
        List<Rule> overrides
) {
    public static final int MAX_SHIFT_DISTANCE = 80;
    /** The rarest setting: one structure in this many gets an entrance. */
    public static final int MAX_ONE_IN = 10;
    private static final Map<EntranceKind, Integer> DEFAULT_ONE_IN = Map.of(
            EntranceKind.TRIAL_CHAMBERS, 1, EntranceKind.MINESHAFT, 3, EntranceKind.STRONGHOLD, 1);

    /**
     * @param oneIn      one in this many of the kind's structures gets an entrance: 1 is all of them, 0 none
     * @param structures which structures belong to the kind
     */
    public record KindSettings(boolean enabled, int oneIn, List<StructurePattern> structures) {
    }

    /**
     * One entry of {@code entrances.overrides}. Every field but the pattern is optional.
     *
     * @param none true when the entry takes the structure's entrance away
     * @param kind the kind of entrance the structure gets, when the entry names one
     */
    public record Rule(StructurePattern pattern, boolean none, @Nullable EntranceKind kind, @Nullable Integer oneIn, @Nullable OceanMode ocean) {
    }

    /** What the settings say about one structure: which entrance, for one in how many of its starts, and what to do over water. */
    public record Resolved(EntranceKind kind, int oneIn, OceanMode ocean) {
    }

    public static EntranceSettings defaults() {
        Map<EntranceKind, KindSettings> kinds = new EnumMap<>(EntranceKind.class);
        for (EntranceKind kind : EntranceKind.values()) {
            kinds.put(kind, new KindSettings(true, DEFAULT_ONE_IN.get(kind), List.of(StructurePattern.parse(kind.defaultStructures()))));
        }
        return new EntranceSettings(true, OceanMode.SHIFT, 64, 12, Map.copyOf(kinds), List.of());
    }

    /** Null when the structure gets no entrance. */
    public @Nullable Resolved resolve(@Nullable Identifier id, @Nullable Holder<Structure> holder) {
        if (!this.enabled) {
            return null;
        }
        Rule chosen = null;
        for (Rule override : this.overrides) {
            if (override.pattern().matches(id, holder) && (chosen == null || override.pattern().specificity() > chosen.pattern().specificity())) {
                chosen = override;
            }
        }
        if (chosen != null && chosen.none()) {
            return null;
        }
        EntranceKind kind = chosen == null ? null : chosen.kind();
        if (kind == null) {
            kind = this.kindOf(id, holder);
        }
        if (kind == null || !this.kinds.get(kind).enabled()) {
            return null;
        }
        int oneIn = chosen != null && chosen.oneIn() != null ? chosen.oneIn() : this.kinds.get(kind).oneIn();
        OceanMode oceanMode = chosen != null && chosen.ocean() != null ? chosen.ocean() : this.ocean;
        return new Resolved(kind, oneIn, oceanMode);
    }

    private @Nullable EntranceKind kindOf(@Nullable Identifier id, @Nullable Holder<Structure> holder) {
        for (EntranceKind kind : EntranceKind.values()) {
            for (StructurePattern pattern : this.kinds.get(kind).structures()) {
                if (pattern.matches(id, holder)) {
                    return kind;
                }
            }
        }
        return null;
    }

    /** Reads the section from the config file. A missing file, a broken file or a missing section gives the defaults. */
    public static EntranceSettings load(Path file, Consumer<String> warn) {
        if (!Files.exists(file)) {
            return defaults();
        }
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            return parsed.isJsonObject() ? read(parsed.getAsJsonObject(), warn) : defaults();
        } catch (IOException | JsonParseException e) {
            // The main settings loader has already said that the file cannot be read.
            return defaults();
        }
    }

    static EntranceSettings read(JsonObject root, Consumer<String> warn) {
        EntranceSettings defaults = defaults();
        JsonElement element = root.get("entrances");
        if (element == null) {
            return defaults;
        }
        if (!element.isJsonObject()) {
            warn.accept("\"entrances\" in the config is not an object; using the defaults for it.");
            return defaults;
        }
        JsonObject section = element.getAsJsonObject();
        Map<EntranceKind, KindSettings> kinds = new EnumMap<>(EntranceKind.class);
        for (EntranceKind kind : EntranceKind.values()) {
            KindSettings kindDefaults = defaults.kinds().get(kind);
            JsonElement kindElement = section.get(kind.configKey());
            if (kindElement == null || !kindElement.isJsonObject()) {
                kinds.put(kind, kindDefaults);
                continue;
            }
            JsonObject kindJson = kindElement.getAsJsonObject();
            String where = "entrances." + kind.configKey();
            kinds.put(kind, new KindSettings(
                    bool(kindJson, "enabled", kindDefaults.enabled(), where, warn),
                    oneIn(kindJson, kindDefaults.oneIn(), where, warn),
                    patterns(kindJson, kindDefaults.structures(), where, warn)));
        }
        return new EntranceSettings(
                bool(section, "enabled", defaults.enabled(), "entrances", warn),
                ocean(section, defaults.ocean(), "entrances", warn),
                integer(section, "shiftDistance", defaults.shiftDistance(), SiteChooser.NEAR_RADIUS, MAX_SHIFT_DISTANCE, warn),
                integer(section, "minDepth", defaults.minDepth(), ShaftRoute.MIN_DROP, 128, warn),
                Map.copyOf(kinds),
                overrides(section, warn));
    }

    /** The section written into a new config file. Keys starting with "_" are notes and are ignored when reading. */
    public static JsonObject defaultSection() {
        EntranceSettings defaults = defaults();
        JsonObject section = new JsonObject();
        section.addProperty("_about", "Surface entrances for underground structures: a small building over a trial chamber or a mineshaft "
                + "and a castle over a stronghold, each with a stair down to it. Only structures in newly generated chunks get one.");
        section.addProperty("enabled", defaults.enabled());
        section.addProperty("_ocean", "What to do when the structure lies under water: \"shift\" moves the entrance to the nearest dry land "
                + "within shiftDistance blocks (40 to " + MAX_SHIFT_DISTANCE + ") and makes the passage longer, \"skip\" builds none, "
                + "\"island\" builds it on a base raised from the bed (needs terrain.waterFootings).");
        section.addProperty("ocean", defaults.ocean().name().toLowerCase(Locale.ROOT));
        section.addProperty("shiftDistance", defaults.shiftDistance());
        section.addProperty("_minDepth", "A structure whose starting room is less than this many blocks under the ground gets no entrance.");
        section.addProperty("minDepth", defaults.minDepth());
        section.addProperty("_kinds", "Per kind: \"oneIn\" says how many of its structures get an entrance: 1 is every one, 3 is one in "
                + "three, up to " + MAX_ONE_IN + ", and 0 is none. \"structures\" lists what belongs to it (#tag, namespace:* or an id). Mods "
                + "that replace these structures keep them in the same tags.");
        for (EntranceKind kind : EntranceKind.values()) {
            KindSettings kindDefaults = defaults.kinds().get(kind);
            JsonObject kindJson = new JsonObject();
            kindJson.addProperty("enabled", kindDefaults.enabled());
            kindJson.addProperty("oneIn", kindDefaults.oneIn());
            JsonArray structures = new JsonArray();
            kindDefaults.structures().forEach(pattern -> structures.add(pattern.toString()));
            kindJson.add("structures", structures);
            section.add(kind.configKey(), kindJson);
        }
        section.addProperty("_overrides", "Settle single structures, for example {\"structure\": \"mymod:vault\", \"entrance\": \"stronghold\"} "
                + "or {\"structure\": \"minecraft:mineshaft_mesa\", \"entrance\": \"none\"}. \"entrance\" is trial_chambers, mineshaft, "
                + "stronghold or none; \"oneIn\" and \"ocean\" may be set per entry.");
        section.add("overrides", new JsonArray());
        return section;
    }

    private static List<Rule> overrides(JsonObject section, Consumer<String> warn) {
        JsonElement element = section.get("overrides");
        if (element == null || !element.isJsonArray()) {
            return List.of();
        }
        List<Rule> overrides = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            if (!entry.isJsonObject() || !entry.getAsJsonObject().has("structure")) {
                warn.accept("An entry of entrances.overrides has no \"structure\"; it is ignored.");
                continue;
            }
            JsonObject json = entry.getAsJsonObject();
            String where = "entrances.overrides";
            StructurePattern pattern = json.get("structure").isJsonPrimitive() ? StructurePattern.parse(json.get("structure").getAsString()) : null;
            if (pattern == null) {
                warn.accept("Cannot understand the structure " + json.get("structure") + " in " + where + "; the entry is ignored.");
                continue;
            }
            boolean none = false;
            EntranceKind kind = null;
            if (json.has("entrance") && json.get("entrance").isJsonPrimitive()) {
                String name = json.get("entrance").getAsString();
                none = name.trim().equalsIgnoreCase("none");
                kind = none ? null : EntranceKind.byShortName(name);
                if (!none && kind == null) {
                    warn.accept("Unknown entrance \"" + name + "\" for " + pattern + " in " + where + "; use trial_chambers, mineshaft, stronghold or none.");
                }
            }
            Integer oneIn = json.has("oneIn") || json.has("share") ? Integer.valueOf(oneIn(json, 1, where, warn)) : null;
            OceanMode oceanMode = json.has("ocean") ? ocean(json, OceanMode.SHIFT, where, warn) : null;
            overrides.add(new Rule(pattern, none, kind, oneIn, oceanMode));
        }
        return List.copyOf(overrides);
    }

    private static boolean bool(JsonObject json, String key, boolean fallback, String where, Consumer<String> warn) {
        JsonElement element = json.get(key);
        if (element == null) {
            return fallback;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean();
        }
        warn.accept(where + "." + key + " must be true or false; using " + fallback + ".");
        return fallback;
    }

    private static int integer(JsonObject json, String key, int fallback, int min, int max, Consumer<String> warn) {
        JsonElement element = json.get(key);
        if (element == null) {
            return fallback;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            int value = element.getAsInt();
            if (value < min || value > max) {
                warn.accept("entrances." + key + " must be between " + min + " and " + max + "; using " + Math.clamp(value, min, max) + ".");
            }
            return Math.clamp(value, min, max);
        }
        warn.accept("entrances." + key + " must be a whole number; using " + fallback + ".");
        return fallback;
    }

    /**
     * Reads {@code oneIn}. A config written while the setting was still {@code share}, a part from 0 to 1, keeps
     * working: the share is turned into the nearest one-in-so-many.
     */
    private static int oneIn(JsonObject json, int fallback, String where, Consumer<String> warn) {
        JsonElement element = json.get("oneIn");
        if (element == null) {
            JsonElement share = json.get("share");
            if (share == null) {
                return fallback;
            }
            if (share.isJsonPrimitive() && share.getAsJsonPrimitive().isNumber()) {
                return fromShare(share.getAsDouble());
            }
            warn.accept(where + ".share must be a number from 0 to 1; using oneIn " + fallback + ".");
            return fallback;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            int value = element.getAsInt();
            if (value < 0 || value > MAX_ONE_IN) {
                warn.accept(where + ".oneIn must be between 0 and " + MAX_ONE_IN + "; using " + Math.clamp(value, 0, MAX_ONE_IN) + ".");
            }
            return Math.clamp(value, 0, MAX_ONE_IN);
        }
        warn.accept(where + ".oneIn must be a whole number from 0 to " + MAX_ONE_IN + "; using " + fallback + ".");
        return fallback;
    }

    static int fromShare(double share) {
        return share <= 0.0 ? 0 : (int) Math.clamp(Math.round(1.0 / share), 1, MAX_ONE_IN);
    }

    private static OceanMode ocean(JsonObject json, OceanMode fallback, String where, Consumer<String> warn) {
        JsonElement element = json.get("ocean");
        if (element == null) {
            return fallback;
        }
        if (element.isJsonPrimitive()) {
            for (OceanMode mode : OceanMode.values()) {
                if (mode.name().equalsIgnoreCase(element.getAsString().trim())) {
                    return mode;
                }
            }
        }
        warn.accept(where + ".ocean must be \"shift\", \"skip\" or \"island\"; using \"" + fallback.name().toLowerCase(Locale.ROOT) + "\".");
        return fallback;
    }

    private static List<StructurePattern> patterns(JsonObject json, List<StructurePattern> fallback, String where, Consumer<String> warn) {
        JsonElement element = json.get("structures");
        if (element == null) {
            return fallback;
        }
        if (!element.isJsonArray()) {
            warn.accept(where + ".structures must be a list; using the default.");
            return fallback;
        }
        List<StructurePattern> patterns = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            StructurePattern pattern = entry.isJsonPrimitive() ? StructurePattern.parse(entry.getAsString()) : null;
            if (pattern == null) {
                warn.accept("Cannot understand " + entry + " in " + where + ".structures; it is ignored.");
            } else {
                patterns.add(pattern);
            }
        }
        return List.copyOf(patterns);
    }
}
