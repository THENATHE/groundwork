package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.terrain.Box;

/**
 * The way down from a surface building to an underground structure, as pure geometry: a spiral stair in a well, a
 * landing room at its foot and a passage from there to the arrival point beside the structure.
 *
 * <p>Every block is a function of its position, so chunks can place their share in any order and agree.
 *
 * <p>The well is 5 by 5 outside and 3 by 3 inside, around a newel. Going down clockwise, each side of the newel
 * holds a stair and each corner a landing one block lower, so a full turn drops four blocks and leaves three blocks
 * of headroom. The landing room is 5 by 5 inside and three high, so the passage can leave on any side. The passage
 * is one block wide and three high. It first runs parallel to the side of the structure it arrives at, then
 * straight towards it.
 *
 * @param topY    the row of the building's floor at the well; the first stair is in this row
 * @param entry   the side of the well the stair is stepped onto from
 * @param walkY   the row a player's feet are in at the bottom and along the passage
 * @param arrival the side of the structure the passage arrives at; its last stretch runs against this direction
 * @param endX    the arrival point, the last cell of the passage
 */
public record ShaftRoute(int wellX, int wellZ, int topY, Side entry, int walkY, Side arrival, int endX, int endZ) {
    /** Rows of headroom in the landing room and the passage. */
    public static final int HEADROOM = 3;
    /** How far the landing room's walls are from the well's centre. */
    public static final int ROOM_REACH = 3;
    /** The shortest well that still has a full turn above its landing room. */
    public static final int MIN_DROP = 8;
    private static final int LIGHT_SPACING = 8;

    public enum Kind { NONE, AIR, WALL, FLOOR, NEWEL, TREAD, LANDING, LIGHT }

    /**
     * What one block of the route is.
     *
     * @param facing for a tread the side it rises towards, for a light the side it faces away from its wall
     */
    public record Cell(Kind kind, Side facing) {
        private static final Cell NONE = new Cell(Kind.NONE, Side.NORTH);
        private static final Cell AIR = new Cell(Kind.AIR, Side.NORTH);
        private static final Cell WALL = new Cell(Kind.WALL, Side.NORTH);
        private static final Cell FLOOR = new Cell(Kind.FLOOR, Side.NORTH);
        private static final Cell NEWEL = new Cell(Kind.NEWEL, Side.NORTH);
        private static final Cell LANDING = new Cell(Kind.LANDING, Side.NORTH);

        /** True for a block a player can be in. */
        public boolean open() {
            return this.kind == Kind.AIR || this.kind == Kind.LIGHT;
        }
    }

    public int floorY() {
        return this.walkY - 1;
    }

    private int ceilingY() {
        return this.walkY + HEADROOM;
    }

    /** The well with its landing room. */
    public Box wellBox() {
        return new Box(this.wellX - ROOM_REACH, this.floorY(), this.wellZ - ROOM_REACH, this.wellX + ROOM_REACH, this.topY, this.wellZ + ROOM_REACH);
    }

    /** The stretch of the passage that runs parallel to the structure's side, walls included. */
    public Box firstLegBox() {
        int cornerX = this.cornerX();
        int cornerZ = this.cornerZ();
        return new Box(Math.min(this.wellX, cornerX) - 1, this.floorY(), Math.min(this.wellZ, cornerZ) - 1,
                Math.max(this.wellX, cornerX) + 1, this.ceilingY(), Math.max(this.wellZ, cornerZ) + 1);
    }

    /** The stretch of the passage that runs straight at the structure, walls included. */
    public Box secondLegBox() {
        int cornerX = this.cornerX();
        int cornerZ = this.cornerZ();
        return new Box(Math.min(this.endX, cornerX) - 1, this.floorY(), Math.min(this.endZ, cornerZ) - 1,
                Math.max(this.endX, cornerX) + 1, this.ceilingY(), Math.max(this.endZ, cornerZ) + 1);
    }

    /** Where the passage turns towards the structure. */
    public int cornerX() {
        return this.arrival.alongX() ? this.wellX : this.endX;
    }

    public int cornerZ() {
        return this.arrival.alongX() ? this.endZ : this.wellZ;
    }

