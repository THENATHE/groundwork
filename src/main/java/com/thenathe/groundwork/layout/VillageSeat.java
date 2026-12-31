package com.thenathe.groundwork.layout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The rules that keep a village house on its own ground: it never stands over water, its floor never ends far above
 * or below the natural ground under it, and one that fits nowhere along its line goes to the nearest spot where it
 * does.
 */
final class VillageSeat {
    /** Whether a column's natural surface is water. */
    @FunctionalInterface
    interface Water {
        boolean at(int x, int z);
    }

    /** How well a group fits a spot: well, over a drop or across a cliff (usable, at a cost), or not at all. */
    enum Fit { GOOD, STEEP, WET }

    /**
     * How much of the difference between two floors the ground between them cannot take as a slope of one block
     * up per block across: the step left standing. The block of level ground at a wall is no part of the slope, and
     * neighbours wall to wall may still differ by one.
     */
    static double stepLeft(double difference, double gap) {
        return Math.max(0.0, Math.abs(difference) - Math.max(1.0, gap - 1.0));
    }

    /** How a group would fit if it were moved this far from where it was generated. */
    @FunctionalInterface
    interface Spots {
        Fit at(int dx, int dz);
    }

    /** How much of a village's land buildings would stand over water with the whole village moved this far. */
    @FunctionalInterface
    interface WetArea {
        double movedBy(int dx, int dz);
    }

    /** How far a group is moved from where it was generated. */
    record Offset(int dx, int dz) {
    }

    /** The heights a floor may take. */
    record Range(double low, double high) {
        double clamp(double floor) {
            return Math.clamp(floor, this.low, this.high);
        }
    }

    /** The four neighbours of a grid point that land is followed to. */
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private VillageSeat() {
    }

