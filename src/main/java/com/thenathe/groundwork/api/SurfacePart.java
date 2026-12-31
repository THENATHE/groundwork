package com.thenathe.groundwork.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The above-ground part Groundwork added to an underground structure: where it stands, where its door is and which
 * structure it leads to. Plain, immutable data; see {@code docs/API.md}.
 *
 * @param kind            the entrance structure, such as {@code groundwork:entrance/stronghold}
 * @param structure       the id of the underground structure the part belongs to
 * @param structureStart  the chunk that underground structure's start is stored in
 * @param structureAnchor the bottom centre of the underground structure's first piece: where the way down leads
 * @param bounds          the box of the surface building, both corners included
 * @param door            the lower block of the doorway
 * @param doorFacing      the horizontal direction that points out of the building through the door
 * @param design          the template that was placed
 */
public record SurfacePart(
        Identifier kind,
        Identifier structure,
        ChunkPos structureStart,
        BlockPos structureAnchor,
        BoundingBox bounds,
        BlockPos door,
        Direction doorFacing,
        Identifier design
) {
    /** The block just outside the door, where a road should end. */
    public BlockPos approach() {
        return this.door.relative(this.doorFacing);
    }
}