    public Cell at(int x, int y, int z) {
        int dx = x - this.wellX;
        int dz = z - this.wellZ;
        int ring = Math.max(Math.abs(dx), Math.abs(dz));
        boolean roomRows = y >= this.walkY && y < this.ceilingY();
        if (ring <= 1 && y >= this.floorY() && y <= this.topY) {
            return this.stairCell(dx, dz, y);
        }
        if (roomRows) {
            int along = this.passageIndex(x, z);
            if (along >= 0) {
                boolean light = y == this.ceilingY() - 1 && ring > ROOM_REACH && (along % LIGHT_SPACING == 0 || along == this.passageLength() - 1);
                return light ? new Cell(Kind.LIGHT, this.passageLightFacing(x, z)) : Cell.AIR;
            }
            if (ring == 2) {
                boolean corner = dx == dz && y == this.walkY + 1;
                return corner ? new Cell(Kind.LIGHT, dx > 0 ? Side.WEST : Side.EAST) : Cell.AIR;
            }
        }
        if (ring <= ROOM_REACH && y >= this.floorY() && y <= this.ceilingY()) {
            if (y == this.floorY()) {
                return Cell.FLOOR;
            }
            if (ring == ROOM_REACH || y == this.ceilingY()) {
                return Cell.WALL;
            }
        }
        if (ring == 2 && y > this.ceilingY() && y < this.topY) {
            return Cell.WALL;
        }
        if (y >= this.floorY() && y <= this.ceilingY() && this.besidePassage(x, z)) {
            return y == this.floorY() ? Cell.FLOOR : Cell.WALL;
        }
        return Cell.NONE;
    }

    /** The 3 by 3 inside the well: newel, stairs, landings and the air between the turns. */
    private Cell stairCell(int dx, int dz, int y) {
        if (y == this.floorY()) {
            return Cell.FLOOR;
        }
        if (dx == 0 && dz == 0) {
            return Cell.NEWEL;
        }
        int position = this.ringPosition(dx, dz);
        int below = this.topY - y;
        if (position % 2 == 0) {
            if (Math.floorMod(2 * below - position, 8) == 0) {
                return new Cell(Kind.TREAD, this.sideAt(position).counterClockwise());
            }
        } else if (below >= 1 && Math.floorMod(2 * below - 1 - position, 8) == 0) {
            return Cell.LANDING;
        }
        // A torch two rows above the landing in one corner, once every turn.
        if (position == 3 && Math.floorMod(below, 4) == 0 && y - 2 >= this.walkY) {
            return new Cell(Kind.LIGHT, this.entry.counterClockwise());
        }
        return Cell.AIR;
    }

    /** 0 for the side the stair is entered from, then clockwise: sides are even, corners odd. */
    private int ringPosition(int dx, int dz) {
        Side side = this.entry;
        for (int position = 0; position < 8; position += 2) {
            Side next = side.clockwise();
            if (dx == side.dx() && dz == side.dz()) {
                return position;
            }
            if (dx == side.dx() + next.dx() && dz == side.dz() + next.dz()) {
                return position + 1;
            }
            side = next;
        }
        throw new IllegalArgumentException("not beside the newel: " + dx + ", " + dz);
    }

    private Side sideAt(int evenPosition) {
        return Side.values()[(this.entry.ordinal() + evenPosition / 2) & 3];
    }

    /** How many blocks along the passage a column is, counted from the well's centre; -1 when it is not on it. */
    public int passageIndex(int x, int z) {
        int cornerX = this.cornerX();
        int cornerZ = this.cornerZ();
        if (x == this.wellX && x == cornerX && between(z, this.wellZ, cornerZ)) {
            return Math.abs(z - this.wellZ);
        }
        if (z == this.wellZ && z == cornerZ && between(x, this.wellX, cornerX)) {
            return Math.abs(x - this.wellX);
        }
        int firstLeg = Math.abs(cornerX - this.wellX) + Math.abs(cornerZ - this.wellZ);
        if (x == cornerX && x == this.endX && between(z, cornerZ, this.endZ)) {
            return firstLeg + Math.abs(z - cornerZ);
        }
        if (z == cornerZ && z == this.endZ && between(x, cornerX, this.endX)) {
            return firstLeg + Math.abs(x - cornerX);
        }
        return -1;
    }

    public int passageLength() {
        return Math.abs(this.endX - this.wellX) + Math.abs(this.endZ - this.wellZ);
    }

    private boolean besidePassage(int x, int z) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (this.passageIndex(x + dx, z + dz) >= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A passage torch hangs on the wall to the left or right of the walking line, never across it. */
    private Side passageLightFacing(int x, int z) {
        boolean runsAlongX = this.passageIndex(x + 1, z) >= 0 || this.passageIndex(x - 1, z) >= 0;
        return runsAlongX ? Side.SOUTH : Side.EAST;
    }

    private static boolean between(int value, int from, int to) {
        return value >= Math.min(from, to) && value <= Math.max(from, to);
    }
}
