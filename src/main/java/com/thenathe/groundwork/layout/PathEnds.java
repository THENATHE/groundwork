package com.thenathe.groundwork.layout;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Finds where a village's paths can be reached from outside.
 *
 * <p>Paths lead from door to door and never out of the village, so a path's own end is of no use to a road: it is at a
 * wall. What a road can meet is a stretch of path with nothing of the village between it and the open land.
 */
public final class PathEnds {
    /** Free blocks to either side of the straight line out, room for a road of three and a block of verge. */
    private static final int LANE_SIDE = 2;
    /** A path further inside the village than this can't be called its edge. */
    private static final int DEEPEST = 24;
    /** Of the open stretches on one side of the village, one is kept in this many blocks. */
    private static final int SPACING = 12;
    /** Blocks of path behind an end that are best as high as the end itself. */
    private static final int LEVEL_INSIDE = 2;

    private PathEnds() {
    }

    /** One place, on the path. */
    public record End(int x, int z, Direction out) {
    }

    /** The land the village stands on. */
    public interface Land {
        boolean isDry(int x, int z);

        /** The height of the ground once it is shaped. */
        int top(int x, int z);
    }

    /** The columns covered by paths. */
    public static final class Cells {
        private final LongSet cells = new LongOpenHashSet();

        public void add(int x, int z) {
            this.cells.add(pack(x, z));
        }

        public boolean contains(int x, int z) {
            return this.cells.contains(pack(x, z));
        }

        public boolean isEmpty() {
            return this.cells.isEmpty();
        }

        /** All cells, by x and then z. */
        private long[] sorted() {
            long[] sorted = this.cells.toLongArray();
            Arrays.sort(sorted);
            return sorted;
        }

        /** The cells as strips along z that cover them and nothing else. */
        public List<BoundingBox> strips(int minY, int maxY) {
            List<BoundingBox> strips = new ArrayList<>();
            for (long cell : this.sorted()) {
                int x = x(cell);
                int z = z(cell);
                if (this.contains(x, z - 1)) {
                    continue;
                }
                int last = z;
                while (this.contains(x, last + 1)) {
                    last++;
                }
                strips.add(new BoundingBox(x, minY, z, x, maxY, last));
            }
            return List.copyOf(strips);
        }

        private static long pack(int x, int z) {
            return (long) x << 32 | (z & 0xFFFFFFFFL);
        }

        private static int x(long cell) {
            return (int) (cell >> 32);
        }

        private static int z(long cell) {
            return (int) cell;
        }
    }

    /**
     * Where the paths lie open, the same for the same village whatever order its pieces come in. A place where the path
     * goes on with a step is only given for a village that has no level one.
     */
    public static List<End> of(Cells cells, Collection<BoundingBox> buildings, Land land) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        long[] sorted = cells.sorted();
        for (long cell : sorted) {
            minX = Math.min(minX, Cells.x(cell));
            minZ = Math.min(minZ, Cells.z(cell));
            maxX = Math.max(maxX, Cells.x(cell));
            maxZ = Math.max(maxZ, Cells.z(cell));
        }
        for (BoundingBox building : buildings) {
            minX = Math.min(minX, building.minX());
            minZ = Math.min(minZ, building.minZ());
            maxX = Math.max(maxX, building.maxX());
            maxZ = Math.max(maxZ, building.maxZ());
        }
        BoundingBox village = new BoundingBox(minX, 0, minZ, maxX, 0, maxZ);
        List<End> ends = new ArrayList<>();
        List<End> uneven = new ArrayList<>();
        for (Direction out : Direction.Plane.HORIZONTAL) {
            List<Open> open = new ArrayList<>();
            for (long cell : sorted) {
                int x = Cells.x(cell);
                int z = Cells.z(cell);
                int depth = depth(village, x, z, out);
                // The path has to go on inwards, or it is a stray block at a worn edge.
                boolean goesOn = cells.contains(x - out.getStepX(), z - out.getStepZ());
                if (depth <= DEEPEST && goesOn && isOpen(cells, buildings, land, x, z, out, depth)) {
                    open.add(new Open(new End(x, z, out), depth, out.getAxis() == Direction.Axis.X ? z : x));
                }
            }
            addSpaced(ends, open.stream().filter(place -> goesOnLevel(cells, land, place.end)).toList());
            addSpaced(uneven, open);
        }
        return ends.isEmpty() ? uneven : ends;
    }

    private static boolean goesOnLevel(Cells cells, Land land, End end) {
        for (int inside = 1; inside <= LEVEL_INSIDE; inside++) {
            int x = end.x() - end.out().getStepX() * inside;
            int z = end.z() - end.out().getStepZ() * inside;
            if (cells.contains(x, z) && land.top(x, z) != land.top(end.x(), end.z())) {
                return false;
            }
        }
        return true;
    }

    /** @param along where it is on its side of the village */
    private record Open(End end, int depth, int along) {
    }

    /** Those nearest to the edge first; the others only where none of those is close. */
    private static void addSpaced(List<End> ends, List<Open> open) {
        List<Open> kept = new ArrayList<>();
        for (Open place : open.stream().sorted(Comparator.comparingInt(Open::depth).thenComparingInt(Open::along)).toList()) {
            if (kept.stream().noneMatch(other -> Math.abs(other.along - place.along) < SPACING)) {
                kept.add(place);
                ends.add(place.end);
            }
        }
    }

    /** Blocks from a column to the last one that is still inside the village's box. */
    private static int depth(BoundingBox village, int x, int z, Direction out) {
        return switch (out) {
            case EAST -> village.maxX() - x;
            case WEST -> x - village.minX();
            case SOUTH -> village.maxZ() - z;
            default -> z - village.minZ();
        };
    }

    private static boolean isOpen(Cells cells, Collection<BoundingBox> buildings, Land land, int x, int z, Direction out, int depth) {
        int farX = x + out.getStepX() * (depth + 1);
        int farZ = z + out.getStepZ() * (depth + 1);
        int sideX = Math.abs(out.getStepZ()) * LANE_SIDE;
        int sideZ = Math.abs(out.getStepX()) * LANE_SIDE;
        for (BoundingBox building : buildings) {
            if (building.intersects(Math.min(x, farX) - sideX, Math.min(z, farZ) - sideZ, Math.max(x, farX) + sideX, Math.max(z, farZ) + sideZ)) {
                return false;
            }
        }
        for (int ahead = 1; ahead <= depth; ahead++) {
            for (int side = -LANE_SIDE; side <= LANE_SIDE; side++) {
                int laneX = x + out.getStepX() * ahead + Math.abs(out.getStepZ()) * side;
                int laneZ = z + out.getStepZ() * ahead + Math.abs(out.getStepX()) * side;
                // Right in front the path may be a block wider to one side; further out it would be another path.
                if (cells.contains(laneX, laneZ) && (ahead > 2 || side == 0)) {
                    return false;
                }
            }
        }
        for (int ahead = 0; ahead <= depth + 1; ahead++) {
            if (!land.isDry(x + out.getStepX() * ahead, z + out.getStepZ() * ahead)) {
                return false;
            }
        }
        return true;
    }
}
