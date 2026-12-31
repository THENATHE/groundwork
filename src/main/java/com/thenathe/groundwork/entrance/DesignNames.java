package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.mixin.SinglePoolElementAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import org.jspecify.annotations.Nullable;

/** The name of the template a pool element places, where it has one. */
final class DesignNames {
    private DesignNames() {
    }

    static @Nullable Identifier of(StructurePoolElement element) {
        if (element instanceof SinglePoolElement single) {
            return ((SinglePoolElementAccess) single).groundwork$templateLocation().left().orElse(null);
        }
        return null;
    }
}
