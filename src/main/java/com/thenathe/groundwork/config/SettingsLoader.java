package com.thenathe.groundwork.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.thenathe.groundwork.entrance.EntranceSettings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Reads {@code config/groundwork.json}. The file is written once with the defaults when it does not exist and is
 * never rewritten afterwards, so hand edits and unknown keys survive upgrades. A file that does not parse is left
 * untouched and the defaults are used until it is fixed.
 */
public final class SettingsLoader {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private SettingsLoader() {
    }

    public static GroundworkSettings load(Path file, Consumer<String> warn) {
        if (!Files.exists(file)) {
            writeDefaults(file, warn);
            return GroundworkSettings.defaults();
        }
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                warn.accept(file + " is not a JSON object; using the defaults until it is fixed. The file was not changed.");
                return GroundworkSettings.defaults();
            }
            root = parsed.getAsJsonObject();
        } catch (IOException | JsonParseException e) {
            warn.accept("Could not read " + file + " (" + e.getMessage() + "); using the defaults until it is fixed. The file was not changed.");
            return GroundworkSettings.defaults();
        }
        return read(root, warn);
    }

    static GroundworkSettings read(JsonObject root, Consumer<String> warn) {
        GroundworkSettings defaults = GroundworkSettings.defaults();
        Reader reader = new Reader(warn);

        JsonObject terrainJson = reader.section(root, "terrain");
        GroundworkSettings.Terrain terrainDefaults = defaults.terrain();
        GroundworkSettings.Terrain terrain = new GroundworkSettings.Terrain(
                reader.bool(terrainJson, "enabled", terrainDefaults.enabled()),
                reader.integer(terrainJson, "slopeRadius", terrainDefaults.slopeRadius(), 4, 32),
                reader.integer(terrainJson, "wideSlopeRadius", terrainDefaults.wideSlopeRadius(), 4, 32),
                reader.decimal(terrainJson, earlier(terrainJson, "outlineRoughness", "slopeIrregularity"), terrainDefaults.outlineRoughness(), 0.0, 1.0),
                reader.bool(terrainJson, "cutHills", terrainDefaults.cutHills()),
                reader.integer(terrainJson, "maxFillHeight", terrainDefaults.maxFillHeight(), 0, 64),
                reader.integer(terrainJson, "maxUnderfillDepth", terrainDefaults.maxUnderfillDepth(), 0, 64),
                reader.bool(terrainJson, "villages", terrainDefaults.villages()),
                reader.integer(terrainJson, "villageRadius", terrainDefaults.villageRadius(), 2, 16),
                reader.decimal(terrainJson, "villageSpacing", terrainDefaults.villageSpacing(), 1.0, 1.6),
                reader.bool(terrainJson, "blendUndersides", terrainDefaults.blendUndersides()),
                reader.integer(terrainJson, "villageMaxLift", terrainDefaults.villageMaxLift(), 0, 32),
                reader.integer(terrainJson, "bigStep", terrainDefaults.bigStep(), 3, 32),
                reader.choice(terrainJson, "waterFootings", terrainDefaults.waterFootings()),
                reader.integer(terrainJson, "waterFootingDepth", terrainDefaults.waterFootingDepth(), 0, 16),
                reader.choice(terrainJson, "shoreJoin", terrainDefaults.shoreJoin()),
                reader.integer(terrainJson, "shoreJoinDistance", terrainDefaults.shoreJoinDistance(), 1, 8),
                reader.integer(terrainJson, "shoreJoinDepth", terrainDefaults.shoreJoinDepth(), 1, 4),
                reader.integer(terrainJson, "cliffHeight", terrainDefaults.cliffHeight(), 0, 16));

        JsonObject foundationJson = reader.section(root, "foundations");
        GroundworkSettings.Foundations foundationDefaults = defaults.foundations();
        GroundworkSettings.Foundations foundations = new GroundworkSettings.Foundations(
                reader.bool(foundationJson, "enabled", foundationDefaults.enabled()),
                reader.integer(foundationJson, "maxDepth", foundationDefaults.maxDepth(), 1, 64),
                reader.bool(foundationJson, "sunkenStructures", foundationDefaults.sunkenStructures()),
                reader.patterns(foundationJson, "exclude", foundationDefaults.excluded()));

        JsonObject groundingJson = reader.section(root, "grounding");
        GroundworkSettings.Grounding groundingDefaults = defaults.grounding();
        // The second name of each pair below, and pathMode and mixedPalettes in the two readers, are the names
        // written by versions up to 0.4.0. They are read so that an upgrade keeps every value.
        GroundworkSettings.Grounding grounding = new GroundworkSettings.Grounding(
                reader.bool(groundingJson, "enabled", groundingDefaults.enabled()),
                reader.walkways(groundingJson, groundingDefaults.walkways()),
                reader.mixing(groundingJson, groundingDefaults.mixing()),
                reader.decimal(groundingJson, earlier(groundingJson, "rareGroundCutoff", "mixMinimumShare"), groundingDefaults.rareGroundCutoff(), 0.01, 1.0),
                reader.bool(groundingJson, earlier(groundingJson, "removeStrandedPlants", "clearUnsupportedPlants"), groundingDefaults.removeStrandedPlants()),
                reader.bool(groundingJson, earlier(groundingJson, "firmFallingBlocks", "gravitySupport"), groundingDefaults.firmFallingBlocks()),
                reader.integer(groundingJson, earlier(groundingJson, "depthLimit", "maxDepth"), groundingDefaults.depthLimit(), -1, 512));

        JsonObject structuresJson = reader.section(root, "structures");
        List<StructurePattern> excluded = reader.patterns(structuresJson, "exclude", defaults.excluded());
        List<StructureOverride> overrides = reader.overrides(structuresJson);
        List<String> excludedDimensions = reader.strings(reader.section(root, "dimensions"), "exclude");

        return new GroundworkSettings(terrain, foundations, grounding, excluded, overrides, excludedDimensions);
    }

    /**
     * The key to read a setting from. Some settings were renamed after 0.4.0. A file written by 0.4.0 or an earlier
     * version still holds the old name, and its value counts wherever the new name is not there too.
     */
    private static String earlier(JsonObject section, String name, String nameUpTo040) {
        return !section.has(name) && section.has(nameUpTo040) ? nameUpTo040 : name;
    }

    private static void writeDefaults(Path file, Consumer<String> warn) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(defaultDocument()) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            warn.accept("Could not write the default config to " + file + ": " + e.getMessage());
        }
    }

    /** The document written for new installs. Keys starting with "_" are notes and are ignored when reading. */
    static JsonObject defaultDocument() {
        GroundworkSettings defaults = GroundworkSettings.defaults();
        JsonObject root = new JsonObject();
        root.addProperty("_about", "Groundwork settings. Changes apply to chunks generated after a restart or /groundwork reload. "
                + "Existing terrain is never changed.");
        root.addProperty("_credits", "Ideas from StructBlend by TheFlareStar (terrain blending), Structure Generation Improver: "
                + "Foundations! by Vivideru (foundations and slopes) and StructureGrounding by Hardek (biome ground blocks). "
                + "Groundwork is its own implementation and contains none of their code.");

        JsonObject terrain = new JsonObject();
        terrain.addProperty("_about", "Reshapes the terrain around structures while it generates: a level patch under each building "
                + "that fades into the natural ground, further the bigger the step at the building's edge.");
        terrain.addProperty("enabled", defaults.terrain().enabled());
        terrain.addProperty("slopeRadius", defaults.terrain().slopeRadius());
        terrain.addProperty("wideSlopeRadius", defaults.terrain().wideSlopeRadius());
        terrain.addProperty("_outlineRoughness", "How uneven the outer edge of the shaped ground is (0 to 1). At 0 every slope runs "
                + "out the same distance from its building and the edge is a smooth line; towards 1 the slope ends up to a third "
                + "sooner in places, which also means less ground is touched.");
        terrain.addProperty("outlineRoughness", defaults.terrain().outlineRoughness());
        terrain.addProperty("cutHills", defaults.terrain().cutHills());
        terrain.addProperty("maxFillHeight", defaults.terrain().maxFillHeight());
        terrain.addProperty("maxUnderfillDepth", defaults.terrain().maxUnderfillDepth());
        terrain.addProperty("villages", defaults.terrain().villages());
        terrain.addProperty("villageRadius", defaults.terrain().villageRadius());
        terrain.addProperty("_villageSpacing", "Spreads the buildings of a village apart around its centre (1.0 = as generated, up to 1.6), "
                + "so the ground between them has room to slope, and lays new paths between the doors in place of the old roads. "
                + "Every building is kept, neighbours end at least three blocks apart, and a building generated in the water is moved ashore.");
        terrain.addProperty("villageSpacing", defaults.terrain().villageSpacing());
        terrain.addProperty("_villageMaxLift", "How far above or below its own natural ground a village house's floor may end when the village is "
                + "levelled (0 to 32). Neighbours that cannot meet within this keep a step between them instead of one standing on a pedestal.");
        terrain.addProperty("villageMaxLift", defaults.terrain().villageMaxLift());
        terrain.addProperty("_bigStep", "The tallest bare face left right beside a building (3 to 32). Beside a taller drop the ground around "
                + "is built up as a bank, and the building gets the wide slope radius.");
        terrain.addProperty("bigStep", defaults.terrain().bigStep());
        terrain.addProperty("_waterFootings", "footprint or never. A land building that stands over natural water and could not be moved "
                + "ashore gets ground under its own floor and one block around, from the bed up, however deep the water. Buildings meant "
                + "for water keep all of it.");
        terrain.addProperty("waterFootings", choiceName(defaults.terrain().waterFootings()));
        terrain.addProperty("_shoreJoin", "fallback or never. A land building left standing as an island in shallow water is joined to dry land "
                + "within shoreJoinDistance by a strip of ground as wide as a path, through water up to shoreJoinDepth deep.");
        terrain.addProperty("shoreJoin", choiceName(defaults.terrain().shoreJoin()));
        terrain.addProperty("shoreJoinDistance", defaults.terrain().shoreJoinDistance());
        terrain.addProperty("shoreJoinDepth", defaults.terrain().shoreJoinDepth());
        terrain.addProperty("_cliffHeight", "A natural drop of at least this many blocks from one column to the next is a cliff and is kept "
                + "(0 to 16, 0 keeps none). No slope, bank or fill is laid across a cliff more than three blocks from a building, nor "
                + "across one twice as tall right beside or under it: the ground a building needs is built straight down to the edge "
                + "and the face and the land or water below stay as the terrain made them.");
        terrain.addProperty("cliffHeight", defaults.terrain().cliffHeight());
        root.add("terrain", terrain);

        JsonObject foundations = new JsonObject();
        foundations.addProperty("_about", "Fills air gaps left under structure floors (caves, carver holes, dips). Never fills water, except that "
                + "sunkenStructures settles ocean ruins and sunken ships onto the seabed by filling the water trapped under their floors.");
        foundations.addProperty("enabled", defaults.foundations().enabled());
        foundations.addProperty("maxDepth", defaults.foundations().maxDepth());
        foundations.addProperty("sunkenStructures", defaults.foundations().sunkenStructures());
        JsonArray foundationExclude = new JsonArray();
        defaults.foundations().excluded().forEach(pattern -> foundationExclude.add(pattern.toString()));
        foundations.add("exclude", foundationExclude);
        root.add("foundations", foundations);

        JsonObject grounding = new JsonObject();
        grounding.addProperty("_about", "Dresses the grass, dirt, sand and gravel a structure brings in the ground blocks found around it: "
                + "open soil takes the local surface, soil under a block or under water what lies under the surface or on the bed. "
                + "Block tags under groundwork:grounding/ say which blocks count.");
        grounding.addProperty("enabled", defaults.grounding().enabled());
        grounding.addProperty("_walkways", "leave (path blocks stay as built), fit (a path block stays where the ground is grass or "
                + "dirt, and elsewhere becomes the packed form of the local ground, such as sandstone on sand) or always (path blocks "
                + "are dressed like any other soil).");
        grounding.addProperty("walkways", choiceName(defaults.grounding().walkways()));
        grounding.addProperty("_mixing", "patches (where the ground nearby is a mix, soil takes the same mix in patches) or single "
                + "(only the commonest block). rareGroundCutoff (0.01 to 1) is the share of the ground a block needs to join the mix.");
        grounding.addProperty("mixing", choiceName(defaults.grounding().mixing()));
        grounding.addProperty("rareGroundCutoff", defaults.grounding().rareGroundCutoff());
        grounding.addProperty("removeStrandedPlants", defaults.grounding().removeStrandedPlants());
        grounding.addProperty("firmFallingBlocks", defaults.grounding().firmFallingBlocks());
        grounding.addProperty("_depthLimit", "Soil more than this many blocks below the natural ground is left as built (-1: no limit).");
        grounding.addProperty("depthLimit", defaults.grounding().depthLimit());
        root.add("grounding", grounding);

        JsonObject structures = new JsonObject();
        structures.addProperty("_about", "Patterns: \"*\", \"mymod:*\", \"#mymod:tag\" or \"mymod:structure\". "
                + "Overrides accept terrain, foundations, grounding, cutHills (true/false), slopeRadius, baseOffset (blocks), "
                + "slopeCurve (0.5 to 2) and role (auto, land, village, floating, submerged, skip).");
        structures.add("exclude", new JsonArray());
        JsonObject overrides = new JsonObject();
        JsonObject example = new JsonObject();
        example.addProperty("role", "floating");
        overrides.add("_example:boat_dock", example);
        structures.add("overrides", overrides);
        root.add("structures", structures);

        JsonObject dimensions = new JsonObject();
        dimensions.addProperty("_about", "Dimension ids Groundwork leaves alone, for example \"minecraft:the_nether\". "
                + "Void worlds such as the End are skipped automatically.");
        dimensions.add("exclude", new JsonArray());
        root.add("dimensions", dimensions);
        root.add("entrances", EntranceSettings.defaultSection());
        return root;
    }

    private static String choiceName(Enum<?> choice) {
        return choice.name().toLowerCase(Locale.ROOT);
    }

    /** Lenient field reader: a missing or malformed value falls back to its default with one warning. */
    private record Reader(Consumer<String> warn) {
        JsonObject section(JsonObject root, String name) {
            JsonElement element = root.get(name);
            if (element == null) {
                return new JsonObject();
            }
            if (!element.isJsonObject()) {
                this.warn.accept("Config section \"" + name + "\" should be an object; using its defaults.");
                return new JsonObject();
            }
            return element.getAsJsonObject();
        }

        boolean bool(JsonObject section, String key, boolean fallback) {
            JsonElement element = section.get(key);
            if (element == null) {
                return fallback;
            }
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
                return element.getAsBoolean();
            }
            this.warn.accept("Config value \"" + key + "\" should be true or false; using " + fallback + ".");
            return fallback;
        }

        int integer(JsonObject section, String key, int fallback, int min, int max) {
            JsonElement element = section.get(key);
            if (element == null) {
                return fallback;
            }
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                int value = element.getAsInt();
                if (value < min || value > max) {
                    this.warn.accept("Config value \"" + key + "\" must be between " + min + " and " + max + "; clamping " + value + ".");
                }
                return Math.clamp(value, min, max);
            }
            this.warn.accept("Config value \"" + key + "\" should be a whole number; using " + fallback + ".");
            return fallback;
        }

        double decimal(JsonObject section, String key, double fallback, double min, double max) {
            JsonElement element = section.get(key);
            if (element == null) {
                return fallback;
            }
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                double value = element.getAsDouble();
                if (value < min || value > max) {
                    this.warn.accept("Config value \"" + key + "\" must be between " + min + " and " + max + "; clamping " + value + ".");
                }
                return Math.clamp(value, min, max);
            }
            this.warn.accept("Config value \"" + key + "\" should be a number; using " + fallback + ".");
            return fallback;
        }

        /** {@code walkways}, or {@code pathMode} as files up to 0.4.0 have it: keep, adapt or always. */
        GroundworkSettings.Walkways walkways(JsonObject section, GroundworkSettings.Walkways fallback) {
            if (section.has("walkways") || !section.has("pathMode")) {
                return this.choice(section, "walkways", fallback);
            }
            String text = this.string(section, "pathMode");
            if ("keep".equalsIgnoreCase(text)) {
                return GroundworkSettings.Walkways.LEAVE;
            }
            if ("adapt".equalsIgnoreCase(text)) {
                return GroundworkSettings.Walkways.FIT;
            }
            if ("always".equalsIgnoreCase(text)) {
                return GroundworkSettings.Walkways.ALWAYS;
            }
            this.warn.accept("Config value \"pathMode\" should be keep, adapt or always; using " + choiceName(fallback) + ".");
            return fallback;
        }

        /** {@code mixing}, or {@code mixedPalettes} (true or false) as files up to 0.4.0 have it. */
        GroundworkSettings.Mixing mixing(JsonObject section, GroundworkSettings.Mixing fallback) {
            if (section.has("mixing") || !section.has("mixedPalettes")) {
                return this.choice(section, "mixing", fallback);
            }
            boolean mixed = this.bool(section, "mixedPalettes", fallback == GroundworkSettings.Mixing.PATCHES);
            return mixed ? GroundworkSettings.Mixing.PATCHES : GroundworkSettings.Mixing.SINGLE;
        }

        /** One of an enum's names, in any case. Anything else takes the default with one warning. */
        <E extends Enum<E>> E choice(JsonObject section, String key, E fallback) {
            JsonElement element = section.get(key);
            if (element == null) {
                return fallback;
            }
            List<String> names = new ArrayList<>();
            for (E choice : fallback.getDeclaringClass().getEnumConstants()) {
                if (element.isJsonPrimitive() && choice.name().equalsIgnoreCase(element.getAsString())) {
                    return choice;
                }
                names.add(choiceName(choice));
            }
            this.warn.accept("Config value \"" + key + "\" should be one of " + String.join(", ", names) + "; using " + choiceName(fallback) + ".");
            return fallback;
        }

        @Nullable String string(JsonObject section, String key) {
            JsonElement element = section.get(key);
            return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
        }

        List<String> strings(JsonObject section, String key) {
            JsonElement element = section.get(key);
            List<String> values = new ArrayList<>();
            if (element == null) {
                return values;
            }
            if (!element.isJsonArray()) {
                this.warn.accept("Config value \"" + key + "\" should be a list of strings.");
                return values;
            }
            for (JsonElement entry : element.getAsJsonArray()) {
                if (entry.isJsonPrimitive()) {
                    values.add(entry.getAsString());
                }
            }
            return values;
        }

        List<StructurePattern> patterns(JsonObject section, String key, List<StructurePattern> fallback) {
            if (!section.has(key)) {
                return fallback;
            }
            List<StructurePattern> patterns = new ArrayList<>();
            for (String text : this.strings(section, key)) {
                StructurePattern pattern = StructurePattern.parse(text);
                if (pattern == null) {
                    this.warn.accept("Ignoring structure pattern \"" + text + "\" in \"" + key + "\": not an id, namespace or tag.");
                } else {
                    patterns.add(pattern);
                }
            }
            return List.copyOf(patterns);
        }

        List<StructureOverride> overrides(JsonObject structures) {
            JsonObject section = this.section(structures, "overrides");
            List<StructureOverride> overrides = new ArrayList<>();
            for (Map.Entry<String, JsonElement> entry : section.entrySet()) {
                String key = entry.getKey();
                if (key.startsWith("_")) {
                    continue;
                }
                StructurePattern pattern = StructurePattern.parse(key);
                if (pattern == null || !entry.getValue().isJsonObject()) {
                    this.warn.accept("Ignoring override \"" + key + "\": it needs a structure pattern and an object of settings.");
                    continue;
                }
                JsonObject values = entry.getValue().getAsJsonObject();
                String roleText = this.string(values, "role");
                StructureOverride.StructureRole role = StructureOverride.StructureRole.parse(roleText);
                if (roleText != null && role == null) {
                    this.warn.accept("Override \"" + key + "\" has an unknown role \"" + roleText + "\"; ignoring the role.");
                }
                overrides.add(new StructureOverride(
                        pattern,
                        this.optionalBool(values, "terrain"),
                        this.optionalBool(values, "foundations"),
                        this.optionalBool(values, "grounding"),
                        this.optionalBool(values, "cutHills"),
                        this.optionalInt(values, "slopeRadius", 2, 32),
                        this.optionalInt(values, "baseOffset", -16, 16),
                        this.optionalDouble(values, "slopeCurve", 0.5, 2.0),
                        role));
            }
            return List.copyOf(overrides);
        }

        // Optional values are only used when present and well formed; anything else leaves the global value in charge.
        @Nullable Boolean optionalBool(JsonObject section, String key) {
            JsonElement element = section.get(key);
            if (element == null) {
                return null;
            }
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
                return element.getAsBoolean();
            }
            this.warn.accept("Override value \"" + key + "\" should be true or false; ignoring it.");
            return null;
        }

        @Nullable Integer optionalInt(JsonObject section, String key, int min, int max) {
            JsonElement element = section.get(key);
            if (element == null) {
                return null;
            }
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                return this.integer(section, key, min, min, max);
            }
            this.warn.accept("Override value \"" + key + "\" should be a whole number; ignoring it.");
            return null;
        }

        @Nullable Double optionalDouble(JsonObject section, String key, double min, double max) {
            JsonElement element = section.get(key);
            if (element == null) {
                return null;
            }
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                return this.decimal(section, key, min, min, max);
            }
            this.warn.accept("Override value \"" + key + "\" should be a number; ignoring it.");
            return null;
        }
    }
}
