package com.thenathe.groundwork.terrain;

/**
 * What the shaping does to one column. Ground is only ever made as a whole run of blocks and space is only ever
 * cleared as a whole run, so a column is described by a few heights.
 *
 * @param natural       the natural height of the column: its top solid block before any shaping
 * @param top           the top solid block the shaping leaves at the surface; equal to {@code natural} where the
 *                      surface is not changed
 * @param solidFrom     the lowest block made solid, up to {@code top}; {@link #NOTHING} where no ground is made
 * @param clearTo       the highest block cleared above {@code top}; {@link #NOTHING} where nothing is cleared
 * @param roomFrom      the lowest block of a space cleared under the surface for a building set into a hill or
 *                      standing under another; {@link #NOTHING} for none
 * @param roomTo        the highest block of that space
 * @param roomFloorFrom the lowest block made solid under that space
 * @param replacesWater true for a footing or a shore join, where the new ground takes the place of natural water
 * @param gameSupport   true where the game's own supporting ground for a village building is kept, because the
 *                      column is natural water under its pad and no footing may be made there
 */
public record ColumnShape(int natural, int top, int solidFrom, int clearTo, int roomFrom, int roomTo, int roomFloorFrom,
                          boolean replacesWater, boolean gameSupport) {
    public static final int NOTHING = Integer.MIN_VALUE;

    static ColumnShape untouched(int natural) {
        return new ColumnShape(natural, natural, NOTHING, NOTHING, NOTHING, NOTHING, NOTHING, false, false);
    }

    static ColumnShape gameSupport(int natural) {
        return new ColumnShape(natural, natural, NOTHING, NOTHING, NOTHING, NOTHING, NOTHING, false, true);
    }

    /** True when any block of the column is made solid or cleared. */
    public boolean changesBlocks() {
        return this.solidFrom != NOTHING || this.clearTo != NOTHING || this.roomFrom != NOTHING;
    }

    public boolean raised() {
        return this.top > this.natural;
    }

    public boolean cut() {
        return this.top < this.natural;
    }

    public boolean hasRoom() {
        return this.roomFrom != NOTHING;
    }

    /** True where the shaping wants a block solid whatever the terrain made of it. */
    public boolean solidAt(int y) {
        return (this.solidFrom != NOTHING && y >= this.solidFrom && y <= this.top)
                || (this.roomFrom != NOTHING && y >= this.roomFloorFrom && y < this.roomFrom);
    }

    /** True where the shaping wants a block open whatever the terrain made of it. */
    public boolean clearAt(int y) {
        return (this.clearTo != NOTHING && y > this.top && y <= this.clearTo)
                || (this.roomFrom != NOTHING && y >= this.roomFrom && y <= this.roomTo);
    }

    public int lowestChange() {
        int lowest = Integer.MAX_VALUE;
        if (this.solidFrom != NOTHING) {
            lowest = this.solidFrom;
        } else if (this.clearTo != NOTHING) {
            lowest = this.top + 1;
        }
        return this.roomFrom != NOTHING ? Math.min(lowest, this.roomFloorFrom) : lowest;
    }

    public int highestChange() {
        int highest = Integer.MIN_VALUE;
        if (this.clearTo != NOTHING) {
            highest = this.clearTo;
        } else if (this.solidFrom != NOTHING) {
            highest = this.top;
        }
        return this.roomFrom != NOTHING ? Math.max(highest, this.roomTo) : highest;
    }
}
