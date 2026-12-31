package com.thenathe.groundwork.terrain;

/** A rectangle of columns, both corners included. */
public record Rect(int minX, int minZ, int maxX, int maxZ) {
    public boolean contains(int x, int z) {
        return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
    }

    /** Squared distance from a column to the nearest column of the rectangle; 0 inside it. */
    public int distanceSquared(int x, int z) {
        int dx = Math.max(0, Math.max(this.minX - x, x - this.maxX));
        int dz = Math.max(0, Math.max(this.minZ - z, z - this.maxZ));
        return dx * dx + dz * dz;
    }

    public Rect grown(int by) {
        return new Rect(this.minX - by, this.minZ - by, this.maxX + by, this.maxZ + by);
    }

    public Rect around(Rect other) {
        return new Rect(Math.min(this.minX, other.minX), Math.min(this.minZ, other.minZ), Math.max(this.maxX, other.maxX), Math.max(this.maxZ, other.maxZ));
    }

    public boolean intersects(Rect other) {
        return this.minX <= other.maxX && other.minX <= this.maxX && this.minZ <= other.maxZ && other.minZ <= this.maxZ;
    }

    public int shorterSide() {
        return Math.min(this.maxX - this.minX, this.maxZ - this.minZ) + 1;
    }

    public long columns() {
        return (long) (this.maxX - this.minX + 1) * (this.maxZ - this.minZ + 1);
    }

    /** The rectangle around several, or null for none. */
    public static Rect around(Iterable<Rect> rectangles) {
        Rect all = null;
        for (Rect rectangle : rectangles) {
            all = all == null ? rectangle : all.around(rectangle);
        }
        return all;
    }
}
