package com.thenathe.groundwork.config;

import org.jspecify.annotations.Nullable;

/**
 * Per-structure settings from the "overrides" section. Every field is optional; null means
 * "use the global value".
 */
public record StructureOverride(
        StructurePattern pattern,
        @Nullable Boolean terrain,
        @Nullable Boolean foundations,
        @Nullable Boolean grounding,
        @Nullable Boolean cutHills,
        @Nullable Integer slopeRadius,
        @Nullable Integer baseOffset,
        @Nullable Double slopeCurve,
        @Nullable StructureRole role
) {
    /** Lets a pack author settle a structure that the automatic water and height checks get wrong. */
    public enum StructureRole {
        AUTO, LAND, VILLAGE, FLOATING, SUBMERGED, SKIP;

        static @Nullable StructureRole parse(@Nullable String value) {
            if (value == null) {
                return null;
            }
            for (StructureRole role : values()) {
                if (role.name().equalsIgnoreCase(value.trim())) {
                    return role;
                }
            }
            return null;
        }
    }
}
