package com.thenathe.groundwork.structure;

import java.util.ArrayList;
import java.util.List;

/**
 * What kind of thing a structure piece is, read from its template's blocks alone, before it is placed anywhere.
 *
 * <p>The blocks come in as {@link Trait}s, so this class knows nothing of the game's blocks and a few lines of
 * traits make a test piece. {@link BlockTraits} sorts real blocks, {@link PieceAnatomies} reads real templates.
 */
public final class PieceAnatomy {
    /** How a block counts towards a piece's shape. */
    public enum Trait {
        /** Air and the like: not part of the piece. */
        NOTHING,
        /** A worked block that carries: bricks, cobblestone, a stone slab, farmland. */
        MASS,
        /** Worked wood that carries: planks and the slabs and stairs cut from them. */
        WOODWORK,
        /** The world's own ground carried in the template: soil, sand, uncut rock. */
        EARTH,
        /** Wood as it grows: a trunk, a stem, roots. A building's beams are made of it too. */
        TIMBER,
        /** Leaves, plants, mushroom caps, vines. */
        FOLIAGE,
        /** A fence or a wall. */
        POST,
        /** A worked block that carries nothing: a door, a chest, a lantern. */
        FITTING,
        /** A worked block one walks through: a torch, a sign, a carpet. */
        TRIM,
        /** Open water. */
        WATER;

        public boolean carries() {
            return this == MASS || this == WOODWORK || this == EARTH || this == TIMBER;
        }

        boolean isWorked() {
            return this == MASS || this == WOODWORK || this == POST || this == FITTING || this == TRIM;
        }

        boolean isWood() {
            return this == WOODWORK || this == TIMBER;
        }

        boolean isGrowth() {
            return this == TIMBER || this == FOLIAGE;
        }
    }

    public enum Kind {
        /** Stands on level ground made for it. */
        BUILDING,
        /** Built to float or to lie on water: a hull, a raft, a pier's deck. Level ground suits it on land; its water is its own. */
        WATERCRAFT,
        /** Loose natural matter: a fallen log, driftwood, a single tree or bush. Lies wherever the ground is. */
        DEBRIS,
        /** A small thing set down beside buildings: a lamp post, a statue, a stall. Gets no platform of its own. */
        ORNAMENT,
        /** Nothing in it that could stand anywhere. */
        EMPTY
    }

    /** How much of a piece's outline rests on the ground. */
    public enum Base { SOLID, PARTIAL, OPEN }

    /** An unbroken run of carrying blocks in the rest row: the cells from firstX to lastX of one line of z. */
    public record FloorRun(int z, int firstX, int lastX) {
        public int length() {
            return this.lastX - this.firstX + 1;
        }
    }

    /**
     * The figures the kinds are told apart by; kept so the survey tool can print them.
     *
     * @param footprint   columns that hold a carrying block
     * @param spanX       how far those columns reach along x, and {@code spanZ} along z
     * @param restColumns of those, the ones that have begun by the rest row
     * @param lowerBody   the ones that have begun by three rows above the rest row
     * @param restCells   carrying blocks in the rest row itself
     * @param wallColumns columns with carrying blocks in both of the two rows above the rest row
     * @param rise        rows from the rest row to the highest carrying block, both counted
     * @param carrying    the carrying blocks of the whole piece
     * @param wood        how many of them are wood
     * @param flareRows   of the lower body's rows, how many see at least a tenth of its columns begin
     * @param legRows     how far above the rest row the row lies on which most of the lower body's columns begin
     */
    public record Measures(int footprint, int spanX, int spanZ, int restColumns, int lowerBody, int restCells, int worked, int growth, int earth,
                           int wallColumns, int rise, int carrying, int wood, int flareRows, int legRows, int boats) {
        /** How much of the lower body stands on the rest row: low for a hull on its keel or a hut on its legs. */
        public double restShare() {
            return this.lowerBody == 0 ? 0.0 : (double) this.restColumns / this.lowerBody;
        }
    }

    public static final PieceAnatomy EMPTY = new PieceAnatomy(Kind.EMPTY, Base.OPEN, 0, GroundFloor.EMPTY, List.of(), false, false,
            new Measures(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));

    private final Kind kind;
    private final Base base;
    private final int restRow;
    private final GroundFloor groundFloor;
    private final List<FloorRun> restRuns;
    private final boolean walled;
    private final boolean wide;
    private final Measures measures;

    private PieceAnatomy(Kind kind, Base base, int restRow, GroundFloor groundFloor, List<FloorRun> restRuns, boolean walled, boolean wide,
                         Measures measures) {
        this.kind = kind;
        this.base = base;
        this.restRow = restRow;
        this.groundFloor = groundFloor;
        this.restRuns = restRuns;
        this.walled = walled;
        this.wide = wide;
        this.measures = measures;
    }

    public Kind kind() {
        return this.kind;
    }

    public Base base() {
        return this.base;
    }

    /** True for what the ground is shaped for and filled under: a building, and a watercraft where it lies on land. */
    public boolean wantsLevelGround() {
        return this.kind == Kind.BUILDING || this.kind == Kind.WATERCRAFT;
    }

    public boolean isWatercraft() {
        return this.kind == Kind.WATERCRAFT;
    }

    /**
     * True for a building raised on legs: it rests on little, and its floor begins two rows or more above that. By
     * the water such a building is where it was meant to be; on dry land it is a building like any other.
     */
    public boolean standsOnLegs() {
        return this.kind == Kind.BUILDING && this.base == Base.OPEN && this.measures.legRows() >= PieceReading.SHORTEST_LEGS;
    }

    /** True for a piece with walls standing on its base, as against a platform, a plinth or a heap. */
    public boolean isWalled() {
        return this.walled;
    }

    /** True for a piece whose solid base is wide enough to be seen as a platform from afar: it gets the wide slope. */
    public boolean hasWideBase() {
        return this.wide;
    }

    public boolean isEmpty() {
        return this.kind == Kind.EMPTY;
    }

    /** The template row the piece rests on; see {@link PieceReading#restRow}. */
    public int restRow() {
        return this.restRow;
    }

    public GroundFloor groundFloor() {
        return this.groundFloor;
    }

    /** The carrying blocks of the rest row. */
    public List<FloorRun> restRuns() {
        return this.restRuns;
    }

    public int restCells() {
        return this.measures.restCells();
    }

    public Measures measures() {
        return this.measures;
    }

    /** Collects a template's blocks one by one. */
    public static final class Builder {
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;
        private final Trait[] traits;
        private int boats;

        public Builder(int sizeX, int sizeY, int sizeZ) {
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.traits = new Trait[sizeX * sizeY * sizeZ];
        }

        public Builder block(int x, int y, int z, Trait trait) {
            if (x >= 0 && y >= 0 && z >= 0 && x < this.sizeX && y < this.sizeY && z < this.sizeZ) {
                this.traits[(y * this.sizeZ + z) * this.sizeX + x] = trait;
            }
            return this;
        }

        /** A boat or raft stored in the template: something moored here. */
        public Builder boat() {
            this.boats++;
            return this;
        }

        public PieceAnatomy build() {
            return PieceReading.read(this.sizeX, this.sizeY, this.sizeZ, this.traits, this.boats);
        }
    }

    static PieceAnatomy of(Kind kind, Base base, int restRow, GroundFloor groundFloor, List<FloorRun> restRuns, boolean walled, boolean wide,
                           Measures measures) {
        return new PieceAnatomy(kind, base, restRow, groundFloor, List.copyOf(new ArrayList<>(restRuns)), walled, wide, measures);
    }
}
