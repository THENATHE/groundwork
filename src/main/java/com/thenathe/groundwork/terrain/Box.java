package com.thenathe.groundwork.terrain;

/** A piece's bounding box, all corners included. */
public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    /** True when the column lies inside the box seen from above. */
    public boolean covers(int x, int z) {
        return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
    }

    public Rect area() {
        return new Rect(this.minX, this.minZ, this.maxX, this.maxZ);
    }

    public Box moved(int dx, int dy, int dz) {
        return new Box(this.minX + dx, this.minY + dy, this.minZ + dz, this.maxX + dx, this.maxY + dy, this.maxZ + dz);
    }
}
