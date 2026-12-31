package com.thenathe.groundwork.entrance;

/** The four horizontal sides, in clockwise order seen from above. */
public enum Side {
    NORTH(0, -1),
    EAST(1, 0),
    SOUTH(0, 1),
    WEST(-1, 0);

    private final int dx;
    private final int dz;

    Side(int dx, int dz) {
        this.dx = dx;
        this.dz = dz;
    }

    public int dx() {
        return this.dx;
    }

    public int dz() {
        return this.dz;
    }

    public Side clockwise() {
        return values()[(this.ordinal() + 1) & 3];
    }

    public Side opposite() {
        return values()[(this.ordinal() + 2) & 3];
    }

    public Side counterClockwise() {
        return values()[(this.ordinal() + 3) & 3];
    }

    public boolean alongX() {
        return this.dx != 0;
    }
}
