package com.thenathe.groundwork.terrain;

import com.thenathe.groundwork.config.GroundworkSettings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Everything the shaping works out once per structure: which pieces are buildings, which are kept as they are, how
 * the buildings form sites, and each site's margin, edge difference and fade.
 *
 * <p>It is a pure function of the stored pieces, their templates, the settings and the natural columns, so every
 * chunk and every thread that works it out gets the same result.
 */
public final class StructureShape {
    /** Squared distance of the skirt: the ring of eight neighbours around a ground-floor column. */
    public static final int SKIRT_SQUARED = 2;
    /** A rigid piece with a smaller box is a lamp, a marker or a bell: it stands on whatever surface results. */
    private static final int SMALL_PART_COLUMNS = 16;
    /** The edge difference is read in a ring this wide, just outside the margin. */
    private static final double RING_WIDTH = 1.5;
    private static final double EDGE_PERCENTILE = 0.9;
    private static final int MIN_RING_COLUMNS = 4;
    /** Blocks of fade for every block of edge difference; the steepest point of the slope is then about 0.63. */
    private static final double FADE_PER_BLOCK = 2.5;
    /**
     * How far from a pad a bank may run before it has to reach the water. A floor higher above the water than this
     * gets a steeper bank, so the lake never loses more than this many columns beside a building.
     */
    public static final int BANK_REACH = 8;
    /** A building at least this far above the water beside it gets a bank; a single block of step is no face. */
    private static final int BANK_FROM = 2;
    /** The gentlest bank: one block down for every block out, which can be walked. */
    private static final double BANK_GRADE = 1.0;
    /**
     * A building higher than this over the water stands on a cliff, not a shore. A bank from there would fall more
     * than three blocks per block, a wall of scree, so it keeps the base under its own floor that the user chose
     * for cliffs.
     */
    private static final int BANK_HIGHEST = 3 * BANK_REACH;
    /** The game lets a chunk refer to structures that start within this many chunks of it. */
    private static final int REFERENCE_CHUNKS = 8;

    /**
     * What a structure brings to the shaping besides its pieces.
     *
     * @param key         the same for every chunk and different between structures, to order them
     * @param keepsWater  a structure that belongs in the water as a whole, such as a swamp hut: its buildings are
     *                    shaped on dry ground like any other, and get no footing and no shore join
     * @param slopeRadius the structure's own radius from the config, used for every fade; null for the settings' radii
     * @param startMinX   the west edge of the structure's start chunk
     * @param startMinZ   the north edge of the structure's start chunk
     */
    public record Traits(long key, boolean village, boolean keepsWater, boolean cutHills, @Nullable Integer slopeRadius, double slopeCurve,
                         int startMinX, int startMinZ) {
    }

    /** The lowest and highest block of the dimension and its sea level. */
    public record World(int minY, int maxY, int seaLevel) {
    }

    private final Traits traits;
    private final GroundworkSettings.Terrain settings;
    private final List<Building> buildings = new ArrayList<>();
    private final List<Box> keptBoxes = new ArrayList<>();
    private final List<Site> sites = new ArrayList<>();
    private @Nullable Rect reach;

    private StructureShape(Traits traits, GroundworkSettings.Terrain settings) {
        this.traits = traits;
        this.settings = settings;
    }

    public static StructureShape of(Traits traits, List<PieceShape> pieces, GroundworkSettings.Terrain settings, NaturalGround ground, World world) {
        StructureShape shape = new StructureShape(traits, settings);
        shape.sortPieces(pieces, ground, world);
        shape.formSites();
        for (Site site : shape.sites) {
            shape.measure(site, ground);
        }
        shape.joinToShore(pieces, ground);
        shape.reach = shape.reachOfEverything();
        return shape;
    }

    /**
     * The furthest any structure can change a column, measured from the ground floor of one of its buildings: margin
     * and longest fade, or a shore join. Structure references are widened by this much.
     *
     * @param ownRadius a structure's own {@code slopeRadius} from the config, or null
     */
    public static int reach(GroundworkSettings.Terrain settings, @Nullable Integer ownRadius) {
        int longestFade = ownRadius != null ? ownRadius : Math.max(settings.slopeRadius(), settings.wideSlopeRadius());
        return Math.max(Math.max(Site.WIDEST_MARGIN + 1 + longestFade, settings.shoreJoinDistance() + 3), BANK_REACH + 3);
    }

    public Traits traits() {
        return this.traits;
    }

    public GroundworkSettings.Terrain settings() {
        return this.settings;
    }

    public List<Building> buildings() {
        return this.buildings;
    }

