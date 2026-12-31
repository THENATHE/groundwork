package com.thenathe.groundwork.terrain;

import java.util.ArrayList;
import java.util.List;

/**
 * One building, or several of one structure that touch and share a level. A site has one ground floor, one margin
 * and one fade, and acts as a single building wherever distances and fades are measured.
 */
public final class Site {
    static final int WIDEST_MARGIN = 3;

    private final StructureShape structure;
    private final List<Building> members;
    private final List<Rect> floor = new ArrayList<>();
    private final Rect floorBounds;
    private final int level;
    private final int marginWidth;
    private double edgeDifference;
    private double fadeLength;
    private Rect reach;
    private int waterline = ColumnShape.NOTHING;
    private double bankGrade;
    private int bankRim;

    Site(StructureShape structure, List<Building> members) {
        this.structure = structure;
        this.members = List.copyOf(members);
        for (Building member : members) {
            this.floor.addAll(member.piece().groundFloor());
        }
        this.floorBounds = Rect.around(this.floor);
        this.level = members.getFirst().level();
        this.marginWidth = marginWidth(this.floorBounds.shorterSide());
        this.reach = this.floorBounds;
    }

    /** The margin in proportion to the building: a doorstep around a hut, a terrace around a hall. */
    public static int marginWidth(int shorterSide) {
        return Math.clamp((int) Math.floor(shorterSide / 6.0 + 0.5), 1, WIDEST_MARGIN);
    }

    public StructureShape structure() {
        return this.structure;
    }

    public List<Building> members() {
        return this.members;
    }

    public Rect floorBounds() {
        return this.floorBounds;
    }

    public int level() {
        return this.level;
    }

    public int marginWidth() {
        return this.marginWidth;
    }

    /** How far the natural ground just outside the margin lies from the level. */
    public double edgeDifference() {
        return this.edgeDifference;
    }

    /** How far the blend zone reaches past the margin. */
    public double fadeLength() {
        return this.fadeLength;
    }

    /** The most the blend may move a column: enough to hide the step at the building's edge, never to fill a ravine further off. */
    public double amplitudeLimit() {
        return Math.max(3.0, this.edgeDifference + 2.0);
    }

    void measured(double edgeDifference, double fadeLength) {
        this.edgeDifference = edgeDifference;
        this.fadeLength = fadeLength;
        this.reach = this.floorBounds.grown(this.marginWidth + (int) Math.ceil(fadeLength) + 1);
    }

    /**
     * Marks a site on a shore: its made ground falls away to water whose surface lies at {@code waterline}, along
     * a bank of the given grade. The bank starts {@code rim} blocks out from the edge of the pad; up to there the
     * ground stays at the site's level.
     */
    void banked(int waterline, double grade, int rim) {
        this.waterline = waterline;
        this.bankGrade = grade;
        this.bankRim = rim;
        this.reach = this.reach.around(this.floorBounds.grown(StructureShape.BANK_REACH + 3));
    }

    /** True when the site's ground runs down to nearby water as a bank instead of ending in a face. */
    public boolean banked() {
        return this.waterline != ColumnShape.NOTHING;
    }

    /** The surface of the water the bank runs down to. */
    public int waterline() {
        return this.waterline;
    }

    /** Blocks the bank falls for every block away from the pad. */
    public double bankGrade() {
        return this.bankGrade;
    }

    /** How far beyond the pad the ground stays level before the bank begins to fall. */
    public int bankRim() {
        return this.bankRim;
    }

    /** Every column the site can have a say in. */
    public Rect reach() {
        return this.reach;
    }

    /** Straight-line distance from a column to the nearest ground-floor column; 0 on the ground floor. */
    public double distance(int x, int z) {
        int nearest = Integer.MAX_VALUE;
        for (Rect rectangle : this.floor) {
            nearest = Math.min(nearest, rectangle.distanceSquared(x, z));
        }
        return Math.sqrt(nearest);
    }

    /** Straight-line distance from a column to the nearest building's box seen from above; 0 under one. */
    public double boxDistance(int x, int z) {
        int nearest = Integer.MAX_VALUE;
        for (Building member : this.members) {
            nearest = Math.min(nearest, member.box().area().distanceSquared(x, z));
        }
        return Math.sqrt(nearest);
    }

    /** The ground-floor column nearest to a column, as {x, z}. */
    public int[] nearestFloorColumn(int x, int z) {
        Rect nearest = this.floor.getFirst();
        for (Rect rectangle : this.floor) {
            if (rectangle.distanceSquared(x, z) < nearest.distanceSquared(x, z)) {
                nearest = rectangle;
            }
        }
        return new int[]{Math.clamp(x, nearest.minX(), nearest.maxX()), Math.clamp(z, nearest.minZ(), nearest.maxZ())};
    }

    /**
     * The ground-floor column nearest to a column, moved up to {@code behind} columns in towards the middle of its
     * part of the floor, as {x, z}.
     */
    public int[] floorColumnBehind(int x, int z, int behind) {
        Rect nearest = this.floor.getFirst();
        for (Rect rectangle : this.floor) {
            if (rectangle.distanceSquared(x, z) < nearest.distanceSquared(x, z)) {
                nearest = rectangle;
            }
        }
        int middleX = (nearest.minX() + nearest.maxX()) >> 1;
        int middleZ = (nearest.minZ() + nearest.maxZ()) >> 1;
        int edgeX = Math.clamp(x, nearest.minX(), nearest.maxX());
        int edgeZ = Math.clamp(z, nearest.minZ(), nearest.maxZ());
        return new int[]{edgeX + Math.clamp(middleX - edgeX, -behind, behind), edgeZ + Math.clamp(middleZ - edgeZ, -behind, behind)};
    }

    /** How far a column lies beyond pad and margin; 0 inside them. */
    public double excess(int x, int z) {
        return Math.max(0.0, this.distance(x, z) - this.marginWidth - 0.5);
    }

    Building first() {
        return this.members.getFirst();
    }
}
