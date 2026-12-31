package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.groundwork.terrain.RavinePlug.Below;
import com.thenathe.groundwork.terrain.RavinePlug.Kind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class RavinePlugTest {
    /** The foundations' default reach under a floor. */
    private static final int MAX_DEPTH = 24;

    /** A column written top down, one letter per block under the floor: space for open, # for ground, ~ for water. */
    private static RavinePlug.Column column(String blocks) {
        return depth -> {
            if (depth > blocks.length()) {
                return Below.OPEN;
            }
            return switch (blocks.charAt(depth - 1)) {
                case '#' -> Below.GROUND;
                case '~' -> Below.BARRED;
                default -> Below.OPEN;
            };
        };
    }

    private static Kind kind(String blocks) {
        return RavinePlug.kind(column(blocks), MAX_DEPTH);
    }

    /** A floor one cell deep along x: C carries, a space hangs, anything else is neither. Beyond its ends is nothing. */
    private static RavinePlug.Floor row(String cells) {
        return (x, z) -> {
            if (z != 0 || x < 0 || x >= cells.length()) {
                return Kind.NEITHER;
            }
            return switch (cells.charAt(x)) {
                case 'C' -> Kind.CARRIES;
                case ' ' -> Kind.HANGS;
                default -> Kind.NEITHER;
            };
        };
    }

    @Test
    void whatLiesUnderACell() {
        // Standing on deep ground, and over a gap the foundations pass fills.
        assertEquals(Kind.CARRIES, kind("##########"));
        assertEquals(Kind.CARRIES, kind("     #####"));
        // A ravine: nothing within reach, or ground only below it.
        assertEquals(Kind.HANGS, kind(""));
        assertEquals(Kind.HANGS, kind(" ".repeat(MAX_DEPTH + 1) + "####"));
        assertEquals(Kind.CARRIES, kind(" ".repeat(MAX_DEPTH) + "####"));
        // Water or lava under the floor, however far down: never plugged.
        assertEquals(Kind.NEITHER, kind("~~~~"));
        assertEquals(Kind.NEITHER, kind("        ~~##"));
        // A thin shelf with ground further down is ground; with nothing under it, it could be a plug.
        assertEquals(Kind.CARRIES, kind("##      ###"));
        assertEquals(Kind.HANGS, kind("##"));
        assertEquals(Kind.HANGS, kind(" ##"));
        assertEquals(Kind.CARRIES, kind(" ###"));
        assertEquals(Kind.CARRIES, kind("####"));
    }

    @Test
    void aCellIsClassedTheSameBeforeAndAfterTheFoundationsPass() {
        // A plug of either thickness under a hanging cell is not ground to carry the next plug.
        assertEquals(kind(""), kind("###"));
        assertEquals(kind(""), kind("##"));
        // A gap filled from the ground up was ground to begin with, a thin shelf with nothing under it never is.
        assertEquals(kind("  ########"), kind("##########"));
        assertEquals(kind("  #"), kind("###"));
        assertEquals(kind(" #"), kind("##"));
        // A cave mouth plugged flush, with the cave floor further down.
        assertEquals(kind("        ####"), kind("###     ####"));
        assertEquals(kind("    #"), kind("### #"));
    }

    @Test
    void theLipIsThickBesideTheGroundAndThinsOut() {
        RavinePlug.Floor floor = row("C          ");
        assertEquals(3, RavinePlug.thickness(1, 0, floor));
        assertEquals(3, RavinePlug.thickness(2, 0, floor));
        assertEquals(2, RavinePlug.thickness(3, 0, floor));
        // Further out it would be a slab over the drop: left open.
        assertEquals(0, RavinePlug.thickness(4, 0, floor));
        assertEquals(0, RavinePlug.thickness(9, 0, floor));
    }

    @Test
    void twoLipsCloseAnOpeningSixCellsWideAndNoWider() {
        RavinePlug.Floor six = row("C      C");
        for (int x = 1; x <= 6; x++) {
            assertTrue(RavinePlug.thickness(x, 0, six) >= 2, "cell " + x);
        }
        RavinePlug.Floor eight = row("C        C");
        assertEquals(0, RavinePlug.thickness(4, 0, eight));
        assertEquals(0, RavinePlug.thickness(5, 0, eight));
    }

    @Test
    void aPlugIsTiedToTheGroundThroughPlugsOnly() {
        // Ground two cells away, but the cell between is over water, or is no floor cell: nothing to hold on to.
        assertEquals(0, RavinePlug.thickness(2, 0, row("C~ ")));
        assertEquals(0, RavinePlug.thickness(2, 0, row("C. ")));
        // No ground anywhere near.
        assertEquals(0, RavinePlug.thickness(1, 0, row("   ")));
        // Diagonal ground does not carry: the tie is side to side.
        RavinePlug.Floor corner = (x, z) -> x == 1 && z == 1 ? Kind.CARRIES : x == 0 && z == 0 ? Kind.HANGS : Kind.NEITHER;
        assertEquals(0, RavinePlug.thickness(0, 0, corner));
        // Round a corner it is, as far as the lip reaches.
        RavinePlug.Floor bend = (x, z) -> {
            if (x == 0 && z == 0) {
                return Kind.CARRIES;
            }
            return (z == 0 && x == 1) || (x == 1 && z >= 1 && z <= 3) ? Kind.HANGS : Kind.NEITHER;
        };
        assertEquals(3, RavinePlug.thickness(1, 0, bend));
        assertEquals(3, RavinePlug.thickness(1, 1, bend));
        assertEquals(2, RavinePlug.thickness(1, 2, bend));
        assertEquals(0, RavinePlug.thickness(1, 3, bend));
    }

    @Test
    void theOrderCellsArePluggedInChangesNothing() {
        // A ravine six wide under a floor, read through the blocks. Cells are plugged one at a time, in any order,
        // and each later cell sees the plugs already made, as a chunk sees its neighbour's.
        int width = 8;
        List<Integer> hanging = List.of(1, 2, 3, 4, 5, 6);
        int[] expected = plugAll(width, hanging);
        assertEquals(List.of(0, 3, 3, 2, 2, 3, 3, 0), toList(expected));
        for (int shuffle = 0; shuffle < 20; shuffle++) {
            List<Integer> order = new ArrayList<>(hanging);
            Collections.shuffle(order, new java.util.Random(shuffle));
            assertEquals(toList(expected), toList(plugAll(width, order)), "order " + order);
        }
    }

    /** Plugs the hanging cells of a row in the given order, with solid ground under the first and last cell. */
    private static int[] plugAll(int width, List<Integer> order) {
        int[] plugged = new int[width];
        RavinePlug.Floor floor = (x, z) -> {
            if (z != 0 || x < 0 || x >= width) {
                return Kind.NEITHER;
            }
            boolean ground = x == 0 || x == width - 1;
            return kind(ground ? "#".repeat(MAX_DEPTH + 1) : "#".repeat(plugged[x]));
        };
        for (int x : order) {
            plugged[x] = RavinePlug.thickness(x, 0, floor);
        }
        return plugged;
    }

    private static List<Integer> toList(int[] values) {
        List<Integer> list = new ArrayList<>();
        for (int value : values) {
            list.add(value);
        }
        return list;
    }
}