    /** Boxes of large pieces that are not buildings: huts on posts, decks, bridges, boats. No ground is raised into them. */
    public List<Box> keptBoxes() {
        return this.keptBoxes;
    }

    public List<Site> sites() {
        return this.sites;
    }

    /** True when the columns of a rectangle could be changed by, or matter to, this structure. */
    public boolean reaches(Rect area) {
        return this.reach != null && this.reach.intersects(area);
    }

    /** The building made from a piece, or null when the piece is kept as it is. */
    public @Nullable Building buildingOf(int pieceIndex) {
        for (Building building : this.buildings) {
            if (building.piece().index() == pieceIndex) {
                return building;
            }
        }
        return null;
    }

    /** Whether added ground is allowed at all; {@code maxFillHeight} 0 switches every raise off. */
    public boolean raises() {
        return this.settings.maxFillHeight() > 0;
    }

    /** A building further above its natural ground than this was raised on purpose and is left as built. */
    private int seatLimit() {
        int limit = this.settings.maxFillHeight();
        return this.traits.village ? Math.max(limit, this.settings.maxUnderfillDepth()) : limit;
    }

    private void sortPieces(List<PieceShape> pieces, NaturalGround ground, World world) {
        for (PieceShape piece : pieces) {
            if (piece.box().area().columns() < SMALL_PART_COLUMNS) {
                continue;
            }
            Building building = this.asBuilding(piece, pieces, ground, world);
            if (building == null) {
                this.keptBoxes.add(piece.box());
            } else {
                this.buildings.add(building);
            }
        }
    }

    private @Nullable Building asBuilding(PieceShape piece, List<PieceShape> pieces, NaturalGround ground, World world) {
        if (!piece.wantsGround() || piece.groundFloor().isEmpty() || standsOnAnother(piece, pieces)
                || piece.level() <= world.minY() + 1 || piece.level() >= world.maxY() - 1) {
            return null;
        }
        ground.expect(piece.box().area().grown(this.settings.shoreJoinDistance() + 1));
        WaterRule.Standing standing = WaterRule.standing(piece, ground);
        if (standing == WaterRule.Standing.MEANT_FOR_WATER || !this.seated(piece, ground)) {
            return null;
        }
        boolean footings = standing == WaterRule.Standing.STRAYED && !this.traits.keepsWater && WaterRule.footingsAllowed(this.settings);
        return new Building(this, piece, isPocket(piece, ground), footings);
    }

