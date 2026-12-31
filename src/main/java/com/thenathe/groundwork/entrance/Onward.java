package com.thenathe.groundwork.entrance;

import com.thenathe.groundwork.terrain.Box;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Where a passage carries on once it has reached the first piece of a structure whose first room the game may have
 * left out: straight through that piece's box to the mouths of the pieces beside it.
 *
 * <p>A mineshaft's room is not built where its box touches water or lava, and nothing but the blocks can tell. So
 * the way on is planned for every such structure from the piece boxes alone. Where the room stands, the way on runs
 * through its open air and changes nothing.
 */
public final class Onward {
    /** The most ways on one entrance gets. */
    public static final int MOST_WAYS = 3;
    /** A piece counts as beside the first when no more than this many columns lie between them. */
    private static final int LARGEST_GAP = 1;
    /** A mouth on the side the passage arrives at must lie this far to the side of it, or the way would double back on itself. */
    private static final int NEAR_SIDE_CLEARANCE = 3;

    private Onward() {
    }

    /**
     * One way on.
     *
     * @param columns the columns walked, x and z in turn, from the passage's end to the mouth
     * @param leaving the side of the first piece the way leaves through
     * @param piece   the piece it leads to
     */
    public record Way(int[] columns, Side leaving, Box piece) {
        public int length() {
            return this.columns.length / 2;
        }

        public int mouthX() {
            return this.columns[this.columns.length - 2];
        }

        public int mouthZ() {
            return this.columns[this.columns.length - 1];
        }
    }

    private record Mouth(Side side, int x, int z, Box piece, int levelsOff) {
    }

    /**
     * The ways on from a passage's end, at most {@link #MOST_WAYS}, the ones nearest the passage's level first and
     * no two through the same side. Empty when no piece lies beside the first.
     */
    public static List<Way> plan(Box first, List<Box> pieces, int endX, int endZ, Side arrival, int walkY) {
        Map<Side, Mouth> bestPerSide = new EnumMap<>(Side.class);
        Comparator<Mouth> order = Comparator.comparingInt(Mouth::levelsOff).thenComparingInt(Mouth::x).thenComparingInt(Mouth::z)
                .thenComparingInt(mouth -> mouth.piece().minY());
        for (Box piece : pieces) {
            Mouth mouth = piece.equals(first) ? null : mouthOf(first, piece, walkY);
            if (mouth == null) {
                continue;
            }
            if (mouth.side() == arrival && Math.abs(arrival.alongX() ? mouth.z() - endZ : mouth.x() - endX) < NEAR_SIDE_CLEARANCE) {
                continue;
            }
            Mouth known = bestPerSide.get(mouth.side());
            if (known == null || order.compare(mouth, known) < 0) {
                bestPerSide.put(mouth.side(), mouth);
            }
        }
        List<Mouth> mouths = new ArrayList<>(bestPerSide.values());
        mouths.sort(order);
        List<Way> ways = new ArrayList<>();
        for (Mouth mouth : mouths.subList(0, Math.min(MOST_WAYS, mouths.size()))) {
            ways.add(new Way(columnsTo(first, mouth, endX, endZ, arrival), mouth.side(), mouth.piece()));
        }
        return ways;
    }

