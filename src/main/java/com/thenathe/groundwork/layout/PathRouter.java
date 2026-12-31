package com.thenathe.groundwork.layout;

import java.util.Arrays;
import java.util.PriorityQueue;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Finds village paths on a flat grid of columns.
 *
 * <p>Every route runs from a door to the nearest point of the paths laid so far, so the paths grow into a branching
 * network like a real village's: walking along an existing path is cheap, so routes merge into shared trunks instead
 * of running side by side. Buildings are walls; the ring of columns right next to a building is allowed but costly,
 * so paths keep a little distance from walls without getting stuck between close buildings.
 */
final class PathRouter {
    private static final byte OPEN = 0;
    private static final byte BESIDE_BUILDING = 1;
    private static final byte BUILDING = 2;
    private static final float DIAGONAL = 1.4142135F;
    private static final float BESIDE_BUILDING_COST = 3.0F;
    /** Walking an existing path costs this fraction of new ground, which is what makes routes share trunks. */
    private static final float SHARED_FACTOR = 0.35F;
    private static final int[] STEP_X = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] STEP_Z = {0, 0, 1, -1, 1, -1, 1, -1};

    private final int minX;
    private final int minZ;
    private final int width;
    private final int depth;
    private final byte[] terrain;
    private final short[] usage;
    private final float[] cost;
    private final int[] previous;
    private final boolean[] closed;

    PathRouter(int minX, int minZ, int maxX, int maxZ) {
        this.minX = minX;
        this.minZ = minZ;
        this.width = maxX - minX + 1;
        this.depth = maxZ - minZ + 1;
        int size = this.width * this.depth;
        this.terrain = new byte[size];
        this.usage = new short[size];
        this.cost = new float[size];
        this.previous = new int[size];
        this.closed = new boolean[size];
    }

    static long area(int minX, int minZ, int maxX, int maxZ) {
        return (long) (maxX - minX + 1) * (maxZ - minZ + 1);
    }

    void addBuilding(BoundingBox box) {
        for (int x = box.minX() - 1; x <= box.maxX() + 1; x++) {
            for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z++) {
                int index = this.index(x, z);
                if (index < 0) {
                    continue;
                }
                boolean inside = x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ();
                if (inside) {
                    this.terrain[index] = BUILDING;
                } else if (this.terrain[index] == OPEN) {
                    this.terrain[index] = BESIDE_BUILDING;
                }
            }
        }
    }

    /** Makes a door's column walkable even though it sits right against its building. */
    void openDoor(int x, int z) {
        int index = this.index(x, z);
        if (index >= 0 && this.terrain[index] != BUILDING) {
            this.terrain[index] = OPEN;
        }
    }

    boolean isBuilding(int x, int z) {
        int index = this.index(x, z);
        return index < 0 || this.terrain[index] == BUILDING;
    }

    void markUsed(int x, int z) {
        int index = this.index(x, z);
        if (index >= 0 && this.terrain[index] != BUILDING) {
            this.usage[index]++;
        }
    }

    int usage(int x, int z) {
        int index = this.index(x, z);
        return index < 0 ? 0 : this.usage[index];
    }

    /**
     * Routes from a door towards a target, stopping as soon as the route reaches an existing path. Returns the route
     * as x, z pairs from the door onwards, or an empty array when the door is walled in.
     */
    int[] route(int fromX, int fromZ, int targetX, int targetZ) {
        int start = this.index(fromX, fromZ);
        if (start < 0 || this.terrain[start] == BUILDING) {
            return new int[0];
        }
        Arrays.fill(this.cost, Float.POSITIVE_INFINITY);
        Arrays.fill(this.previous, -1);
        Arrays.fill(this.closed, false);
        int targetLocalX = targetX - this.minX;
        int targetLocalZ = targetZ - this.minZ;
        PriorityQueue<Long> open = new PriorityQueue<>();
        this.cost[start] = 0.0F;
        open.add(entry(estimate(fromX - this.minX, fromZ - this.minZ, targetLocalX, targetLocalZ), start));
        int goal = -1;
        int targetIndex = this.index(targetX, targetZ);
        while (!open.isEmpty()) {
            int current = (int) (long) open.poll();
            if (this.closed[current]) {
                continue;
            }
            this.closed[current] = true;
            int x = current % this.width;
            int z = current / this.width;
            float reached = this.cost[current];
            if (current == targetIndex || (current != start && this.usage[current] > 0)) {
                goal = current;
                break;
            }
            for (int step = 0; step < STEP_X.length; step++) {
                int nextX = x + STEP_X[step];
                int nextZ = z + STEP_Z[step];
                if (nextX < 0 || nextZ < 0 || nextX >= this.width || nextZ >= this.depth) {
                    continue;
                }
                int neighbour = nextX + nextZ * this.width;
                if (this.closed[neighbour] || this.terrain[neighbour] == BUILDING) {
                    continue;
                }
                boolean diagonal = step >= 4;
                if (diagonal && (this.terrain[x + nextZ * this.width] == BUILDING || this.terrain[nextX + z * this.width] == BUILDING)) {
                    continue;
                }
                float stepCost = diagonal ? DIAGONAL : 1.0F;
                if (this.terrain[neighbour] == BESIDE_BUILDING) {
                    stepCost += BESIDE_BUILDING_COST;
                }
                if (this.usage[neighbour] > 0) {
                    stepCost *= SHARED_FACTOR;
                }
                float total = reached + stepCost;
                if (total < this.cost[neighbour]) {
                    this.cost[neighbour] = total;
                    this.previous[neighbour] = current;
                    open.add(entry(total + estimate(nextX, nextZ, targetLocalX, targetLocalZ), neighbour));
                }
            }
        }
        if (goal < 0) {
            return new int[0];
        }
        int length = 0;
        for (int cell = goal; cell >= 0; cell = this.previous[cell]) {
            length++;
        }
        int[] cells = new int[length * 2];
        int position = cells.length;
        for (int cell = goal; cell >= 0; cell = this.previous[cell]) {
            cells[--position] = cell / this.width + this.minZ;
            cells[--position] = cell % this.width + this.minX;
        }
        return cells;
    }

    /** Octile distance, scaled down so that routes along existing paths are still found. */
    private static float estimate(int localX, int localZ, int targetLocalX, int targetLocalZ) {
        int dx = Math.abs(localX - targetLocalX);
        int dz = Math.abs(localZ - targetLocalZ);
        float octile = Math.max(dx, dz) + (DIAGONAL - 1.0F) * Math.min(dx, dz);
        return octile * 0.5F;
    }

    private static long entry(float priority, int index) {
        return (long) Float.floatToIntBits(priority) << 32 | (index & 0xFFFFFFFFL);
    }

    private int index(int x, int z) {
        int localX = x - this.minX;
        int localZ = z - this.minZ;
        if (localX < 0 || localZ < 0 || localX >= this.width || localZ >= this.depth) {
            return -1;
        }
        return localX + localZ * this.width;
    }
}
