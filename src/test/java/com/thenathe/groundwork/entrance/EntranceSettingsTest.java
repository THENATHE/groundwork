package com.thenathe.groundwork.entrance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.groundwork.entrance.SiteChooser.OceanMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EntranceSettingsTest {
    @TempDir
    Path folder;

    private static EntranceSettings read(String json, List<String> warnings) {
        return EntranceSettings.read(JsonParser.parseString(json).getAsJsonObject(), warnings::add);
    }

    private static Identifier id(String text) {
        return Identifier.parse(text);
    }

    @Test
    void aConfigFromBeforeEntrancesLoadsUnchangedWithTheDefaults() throws Exception {
        // What 0.4.0 wrote has no "entrances" section at all.
        Path file = this.folder.resolve("groundwork.json");
        String old = "{ \"terrain\": { \"enabled\": true, \"villages\": true, \"villageRadius\": 6 } }";
        Files.writeString(file, old, StandardCharsets.UTF_8);
        List<String> warnings = new ArrayList<>();
        EntranceSettings settings = EntranceSettings.load(file, warnings::add);
        assertEquals(EntranceSettings.defaults().toString(), settings.toString());
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(old, Files.readString(file, StandardCharsets.UTF_8), "reading must not rewrite the file");
    }

    @Test
    void aMissingOrBrokenFileGivesTheDefaults() throws Exception {
        assertEquals(EntranceSettings.defaults().toString(), EntranceSettings.load(this.folder.resolve("none.json"), warning -> { }).toString());
        Path broken = this.folder.resolve("broken.json");
        Files.writeString(broken, "{ not json", StandardCharsets.UTF_8);
        assertEquals(EntranceSettings.defaults().toString(), EntranceSettings.load(broken, warning -> { }).toString());
    }

    @Test
    void theDefaultsAreOnWithShiftAndEveryKind() {
        EntranceSettings defaults = EntranceSettings.defaults();
        assertTrue(defaults.enabled());
        assertEquals(OceanMode.SHIFT, defaults.ocean());
        for (EntranceKind kind : EntranceKind.values()) {
            assertTrue(defaults.kinds().get(kind).enabled());
            assertEquals(kind == EntranceKind.MINESHAFT ? 3 : 1, defaults.kinds().get(kind).oneIn());
        }
    }

    @Test
    void theWrittenDefaultSectionReadsBackAsTheDefaults() {
        JsonObject root = new JsonObject();
        root.add("entrances", EntranceSettings.defaultSection());
        List<String> warnings = new ArrayList<>();
        assertEquals(EntranceSettings.defaults().toString(), EntranceSettings.read(root, warnings::add).toString());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void kindsCanBeNamedByIdAndTurnedOffOrThinned() {
        List<String> warnings = new ArrayList<>();
        EntranceSettings settings = read("""
                { "entrances": { "ocean": "island", "shiftDistance": 48, "minDepth": 20,
                    "mineshafts": { "enabled": false, "structures": ["minecraft:mineshaft", "minecraft:mineshaft_mesa"] },
                    "strongholds": { "oneIn": 4, "structures": ["minecraft:stronghold", "bigmod:*"] } } }
                """, warnings);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(OceanMode.ISLAND, settings.ocean());
        assertEquals(48, settings.shiftDistance());
        assertEquals(20, settings.minDepth());
        assertNull(settings.resolve(id("minecraft:mineshaft"), null), "mineshafts are off");
        EntranceSettings.Resolved stronghold = settings.resolve(id("minecraft:stronghold"), null);
        assertNotNull(stronghold);
        assertEquals(EntranceKind.STRONGHOLD, stronghold.kind());
        assertEquals(4, stronghold.oneIn());
        assertEquals(OceanMode.ISLAND, stronghold.ocean());
        EntranceSettings.Resolved modded = settings.resolve(id("bigmod:deep_fortress"), null);
        assertNotNull(modded, "another mod's structure is taken in by its namespace");
        assertEquals(EntranceKind.STRONGHOLD, modded.kind());
        assertNull(settings.resolve(id("minecraft:village_plains"), null));
    }

    @Test
    void theOffSwitchTurnsEverythingOff() {
        EntranceSettings settings = read("""
                { "entrances": { "enabled": false, "strongholds": { "structures": ["minecraft:stronghold"] } } }
                """, new ArrayList<>());
        assertFalse(settings.enabled());
        assertNull(settings.resolve(id("minecraft:stronghold"), null));
    }

    @Test
    void overridesSettleSingleStructures() {
        List<String> warnings = new ArrayList<>();
        EntranceSettings settings = read("""
                { "entrances": {
                    "mineshafts": { "structures": ["minecraft:*"] },
                    "overrides": [
                      { "structure": "minecraft:mineshaft_mesa", "entrance": "none" },
                      { "structure": "mymod:vault", "entrance": "stronghold", "oneIn": 2, "ocean": "skip" },
                      { "structure": "minecraft:mineshaft", "oneIn": 10 } ] } }
                """, warnings);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertNull(settings.resolve(id("minecraft:mineshaft_mesa"), null), "the more exact entry wins over minecraft:*");
        EntranceSettings.Resolved vault = settings.resolve(id("mymod:vault"), null);
        assertNotNull(vault);
        assertEquals(EntranceKind.STRONGHOLD, vault.kind());
        assertEquals(2, vault.oneIn());
        assertEquals(OceanMode.SKIP, vault.ocean());
        EntranceSettings.Resolved mineshaft = settings.resolve(id("minecraft:mineshaft"), null);
        assertNotNull(mineshaft);
        assertEquals(EntranceKind.MINESHAFT, mineshaft.kind());
        assertEquals(10, mineshaft.oneIn());
        assertEquals(OceanMode.SHIFT, mineshaft.ocean());
    }

    @Test
    void wrongValuesAreReportedAndReplacedByTheDefaults() {
        List<String> warnings = new ArrayList<>();
        EntranceSettings settings = read("""
                { "entrances": { "ocean": "bridge", "shiftDistance": 5000, "trialChambers": { "oneIn": 70 },
                    "overrides": [ { "entrance": "stronghold" }, { "structure": "a:b", "entrance": "pyramid" } ] } }
                """, warnings);
        assertEquals(OceanMode.SHIFT, settings.ocean());
        assertTrue(settings.shiftDistance() <= EntranceSettings.MAX_SHIFT_DISTANCE);
        assertEquals(EntranceSettings.MAX_ONE_IN, settings.kinds().get(EntranceKind.TRIAL_CHAMBERS).oneIn());
        assertFalse(warnings.isEmpty());
        assertEquals(1, settings.overrides().size(), "the entry without a structure is dropped");
    }

    @Test
    void aShareFromAnOlderConfigIsReadAsOneInSoMany() {
        List<String> warnings = new ArrayList<>();
        EntranceSettings settings = read("""
                { "entrances": { "trialChambers": { "share": 1.0 }, "mineshafts": { "share": 0.25 }, "strongholds": { "share": 0 },
                    "overrides": [ { "structure": "mymod:vault", "entrance": "stronghold", "share": 0.5 },
                                   { "structure": "mymod:pit", "entrance": "mineshaft", "share": 0.3, "oneIn": 7 } ] } }
                """, warnings);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(1, settings.kinds().get(EntranceKind.TRIAL_CHAMBERS).oneIn());
        assertEquals(4, settings.kinds().get(EntranceKind.MINESHAFT).oneIn());
        assertEquals(0, settings.kinds().get(EntranceKind.STRONGHOLD).oneIn());
        assertEquals(2, settings.overrides().get(0).oneIn());
        assertEquals(7, settings.overrides().get(1).oneIn(), "oneIn goes before an old share");
        assertEquals(EntranceSettings.MAX_ONE_IN, EntranceSettings.fromShare(0.01), "a share rarer than one in ten becomes one in ten");
        assertEquals(1, EntranceSettings.fromShare(0.8));
    }
}
