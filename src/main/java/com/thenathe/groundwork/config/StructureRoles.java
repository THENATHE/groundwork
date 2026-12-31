package com.thenathe.groundwork.config;

import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.config.StructureOverride.StructureRole;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The role a structure was given from outside, before any automatic check: by the user's overrides, or by one of
 * the structure tags {@code #groundwork:role/<role>} that other mods and data packs can fill.
 *
 * <p>The user's word is the strongest. A role in the overrides wins over every tag, and that includes
 * {@code auto}: writing it sends a tagged structure back to the automatic checks.
 */
public final class StructureRoles {
    /** Where a role came from, for the reason shown by {@code /groundwork info}. */
    public enum Source { CONFIG, TAG, NONE }

    public record Given(StructureRole role, Source source) {
        private static final Given NOTHING = new Given(StructureRole.AUTO, Source.NONE);

        /** True when the automatic checks decide. */
        public boolean isAutomatic() {
            return this.role == StructureRole.AUTO;
        }
    }

    private record RoleTag(StructureRole role, TagKey<Structure> tag) {
    }

    /**
     * A structure in several role tags takes the first of these. The roles that make Groundwork do least come
     * first, so a pack that asks for a structure to be left alone is not overruled by another pack's tag.
     */
    private static final List<RoleTag> BY_PRECEDENCE = roleTags(
            StructureRole.SKIP, StructureRole.SUBMERGED, StructureRole.FLOATING, StructureRole.VILLAGE, StructureRole.LAND);

    private StructureRoles() {
    }

    public static Given given(GroundworkSettings settings, @Nullable Identifier id, @Nullable Holder<Structure> holder) {
        StructureOverride override = settings.overrideFor(id, holder);
        return resolve(override == null ? null : override.role(), tag -> holder != null && holder.is(tag));
    }

    /** The order of authority alone, apart from registries: the role in the overrides if any, else the first tag. */
    static Given resolve(@Nullable StructureRole configured, Predicate<TagKey<Structure>> isIn) {
        if (configured != null) {
            return new Given(configured, Source.CONFIG);
        }
        for (RoleTag roleTag : BY_PRECEDENCE) {
            if (isIn.test(roleTag.tag())) {
                return new Given(roleTag.role(), Source.TAG);
            }
        }
        return Given.NOTHING;
    }

    public static TagKey<Structure> tagFor(StructureRole role) {
        return TagKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "role/" + role.name().toLowerCase()));
    }

    private static List<RoleTag> roleTags(StructureRole... roles) {
        List<RoleTag> tags = new ArrayList<>();
        for (StructureRole role : roles) {
            tags.add(new RoleTag(role, tagFor(role)));
        }
        return List.copyOf(tags);
    }
}
