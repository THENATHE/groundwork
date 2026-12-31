package com.thenathe.groundwork.api;

import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * A surface part as Groundwork will build it, worked out before its chunks exist. Since version 2.
 *
 * @param part  the same data {@link SurfaceParts#of} gives once the structure's start has been created
 * @param start the entrance's own structure start, for {@link ShapedGround}. It is a copy: nothing in the world
 *              refers to it, and it must not be put there
 */
public record PlannedPart(SurfacePart part, StructureStart start) {
}
