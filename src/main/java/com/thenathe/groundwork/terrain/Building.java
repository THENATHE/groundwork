package com.thenathe.groundwork.terrain;

import org.jspecify.annotations.Nullable;

/**
 * A piece that gets ground made for it: it stands on the ground, is seated on its natural ground and was not designed
 * for water. Everything here is worked out once per structure.
 */
public final class Building {
    private final StructureShape structure;
    private final PieceShape piece;
    private final Rect floorBounds;
    private final boolean pocket;
    private final boolean footings;
    private @Nullable ShoreJoin shoreJoin;
    private @Nullable Site site;

    Building(StructureShape structure, PieceShape piece, boolean pocket, boolean footings) {
        this.structure = structure;
        this.piece = piece;
        this.floorBounds = Rect.around(piece.groundFloor());
        this.pocket = pocket;
        this.footings = footings;
    }

    public StructureShape structure() {
        return this.structure;
    }

    public PieceShape piece() {
        return this.piece;
    }

    public Box box() {
        return this.piece.box();
    }

    public int level() {
        return this.piece.level();
    }

    /** The rectangle around the ground floor. */
    public Rect floorBounds() {
        return this.floorBounds;
    }

    /** Set into a hill by its pack: it gets its box cleared and its floor made solid, and the hill around it stays. */
    public boolean pocket() {
        return this.pocket;
    }

    /** True for a strayed building that gets ground in the natural water under its pad. */
    public boolean footings() {
        return this.footings;
    }

    public @Nullable ShoreJoin shoreJoin() {
        return this.shoreJoin;
    }

    void shoreJoin(@Nullable ShoreJoin join) {
        this.shoreJoin = join;
    }

    /** The site whose margin and fade the building shares; none for a pocket or a building too far out for a fade. */
    public @Nullable Site site() {
        return this.site;
    }

    void site(Site site) {
        this.site = site;
    }

    /**
     * The pad is the ground floor and the ring of eight neighbours around each of its columns. A pocket's pad stays
     * inside its box, because the hill beside it is left alone.
     */
    public boolean onPad(int x, int z) {
        if (!this.floorBounds.grown(1).contains(x, z) || (this.pocket && !this.box().covers(x, z))) {
            return false;
        }
        return this.piece.floorDistanceSquared(x, z) <= StructureShape.SKIRT_SQUARED;
    }

    /** Lower buildings come first, then the earlier piece of the earlier structure, whichever chunk asks. */
    int compareOrder(Building other) {
        if (this.level() != other.level()) {
            return Integer.compare(this.level(), other.level());
        }
        if (this.structure.traits().key() != other.structure.traits().key()) {
            return Long.compare(this.structure.traits().key(), other.structure.traits().key());
        }
        return Integer.compare(this.piece.index(), other.piece.index());
    }
}
