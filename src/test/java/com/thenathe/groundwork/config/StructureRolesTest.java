package com.thenathe.groundwork.config;

import com.thenathe.groundwork.config.StructureOverride.StructureRole;
import com.thenathe.groundwork.config.StructureRoles.Source;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureRolesTest {
    private static Predicate<TagKey<Structure>> taggedAs(StructureRole... roles) {
        Set<TagKey<Structure>> tags = new java.util.HashSet<>();
        for (StructureRole role : roles) {
            tags.add(StructureRoles.tagFor(role));
        }
        return tags::contains;
    }

    @Test
    void withNothingSaidTheAutomaticChecksDecide() {
        StructureRoles.Given given = StructureRoles.resolve(null, taggedAs());
        assertTrue(given.isAutomatic());
        assertEquals(Source.NONE, given.source());
    }

    @Test
    void aRoleTagSetsTheRole() {
        for (StructureRole role : new StructureRole[]{StructureRole.VILLAGE, StructureRole.LAND, StructureRole.FLOATING,
                StructureRole.SUBMERGED, StructureRole.SKIP}) {
            StructureRoles.Given given = StructureRoles.resolve(null, taggedAs(role));
            assertEquals(role, given.role());
            assertEquals(Source.TAG, given.source());
            assertFalse(given.isAutomatic());
        }
    }

    @Test
    void theUsersOverrideWinsOverATag() {
        StructureRoles.Given given = StructureRoles.resolve(StructureRole.LAND, taggedAs(StructureRole.SKIP, StructureRole.VILLAGE));
        assertEquals(StructureRole.LAND, given.role());
        assertEquals(Source.CONFIG, given.source());
    }

    @Test
    void autoInTheOverridesSendsATaggedStructureBackToTheAutomaticChecks() {
        StructureRoles.Given given = StructureRoles.resolve(StructureRole.AUTO, taggedAs(StructureRole.FLOATING));
        assertTrue(given.isAutomatic());
        assertEquals(Source.CONFIG, given.source());
    }

    @Test
    void severalTagsAreSettledInAFixedOrder() {
        assertEquals(StructureRole.SKIP, StructureRoles.resolve(null, taggedAs(StructureRole.values())).role());
        assertEquals(StructureRole.SUBMERGED, StructureRoles.resolve(null,
                taggedAs(StructureRole.LAND, StructureRole.VILLAGE, StructureRole.FLOATING, StructureRole.SUBMERGED)).role());
        assertEquals(StructureRole.FLOATING, StructureRoles.resolve(null,
                taggedAs(StructureRole.LAND, StructureRole.VILLAGE, StructureRole.FLOATING)).role());
        assertEquals(StructureRole.VILLAGE, StructureRoles.resolve(null, taggedAs(StructureRole.LAND, StructureRole.VILLAGE)).role());
    }

    @Test
    void thereIsNoTagForAuto() {
        assertTrue(StructureRoles.resolve(null, taggedAs(StructureRole.AUTO)).isAutomatic());
    }

    @Test
    void theTagsAreNamedAfterTheRoles() {
        assertEquals("groundwork:role/village", StructureRoles.tagFor(StructureRole.VILLAGE).location().toString());
        assertEquals("groundwork:role/skip", StructureRoles.tagFor(StructureRole.SKIP).location().toString());
    }
}