    /** Where a piece beside the first one begins: its first column outside the first piece, in the middle of what the two share. */
    private static Mouth mouthOf(Box first, Box piece, int walkY) {
        if (piece.maxY() < first.minY() || piece.minY() > first.maxY()) {
            return null;
        }
        int sharedMinX = Math.max(first.minX(), piece.minX());
        int sharedMaxX = Math.min(first.maxX(), piece.maxX());
        int sharedMinZ = Math.max(first.minZ(), piece.minZ());
        int sharedMaxZ = Math.min(first.maxZ(), piece.maxZ());
        int levelsOff = Math.abs(piece.minY() - walkY);
        if (sharedMinZ <= sharedMaxZ) {
            int z = (sharedMinZ + sharedMaxZ) >> 1;
            if (piece.maxX() > first.maxX() && piece.minX() <= first.maxX() + 1 + LARGEST_GAP && piece.minX() > first.minX()) {
                return new Mouth(Side.EAST, Math.max(piece.minX(), first.maxX() + 1), z, piece, levelsOff);
            }
            if (piece.minX() < first.minX() && piece.maxX() >= first.minX() - 1 - LARGEST_GAP && piece.maxX() < first.maxX()) {
                return new Mouth(Side.WEST, Math.min(piece.maxX(), first.minX() - 1), z, piece, levelsOff);
            }
        }
        if (sharedMinX <= sharedMaxX) {
            int x = (sharedMinX + sharedMaxX) >> 1;
            if (piece.maxZ() > first.maxZ() && piece.minZ() <= first.maxZ() + 1 + LARGEST_GAP && piece.minZ() > first.minZ()) {
                return new Mouth(Side.SOUTH, x, Math.max(piece.minZ(), first.maxZ() + 1), piece, levelsOff);
            }
            if (piece.minZ() < first.minZ() && piece.maxZ() >= first.minZ() - 1 - LARGEST_GAP && piece.maxZ() < first.maxZ()) {
                return new Mouth(Side.NORTH, x, Math.min(piece.maxZ(), first.minZ() - 1), piece, levelsOff);
            }
        }
        return null;
    }

    /**
     * The walk from the passage's end to a mouth, in straight stretches. To a mouth on a side wall it runs in until
     * it is level with the mouth and turns once. To one on the far wall it runs to the middle, steps aside and goes
     * on; to one on the near wall it steps just inside first.
     */
    private static int[] columnsTo(Box first, Mouth mouth, int endX, int endZ, Side arrival) {
        Side inwards = arrival.opposite();
        List<int[]> corners = new ArrayList<>();
        corners.add(new int[] {endX, endZ});
        if (mouth.side().alongX() != arrival.alongX()) {
            corners.add(inwards.alongX() ? new int[] {mouth.x(), endZ} : new int[] {endX, mouth.z()});
        } else {
            int middleX = (first.minX() + first.maxX()) >> 1;
            int middleZ = (first.minZ() + first.maxZ()) >> 1;
            int[] turn;
            if (mouth.side() == arrival) {
                turn = new int[] {inwards.alongX() ? insideEdge(first, arrival) : endX, inwards.alongX() ? endZ : insideEdge(first, arrival)};
            } else {
                turn = new int[] {inwards.alongX() ? middleX : endX, inwards.alongX() ? endZ : middleZ};
            }
            corners.add(turn);
            corners.add(inwards.alongX() ? new int[] {turn[0], mouth.z()} : new int[] {mouth.x(), turn[1]});
        }
        corners.add(new int[] {mouth.x(), mouth.z()});

        List<int[]> walked = new ArrayList<>();
        walked.add(corners.getFirst());
        for (int[] corner : corners.subList(1, corners.size())) {
            int[] at = walked.getLast();
            int x = at[0];
            int z = at[1];
            while (x != corner[0] || z != corner[1]) {
                if (x != corner[0]) {
                    x += Integer.signum(corner[0] - x);
                } else {
                    z += Integer.signum(corner[1] - z);
                }
                walked.add(new int[] {x, z});
            }
        }
        int[] columns = new int[walked.size() * 2];
        for (int i = 0; i < walked.size(); i++) {
            columns[2 * i] = walked.get(i)[0];
            columns[2 * i + 1] = walked.get(i)[1];
        }
        return columns;
    }

    /** The second column of the first piece counted inwards from a side. */
    private static int insideEdge(Box first, Side side) {
        return switch (side) {
            case EAST -> first.maxX() - 1;
            case WEST -> first.minX() + 1;
            case SOUTH -> first.maxZ() - 1;
            case NORTH -> first.minZ() + 1;
        };
    }
}
