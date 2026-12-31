package com.thenathe.groundwork.structure;

import com.thenathe.groundwork.terrain.Rect;
import java.util.List;

/**
 * Tells a settlement from one building that happens to be made of many pieces.
 *
 * <p>A castle, a mansion or a dungeon is assembled piece against piece: every room shares a wall with the next, so
 * seen from above each piece's box touches another's. In a settlement the buildings hang on streets and yards, and
 * most of them have open ground on every side. So each building is asked one thing, whether any other building
 * touches it, and the structure is a settlement when enough of its buildings stand free.
 *
 * <p>Both numbers come from the game's own structures as {@code /gwqa starts} wrote them out for 257 starts; the
 * table is in {@code docs/CLEANROOM-2026-12.md}.
 */
public final class Settlement {
    /**
     * A settlement has at least this many free-standing buildings. The smallest of 100 villages had three (of
     * five); the most any other structure had was two, the ships moored off the largest end cities.
     */
    static final int FEWEST_STANDING_FREE = 3;
    /**
     * And at least one building in this many stands free. In the villages it was never fewer than 29 in a hundred
     * (a desert village, whose houses often share walls); in everything else never more than 8 in a hundred.
     * One in five lies between the two with room on both sides.
     */
    static final int ONE_IN = 5;

    private Settlement() {
    }

    /** @param footprints the box of every building of a structure, seen from above */
    public static boolean isOne(List<Rect> footprints) {
        int standingFree = countStandingFree(footprints);
        return standingFree >= FEWEST_STANDING_FREE && standingFree * ONE_IN >= footprints.size();
    }

    /** How many of the buildings no other building touches. */
    public static int countStandingFree(List<Rect> footprints) {
        int standingFree = 0;
        for (int index = 0; index < footprints.size(); index++) {
            if (!touchesAnother(footprints, index)) {
                standingFree++;
            }
        }
        return standingFree;
    }

    private static boolean touchesAnother(List<Rect> footprints, int index) {
        // Grown by one column, a box reaches exactly the columns right beside it: whatever it meets then shares a
        // wall or a corner with it, or lies over or under it.
        Rect reach = footprints.get(index).grown(1);
        for (int other = 0; other < footprints.size(); other++) {
            if (other != index && reach.intersects(footprints.get(other))) {
                return true;
            }
        }
        return false;
    }
}