    /**
     * True when any column under a building's ground floor, or within {@code margin} blocks of it, is water.
     *
     * @param groundFloor the ground floor as rectangles, each {minX, minZ, maxX, maxZ}
     * @param dx          how far the building is moved along x from where the rectangles are
     * @param dz          the same along z
     */
    static boolean overWater(List<int[]> groundFloor, int dx, int dz, int margin, Water water) {
        for (int[] rectangle : groundFloor) {
            for (int x = rectangle[0] + dx - margin; x <= rectangle[2] + dx + margin; x++) {
                for (int z = rectangle[1] + dz - margin; z <= rectangle[3] + dz + margin; z++) {
                    if (water.at(x, z)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The area of the dry land a village's centre stands on, as far as the village can use it: the grid points of
     * every {@code step} blocks that are dry and joined to the centre through dry neighbours to the north, south,
     * east or west, none of them outside {@code reach}, each counted as {@code step} by {@code step} blocks. The
     * count stops once it has reached {@code enough}, so on a mainland only that much land is ever read. 0 when
     * the centre has no dry grid point under it.
     *
     * @param centre the box of the centre group, {minX, minZ, maxX, maxZ}; the land is followed from the grid
     *               points under it and up to {@code step} blocks beside it
     * @param reach  the rectangle the village's buildings may stand in, in the same form
     */
    static int landInReach(int[] centre, int[] reach, int step, int enough, Water water) {
        int firstX = Math.ceilDiv(reach[0], step);
        int firstZ = Math.ceilDiv(reach[1], step);
        int columns = Math.floorDiv(reach[2], step) - firstX + 1;
        int rows = Math.floorDiv(reach[3], step) - firstZ + 1;
        if (columns <= 0 || rows <= 0) {
            return 0;
        }
        boolean[] seen = new boolean[columns * rows];
        ArrayDeque<int[]> dry = new ArrayDeque<>();
        int centreFirstColumn = Math.max(0, Math.ceilDiv(centre[0] - step, step) - firstX);
        int centreLastColumn = Math.min(columns - 1, Math.floorDiv(centre[2] + step, step) - firstX);
        int centreFirstRow = Math.max(0, Math.ceilDiv(centre[1] - step, step) - firstZ);
        int centreLastRow = Math.min(rows - 1, Math.floorDiv(centre[3] + step, step) - firstZ);
        for (int column = centreFirstColumn; column <= centreLastColumn; column++) {
            for (int row = centreFirstRow; row <= centreLastRow; row++) {
                seen[column * rows + row] = true;
                if (!water.at((column + firstX) * step, (row + firstZ) * step)) {
                    dry.add(new int[]{column, row});
                }
            }
        }
        int land = 0;
        while (!dry.isEmpty() && land < enough) {
            int[] point = dry.remove();
            land += step * step;
            for (int[] side : SIDES) {
                int column = point[0] + side[0];
                int row = point[1] + side[1];
                if (column < 0 || row < 0 || column >= columns || row >= rows || seen[column * rows + row]) {
                    continue;
                }
                seen[column * rows + row] = true;
                if (!water.at((column + firstX) * step, (row + firstZ) * step)) {
                    dry.add(new int[]{column, row});
                }
            }
        }
        return land;
    }

    /**
     * Where a floor may end while neighbours are evened out: anywhere between the house's own ground and the
     * village's hill and {@code spread} blocks beyond, but never more than {@code maxLift} from its own ground.
     * A pair of neighbours that cannot meet within that keeps a step between them.
     */
    static Range floorRange(int naturalFloor, double hill, int spread, int maxLift) {
        double low = Math.max(Math.min(naturalFloor, hill) - spread, naturalFloor - maxLift);
        double high = Math.min(Math.max(naturalFloor, hill) + spread, naturalFloor + maxLift);
        return new Range(low, high);
    }

    /**
     * The nearest spot where a group fits, among the offsets up to {@code reach} blocks away on a grid of
     * {@code step} blocks. Of two spots equally near, the one closer to the village centre wins, so the village
     * stays together. A spot over a drop is only taken when no good one is within reach, however far off the good
     * one is. Null when the group fits nowhere. The order the spots are tried in depends on nothing but the
     * arguments, so the same village gets the same answer on every thread.
     *
     * @param fromCentreX how far the group's middle lies from the village centre along x where it was generated
     * @param fromCentreZ the same along z
     */
    static @Nullable Offset nearestSpot(int reach, int step, double fromCentreX, double fromCentreZ, Spots spots) {
        List<Offset> offsets = new ArrayList<>();
        for (int dx = -reach; dx <= reach; dx += step) {
            for (int dz = -reach; dz <= reach; dz += step) {
                if ((dx != 0 || dz != 0) && dx * dx + dz * dz <= reach * reach) {
                    offsets.add(new Offset(dx, dz));
                }
            }
        }
        offsets.sort(Comparator.comparingInt((Offset offset) -> offset.dx() * offset.dx() + offset.dz() * offset.dz())
                .thenComparingDouble(offset -> Math.hypot(fromCentreX + offset.dx(), fromCentreZ + offset.dz())));
        Offset steep = null;
        for (Offset offset : offsets) {
            Fit fit = spots.at(offset.dx(), offset.dz());
            if (fit == Fit.GOOD) {
                return offset;
            }
            if (fit == Fit.STEEP && steep == null) {
                steep = offset;
            }
        }
        return steep;
    }

    /**
     * How far to move a whole village whose centre was generated in the water: the nearest move, among those up to
     * {@code reach} blocks away on a grid of {@code step} blocks, that leaves no more than {@code enough} of it over
     * water, or else the one that leaves the least there. Null when no move is better than staying. An infinite
     * wet area marks a move that will not do at all, as when the centre itself would still be wet.
     */
    static @Nullable Offset wayAshore(int reach, int step, double enough, WetArea wetArea) {
        List<Offset> moves = new ArrayList<>();
        for (int dx = -reach; dx <= reach; dx += step) {
            for (int dz = -reach; dz <= reach; dz += step) {
                if ((dx != 0 || dz != 0) && dx * dx + dz * dz <= reach * reach) {
                    moves.add(new Offset(dx, dz));
                }
            }
        }
        moves.sort(Comparator.comparingInt((Offset move) -> move.dx() * move.dx() + move.dz() * move.dz())
                .thenComparingInt(Offset::dx).thenComparingInt(Offset::dz));
        Offset best = null;
        double leastWet = wetArea.movedBy(0, 0);
        for (Offset move : moves) {
            double wet = wetArea.movedBy(move.dx(), move.dz());
            if (wet < leastWet) {
                best = move;
                leastWet = wet;
                if (wet <= enough) {
                    break;
                }
            }
        }
        return best;
    }
}
