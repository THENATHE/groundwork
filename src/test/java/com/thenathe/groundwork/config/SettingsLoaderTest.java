package com.thenathe.groundwork.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsLoaderTest {
    @TempDir
    Path folder;

    @Test
    void writesDefaultsOnceAndReadsThemBack() throws Exception {
        Path file = this.folder.resolve("groundwork.json");
        List<String> warnings = new ArrayList<>();
        GroundworkSettings first = SettingsLoader.load(file, warnings::add);
        assertTrue(Files.exists(file));
        GroundworkSettings second = SettingsLoader.load(file, warnings::add);
        assertEquals(first.terrain(), second.terrain());
        assertEquals(first.grounding(), second.grounding());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void olderConfigsGetTheNewVillageSettings() {
        // A config written by 0.1.x has no villageSpacing or blendUndersides; upgrading keeps it and uses the defaults.
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "enabled": true, "villages": true, "villageRadius": 6 } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        GroundworkSettings settings = SettingsLoader.read(root, warnings::add);
        assertEquals(1.3, settings.terrain().villageSpacing());
        assertFalse(settings.terrain().blendUndersides());
        assertTrue(settings.terrain().spreadsVillages());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void configsFromBeforeTheNewShapingLoadUnchanged() {
        // The terrain section 0.3.0 writes: every value is kept, and the settings added since take their defaults.
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "enabled": true, "slopeRadius": 12, "wideSlopeRadius": 20, "slopeIrregularity": 0.5, "cutHills": false,
                    "maxFillHeight": 30, "maxUnderfillDepth": 40, "villages": true, "villageRadius": 8, "villageSpacing": 1.2,
                    "blendUndersides": true } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        GroundworkSettings.Terrain terrain = SettingsLoader.read(root, warnings::add).terrain();
        assertEquals(new GroundworkSettings.Terrain(true, 12, 20, 0.5, false, 30, 40, true, 8, 1.2, true, 6, 8,
                GroundworkSettings.WaterFootings.FOOTPRINT, 8, GroundworkSettings.ShoreJoin.FALLBACK, 6, 2, 4), terrain);
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void theWaterSettingsTakeTheirWordsInAnyCase() {
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "bigStep": 12, "waterFootings": "Never", "waterFootingDepth": 4, "shoreJoin": "never",
                    "shoreJoinDistance": 8, "shoreJoinDepth": 1 } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        GroundworkSettings.Terrain terrain = SettingsLoader.read(root, warnings::add).terrain();
        assertEquals(12, terrain.bigStep());
        assertEquals(GroundworkSettings.WaterFootings.NEVER, terrain.waterFootings());
        assertEquals(4, terrain.waterFootingDepth());
        assertEquals(GroundworkSettings.ShoreJoin.NEVER, terrain.shoreJoin());
        assertEquals(8, terrain.shoreJoinDistance());
        assertEquals(1, terrain.shoreJoinDepth());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void aWordThatIsNotListedTakesTheDefaultWithOneWarning() {
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "waterFootings": "always", "shoreJoin": true } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        GroundworkSettings.Terrain terrain = SettingsLoader.read(root, warnings::add).terrain();
        assertEquals(GroundworkSettings.WaterFootings.FOOTPRINT, terrain.waterFootings());
        assertEquals(GroundworkSettings.ShoreJoin.FALLBACK, terrain.shoreJoin());
        assertEquals(2, warnings.size());
    }

    @Test
    void spacingOfOneKeepsVillagesAsGenerated() {
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "villageSpacing": 1.0, "blendUndersides": true } }
                """).getAsJsonObject();
        GroundworkSettings settings = SettingsLoader.read(root, message -> { });
        assertFalse(settings.terrain().spreadsVillages());
        assertTrue(settings.terrain().blendUndersides());
    }

    @Test
    void brokenFileIsLeftUntouched() throws Exception {
        Path file = this.folder.resolve("groundwork.json");
        String broken = "{ \"terrain\": { \"slopeRadius\": 20, ";
        Files.writeString(file, broken, StandardCharsets.UTF_8);
        List<String> warnings = new ArrayList<>();
        GroundworkSettings settings = SettingsLoader.load(file, warnings::add);
        assertEquals(GroundworkSettings.defaults().terrain(), settings.terrain());
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
        assertEquals(1, warnings.size());
    }

    @Test
    void badValuesFallBackOneByOne() {
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "slopeRadius": 99, "cutHills": "yes", "outlineRoughness": 0.25 },
                  "grounding": { "walkways": "ALWAYS" } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        GroundworkSettings settings = SettingsLoader.read(root, warnings::add);
        assertEquals(32, settings.terrain().slopeRadius());
        assertTrue(settings.terrain().cutHills());
        assertEquals(0.25, settings.terrain().outlineRoughness());
        assertEquals(GroundworkSettings.Walkways.ALWAYS, settings.grounding().walkways());
        assertEquals(2, warnings.size());
    }

    @Test
    void theOutlineSettingFromBeforeItsRenameCarriesOver() {
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "slopeIrregularity": 0.35 } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        assertEquals(0.35, SettingsLoader.read(root, warnings::add).terrain().outlineRoughness());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void theNewOutlineNameWinsOverTheOldOneBesideIt() {
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "slopeIrregularity": 0.35, "outlineRoughness": 0.8 } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        assertEquals(0.8, SettingsLoader.read(root, warnings::add).terrain().outlineRoughness());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void aBadOldOutlineValueWarnsAndTakesTheDefault() {
        JsonObject root = JsonParser.parseString("""
                { "terrain": { "slopeIrregularity": "lots" } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        assertEquals(GroundworkSettings.defaults().terrain().outlineRoughness(), SettingsLoader.read(root, warnings::add).terrain().outlineRoughness());
        assertEquals(1, warnings.size());
    }

    @Test
    void newInstallsGetTheNewOutlineNameOnly() {
        JsonObject terrain = SettingsLoader.defaultDocument().getAsJsonObject("terrain");
        assertTrue(terrain.has("outlineRoughness"));
        assertFalse(terrain.has("slopeIrregularity"));
    }

    @Test
    void groundingSettingsFromBeforeTheRenameCarryOver() {
        // The grounding section as 0.4.0 and earlier wrote it, with every value away from its default.
        JsonObject root = JsonParser.parseString("""
                { "grounding": { "enabled": false, "pathMode": "keep", "clearUnsupportedPlants": false, "gravitySupport": false,
                                 "mixedPalettes": false, "mixMinimumShare": 0.4, "maxDepth": 7 },
                  "structures": { "overrides": { "mymod:barn": { "grounding": false } } } }
                """).getAsJsonObject();
        List<String> warnings = new ArrayList<>();
        GroundworkSettings settings = SettingsLoader.read(root, warnings::add);
        GroundworkSettings.Grounding grounding = settings.grounding();
        assertFalse(grounding.enabled());
        assertEquals(GroundworkSettings.Walkways.LEAVE, grounding.walkways());
        assertFalse(grounding.removeStrandedPlants());
        assertFalse(grounding.firmFallingBlocks());
        assertEquals(GroundworkSettings.Mixing.SINGLE, grounding.mixing());
        assertEquals(0.4, grounding.rareGroundCutoff());
        assertEquals(7, grounding.depthLimit());
        StructureOverride barn = settings.overrideFor(Identifier.fromNamespaceAndPath("mymod", "barn"), null);
        assertNotNull(barn);
        assertEquals(Boolean.FALSE, barn.grounding());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void everyOldPathModeHasItsWalkwaysChoice() {
        assertEquals(GroundworkSettings.Walkways.LEAVE, groundingOf("{ \"pathMode\": \"keep\" }").walkways());
        assertEquals(GroundworkSettings.Walkways.FIT, groundingOf("{ \"pathMode\": \"Adapt\" }").walkways());
        assertEquals(GroundworkSettings.Walkways.ALWAYS, groundingOf("{ \"pathMode\": \"always\" }").walkways());
        assertEquals(GroundworkSettings.Mixing.PATCHES, groundingOf("{ \"mixedPalettes\": true }").mixing());
    }

    @Test
    void aNewGroundingNameWinsOverTheOldOneBesideIt() {
        GroundworkSettings.Grounding grounding = groundingOf("""
                { "pathMode": "keep", "walkways": "always", "mixedPalettes": false, "mixing": "patches",
                  "mixMinimumShare": 0.4, "rareGroundCutoff": 0.2, "clearUnsupportedPlants": false, "removeStrandedPlants": true,
                  "gravitySupport": false, "firmFallingBlocks": true, "maxDepth": 7, "depthLimit": 3 }
                """);
        assertEquals(GroundworkSettings.Walkways.ALWAYS, grounding.walkways());
        assertEquals(GroundworkSettings.Mixing.PATCHES, grounding.mixing());
        assertEquals(0.2, grounding.rareGroundCutoff());
        assertTrue(grounding.removeStrandedPlants());
        assertTrue(grounding.firmFallingBlocks());
        assertEquals(3, grounding.depthLimit());
    }

    @Test
    void aBadOldPathModeWarnsAndTakesTheDefault() {
        List<String> warnings = new ArrayList<>();
        JsonObject root = JsonParser.parseString("{ \"grounding\": { \"pathMode\": \"sometimes\" } }").getAsJsonObject();
        assertEquals(GroundworkSettings.Walkways.FIT, SettingsLoader.read(root, warnings::add).grounding().walkways());
        assertEquals(1, warnings.size());
    }

    @Test
    void newInstallsGetTheNewGroundingNamesOnly() {
        JsonObject grounding = SettingsLoader.defaultDocument().getAsJsonObject("grounding");
        for (String name : List.of("enabled", "walkways", "mixing", "rareGroundCutoff", "removeStrandedPlants", "firmFallingBlocks", "depthLimit")) {
            assertTrue(grounding.has(name), name);
        }
        for (String name : List.of("pathMode", "clearUnsupportedPlants", "gravitySupport", "mixedPalettes", "mixMinimumShare", "maxDepth")) {
            assertFalse(grounding.has(name), name);
        }
        assertEquals(GroundworkSettings.defaults().grounding(), SettingsLoader.read(SettingsLoader.defaultDocument(), warning -> { }).grounding());
    }

    private static GroundworkSettings.Grounding groundingOf(String section) {
        JsonObject root = new JsonObject();
        root.add("grounding", JsonParser.parseString(section));
        List<String> warnings = new ArrayList<>();
        GroundworkSettings.Grounding grounding = SettingsLoader.read(root, warnings::add).grounding();
        assertTrue(warnings.isEmpty(), warnings.toString());
        return grounding;
    }

    @Test
    void overridesMergeBySpecificity() {
        JsonObject root = JsonParser.parseString("""
                { "structures": { "overrides": {
                    "*": { "slopeRadius": 10, "cutHills": false },
                    "mymod:*": { "role": "floating" },
                    "mymod:dock": { "slopeRadius": 4 },
                    "_note": { "role": "skip" } } } }
                """).getAsJsonObject();
        GroundworkSettings settings = SettingsLoader.read(root, message -> { });
        StructureOverride dock = settings.overrideFor(Identifier.fromNamespaceAndPath("mymod", "dock"), null);
        assertNotNull(dock);
        assertEquals(4, dock.slopeRadius());
        assertEquals(Boolean.FALSE, dock.cutHills());
        assertEquals(StructureOverride.StructureRole.FLOATING, dock.role());
        StructureOverride other = settings.overrideFor(Identifier.fromNamespaceAndPath("minecraft", "igloo"), null);
        assertNotNull(other);
        assertNull(other.role());
        assertEquals(3, settings.overrides().size());
    }

    @Test
    void patternsUnderstandEveryForm() {
        Identifier house = Identifier.fromNamespaceAndPath("mymod", "house");
        assertTrue(StructurePattern.parse("*").matches(house, null));
        assertTrue(StructurePattern.parse("mymod:*").matches(house, null));
        assertTrue(StructurePattern.parse("mymod.*").matches(house, null));
        assertTrue(StructurePattern.parse("mymod:house").matches(house, null));
        assertFalse(StructurePattern.parse("othermod:*").matches(house, null));
        assertFalse(StructurePattern.parse("#mymod:houses").matches(house, null));
        assertNull(StructurePattern.parse("Not Valid!"));
        assertNull(StructurePattern.parse("   "));
    }
}