    /**
     * An upper storey or a deck: its floor begins within or right on top of another grounded piece, and at least
     * half of its ground floor lies over that piece. A house that only reaches over a lower neighbour's edge, or one
     * with a hill between it and a building far below, stands on its own ground.
     */
    private static boolean standsOnAnother(PieceShape piece, List<PieceShape> pieces) {
        for (PieceShape other : pieces) {
            Box below = other.box();
            if (other == piece || !other.wantsGround() || below.area().columns() < SMALL_PART_COLUMNS
                    || below.minY() >= piece.box().minY() || piece.level() > below.maxY() + 1) {
                continue;
            }
            long over = 0;
            for (Rect rectangle : piece.groundFloor()) {
                long width = Math.min(rectangle.maxX(), below.maxX()) - Math.max(rectangle.minX(), below.minX()) + 1;
                long depth = Math.min(rectangle.maxZ(), below.maxZ()) - Math.max(rectangle.minZ(), below.minZ()) + 1;
                over += Math.max(0, width) * Math.max(0, depth);
            }
            if (2 * over >= piece.groundFloorColumns()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Seated when a quarter of the ground floor has natural ground within the seat limit below the level. Over water
     * the water line is what the building stands at: one at the surface of a deep lake was not raised on purpose,
     * however far down the bed is.
     */
    private boolean seated(PieceShape piece, NaturalGround ground) {
        int lowestSeat = piece.level() - this.seatLimit();
        long near = 0;
        for (Rect rectangle : piece.groundFloor()) {
            for (int z = rectangle.minZ(); z <= rectangle.maxZ(); z++) {
                for (int x = rectangle.minX(); x <= rectangle.maxX(); x++) {
                    if (ground.at(x, z).surface() >= lowestSeat) {
                        near++;
                    }
                }
            }
        }
        return 4 * near >= piece.groundFloorColumns();
    }

    /** A pocket when natural ground stands more than a block above the top of the box in at least half of its columns. */
    private static boolean isPocket(PieceShape piece, NaturalGround ground) {
        Box box = piece.box();
        long covered = 0;
        for (int z = box.minZ(); z <= box.maxZ(); z++) {
            for (int x = box.minX(); x <= box.maxX(); x++) {
                if (ground.at(x, z).floor() > box.maxY() + 1) {
                    covered++;
                }
            }
        }
        return 2 * covered >= box.area().columns();
    }

    /** Open buildings whose ground floors lie within a block of each other at one level act as one site. */
    private void formSites() {
        List<Building> open = new ArrayList<>();
        for (Building building : this.buildings) {
            if (!building.pocket()) {
                open.add(building);
            }
        }
        int[] group = new int[open.size()];
        for (int i = 0; i < group.length; i++) {
            group[i] = i;
        }
        for (int i = 0; i < group.length; i++) {
            for (int j = i + 1; j < group.length; j++) {
                if (open.get(i).level() == open.get(j).level() && floorsTouch(open.get(i).piece(), open.get(j).piece())) {
                    int from = group[j];
                    int to = group[i];
                    for (int k = 0; k < group.length; k++) {
                        if (group[k] == from) {
                            group[k] = to;
                        }
                    }
                }
            }
        }
        for (int i = 0; i < group.length; i++) {
            if (group[i] != i) {
                continue;
            }
            List<Building> members = new ArrayList<>();
            for (int j = i; j < group.length; j++) {
                if (group[j] == i) {
                    members.add(open.get(j));
                }
            }
            Site site = new Site(this, members);
            if (this.allowedReach(site) < site.marginWidth() + 2) {
                // Too near the edge of what chunks can know of the structure for a fade: its buildings keep their pads.
                continue;
            }
            this.sites.add(site);
            members.forEach(member -> member.site(site));
        }
    }

    private static boolean floorsTouch(PieceShape a, PieceShape b) {
        for (Rect first : a.groundFloor()) {
            Rect near = first.grown(2);
            for (Rect second : b.groundFloor()) {
                if (near.intersects(second)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * How far from its ground floor a site may change columns and still be known to every chunk it changes: a chunk
     * hears of a structure only when the structure's start chunk is within eight chunks of it.
     */
    private int allowedReach(Site site) {
        int known = REFERENCE_CHUNKS * 16;
        Rect floor = site.floorBounds();
        int west = floor.minX() - (this.traits.startMinX - known);
        int east = this.traits.startMinX + 15 + known - floor.maxX();
        int north = floor.minZ() - (this.traits.startMinZ - known);
        int south = this.traits.startMinZ + 15 + known - floor.maxZ();
        return Math.min(Math.min(west, east), Math.min(north, south));
    }

    private void measure(Site site, NaturalGround ground) {
        double edge = this.edgeDifference(site, ground);
        int ordinary = this.traits.slopeRadius != null ? this.traits.slopeRadius : this.settings.slopeRadius();
        int wide = this.traits.slopeRadius != null ? this.traits.slopeRadius : Math.max(this.settings.wideSlopeRadius(), this.settings.slopeRadius());
        double shortest = this.traits.village ? this.settings.villageRadius() : ordinary / 2.0;
        boolean wideBase = site.members().stream().anyMatch(member -> member.piece().wideBase());
        double longest = wideBase || edge >= this.settings.bigStep() ? wide : ordinary;
        double fade = Math.min(longest, Math.max(shortest, FADE_PER_BLOCK * edge));
        // The fade is complete before the reference limit, not chopped off at it.
        site.measured(edge, Math.min(fade, this.allowedReach(site) - site.marginWidth() - 1));
        this.bank(site, ground);
    }

    /**
     * A site on a shore gets a bank: where water lies within reach of its pad and its floor stands above that water,
     * the made ground runs down to the water, and a little way on under it, in place of a face. A building
     * standing in the water on its footing, by a shore or out in the open, gets the same on every wet side with a
     * doorstep of level ground first, so what shows above the water is a small rise and not a pier; below, its base
     * still goes straight down. Structures that keep their water get none, nor do worlds with footings switched off.
     */
    private void bank(Site site, NaturalGround ground) {
        if (!this.raises() || this.traits.keepsWater || !WaterRule.footingsAllowed(this.settings) || this.allowedReach(site) < BANK_REACH + 3) {
            return;
        }
        boolean inTheWater = site.members().stream().anyMatch(Building::footings);
        if (!inTheWater && site.members().stream().noneMatch(member -> hasDryPadColumn(member, ground))) {
            return;
        }
        // Read as water tiles, which the ground remembers: most sites have no water anywhere near them.
        Rect around = site.floorBounds().grown(BANK_REACH + 2);
        int tile = NaturalGround.WATER_TILE;
        int lowest = Integer.MAX_VALUE;
        for (int tileZ = around.minZ() & -tile; tileZ <= around.maxZ(); tileZ += tile) {
            for (int tileX = around.minX() & -tile; tileX <= around.maxX(); tileX += tile) {
                int[] water = ground.waterOf(tileX, tileZ);
                if (water == null) {
                    continue;
                }
                for (int z = Math.max(tileZ, around.minZ()); z <= Math.min(tileZ + tile - 1, around.maxZ()); z++) {
                    for (int x = Math.max(tileX, around.minX()); x <= Math.min(tileX + tile - 1, around.maxX()); x++) {
                        int surface = water[(z - tileZ) * tile + x - tileX];
                        if (surface != NaturalGround.DRY && surface < lowest && site.distance(x, z) <= BANK_REACH + 1.5) {
                            lowest = surface;
                        }
                    }
                }
            }
        }
        int height = site.level() - lowest;
        if (lowest == Integer.MAX_VALUE || height > BANK_HIGHEST) {
            return;
        }
        if (inTheWater && height >= 0) {
            // The margin is kept as level ground first: a building in the water needs a doorstep on its island.
            site.banked(lowest, Math.max(BANK_GRADE, (double) height / BANK_REACH), site.marginWidth());
        } else if (height >= BANK_FROM) {
            site.banked(lowest, Math.max(BANK_GRADE, (double) height / BANK_REACH), 0);
        }
    }

    /**
     * The step that has to be hidden is the one right at the building's edge, so it is read in a narrow ring just
     * outside the margin. The 90th percentile passes over a single hole or spike but notices a corner over a drop.
     */
    private double edgeDifference(Site site, NaturalGround ground) {
        double inner = site.marginWidth() + 0.5;
        double outer = inner + RING_WIDTH;
        Rect around = site.floorBounds().grown((int) Math.ceil(outer));
        ground.expect(around);
        int[] differences = new int[(int) around.columns()];
        int count = 0;
        for (int z = around.minZ(); z <= around.maxZ(); z++) {
            for (int x = around.minX(); x <= around.maxX(); x++) {
                double distance = site.distance(x, z);
                if (distance <= inner || distance > outer || this.inBuildingBox(x, z)) {
                    continue;
                }
                NaturalHeights.Column column = ground.at(x, z);
                if (!column.isWet()) {
                    differences[count++] = Math.abs(site.level() - column.floor());
                }
            }
        }
        if (count < MIN_RING_COLUMNS) {
            return 0.0;
        }
        Arrays.sort(differences, 0, count);
        return differences[(int) Math.ceil(EDGE_PERCENTILE * count) - 1];
    }

    private boolean inBuildingBox(int x, int z) {
        for (Building building : this.buildings) {
            if (building.box().covers(x, z)) {
                return true;
            }
        }
        return false;
    }

    /** A building with footings that stands as an island, with no dry pad column, is joined to the shore if one is near. */
    private void joinToShore(List<PieceShape> pieces, NaturalGround ground) {
        if (this.settings.shoreJoin() != GroundworkSettings.ShoreJoin.FALLBACK) {
            return;
        }
        for (Building building : this.buildings) {
            if (!building.footings() || building.pocket() || hasDryPadColumn(building, ground)) {
                continue;
            }
            List<Box> others = new ArrayList<>();
            for (PieceShape piece : pieces) {
                if (piece != building.piece() && piece.box().area().columns() >= SMALL_PART_COLUMNS) {
                    others.add(piece.box());
                }
            }
            building.shoreJoin(ShoreJoin.plan(building.piece(), this.settings, ground, others));
        }
    }

    private static boolean hasDryPadColumn(Building building, NaturalGround ground) {
        Rect pad = building.floorBounds().grown(1);
        for (int z = pad.minZ(); z <= pad.maxZ(); z++) {
            for (int x = pad.minX(); x <= pad.maxX(); x++) {
                if (building.onPad(x, z) && !ground.at(x, z).isWet()) {
                    return true;
                }
            }
        }
        return false;
    }

    private @Nullable Rect reachOfEverything() {
        List<Rect> parts = new ArrayList<>();
        for (Building building : this.buildings) {
            parts.add(building.box().area());
            parts.add(building.floorBounds().grown(1));
            if (building.shoreJoin() != null) {
                parts.add(building.shoreJoin().bounds());
            }
        }
        for (Site site : this.sites) {
            parts.add(site.reach());
        }
        for (Box box : this.keptBoxes) {
            parts.add(box.area());
        }
        return Rect.around(parts);
    }
}
