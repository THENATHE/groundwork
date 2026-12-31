package com.thenathe.groundwork.structure;

import com.thenathe.groundwork.terrain.StructureShape;
import java.util.Set;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/**
 * Everything Groundwork decided about one structure start: what kind of structure it is, which of the three
 * passes run for it, and how its ground is shaped.
 *
 * @param shape               the structure's buildings, kept pieces and sites; null when the terrain pass leaves it alone
 * @param unbeardedPieceBoxes the boxes (the same objects vanilla's beard keeps) of every piece whose ground vanilla's
 *                            beard no longer shapes
 * @param supportedPieceBoxes of those, the village buildings whose supporting beard is kept where the plan asks for it
 */
public record StructureProfile(
        String id,
        Role role,
        String reason,
        boolean terrain,
        boolean foundations,
        boolean grounding,
        boolean cutHills,
        @Nullable StructureShape shape,
        Set<BoundingBox> unbeardedPieceBoxes,
        Set<BoundingBox> supportedPieceBoxes
) {
    public enum Role {
        /** A building or ruin standing on dry land. */
        LAND,
        /** A spread-out settlement: each house gets its own level patch and the ground between them follows the hill. */
        VILLAGE,
        /** Boats, rafts, piers and anything built on the water surface. Its water is never filled. */
        FLOATING,
        /** Built under the water surface, such as a sunken ship or ocean ruin. Its water is never filled. */
        SUBMERGED,
        /** Far above the ground on purpose: sky islands, airships. */
        AIRBORNE,
        /** Below the natural surface on purpose. */
        BURIED,
        /** Not something Groundwork shapes. */
        SKIPPED
    }

    public static StructureProfile skipped(String id, String reason, boolean grounding) {
        return new StructureProfile(id, Role.SKIPPED, reason, false, false, grounding, false, null, Set.of(), Set.of());
    }
}
