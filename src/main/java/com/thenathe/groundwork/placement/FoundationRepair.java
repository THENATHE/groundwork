package com.thenathe.groundwork.placement;

import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.grounding.LocalGround;
import com.thenathe.groundwork.structure.PieceAnatomy;
import com.thenathe.groundwork.structure.GroundFloor;
import com.thenathe.groundwork.structure.PieceTemplate;
import com.thenathe.groundwork.structure.StructureProfile;
import com.thenathe.groundwork.terrain.Box;
import com.thenathe.groundwork.terrain.Building;
import com.thenathe.groundwork.terrain.CarvedBase;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.RavinePlug;
import com.thenathe.groundwork.terrain.Rect;
import com.thenathe.groundwork.terrain.SunkenMound;
import it.unimi.dsi.fastutil.longs.LongIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * Fills air left under a structure's floor after it is placed: cave mouths, carver holes and dips the terrain pass
 * could not see. A cell over a ravine too deep to fill gets a short plug, tied to the ground beside it. Only air (and plants or snow layers standing in it) is filled, never water or lava, and only
 * directly under the lowest block this structure placed in each column of its ground floor. The one exception is a
 * structure resting on a sea or lake floor, whose trapped water is filled with seabed so it settles instead of
 * hovering. Overhangs, balconies and the space between stilts are not part of the ground floor, so they stay open.
 */
final class FoundationRepair {
    private static final int SUBSOIL_DEPTH = 3;
    /** How far down a rim built to hold a structure's pond is supported. */
    private static final int RIM_SUPPORT_DEPTH = 6;
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

    private FoundationRepair() {
    }

    /**
     * A pond, well or fountain in a template relies on the ground around it to hold its water. Where the ground next
     * to such water is lower than the water now (a slope starting at the platform's edge), the water would pour out
     * down the hill once the chunk loads. Every open block next to or under the structure's own water gets ground,
     * supported down to the terrain, so the water stays where the builder put it.
     */
    static void containWater(WorldGenLevel level, PlacementWindow window, LocalGround ground) {
        BlockPos.MutableBlockPos water = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
        for (LongIterator iterator = window.waterWrites().iterator(); iterator.hasNext(); ) {
            water.set(iterator.nextLong());
            if (!level.getFluidState(water).isSource()) {
                continue;
            }
            for (Direction direction : SIDES) {
                side.setWithOffset(water, direction);
                plugLeak(level, window, ground, side);
            }
            side.setWithOffset(water, Direction.DOWN);
            plugLeak(level, window, ground, side);
        }
    }

    private static void plugLeak(WorldGenLevel level, PlacementWindow window, LocalGround ground, BlockPos.MutableBlockPos pos) {
        if (window.wroteAt(pos) || !level.ensureCanWrite(pos) || !isOpen(level.getBlockState(pos))) {
            return;
        }
        int x = pos.getX();
        int z = pos.getZ();
        boolean covered = !isOpen(level.getBlockState(pos.above()));
        level.setBlock(pos, covered ? ground.fillAt(x, pos.getY(), z) : ground.surfaceAt(x, pos.getY(), z), Block.UPDATE_CLIENTS);
        // Support the rim so it is not a block floating over the slope below it.
        BlockPos.MutableBlockPos below = pos.mutable().move(Direction.DOWN);
        for (int depth = 0; depth < RIM_SUPPORT_DEPTH && level.ensureCanWrite(below) && isOpen(level.getBlockState(below)); depth++) {
            level.setBlock(below, ground.fillAt(x, below.getY(), z), Block.UPDATE_CLIENTS);
            below.move(Direction.DOWN);
        }
    }

    static void apply(WorldGenLevel level, StructureStart start, StructureProfile profile, PlacementWindow window, ChunkPos chunkPos,
                      LocalGround ground, NaturalHeights heights, GroundworkSettings.Foundations settings) {
        int maxDepth = settings.maxDepth();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int chunkMinX = chunkPos.getMinBlockX();
        int chunkMinZ = chunkPos.getMinBlockZ();
        List<StructurePiece> pieces = start.getPieces();
        for (int index = 0; index < pieces.size(); index++) {
            StructurePiece piece = pieces.get(index);
            if (!piece.getBoundingBox().intersects(chunkMinX, chunkMinZ, chunkMinX + 15, chunkMinZ + 15)) {
                continue;
            }
            PieceTemplate template = PieceTemplate.of(piece);
            if (template == null || !template.rigid() || !template.anatomy().wantsLevelGround()) {
                continue;
            }
            List<Box> neighbours = otherBuildings(profile, index);
            PieceAnatomy anatomy = template.anatomy();
            int restY = template.restY();
            if (!template.fixedAtStart()) {
                Integer placed = placedRestY(template, window, chunkPos);
                if (placed == null) {
                    continue;
                }
                restY = placed;
            }
            // A piece whose floor lies under the natural water surface (an ocean ruin, a sunken ship) rests on the
            // seabed: water trapped under its floor is its "air", and gets seabed blocks.
            BoundingBox box = piece.getBoundingBox();
            NaturalHeights.Column centre = heights.at((box.minX() + box.maxX()) >> 1, (box.minZ() + box.maxZ()) >> 1);
            // Only structures that really lie under water: ones that settle themselves onto the sea floor (ocean
            // ruins, shipwrecks) or that were classed as submerged, with water well over their floor. A village
            // house or land ruin dipping into a pond keeps the pond.
            boolean underwaterKind = profile.role() == StructureProfile.Role.SUBMERGED || !template.fixedAtStart();
            // Sunk means the keel lies deep: a hull afloat only dips a few blocks under the surface and keeps the
            // water under it like any boat, while a wreck on the sea floor sits far deeper, whatever sticks up from it.
            boolean sunken = settings.sunkenStructures() && underwaterKind && SunkenMound.hasSunk(restY, centre.surface(), centre.waterDepth());
            List<SunkenMound.Settled> settled = new ArrayList<>();
            GroundFloor groundFloor = anatomy.groundFloor();
            int groundRow = template.groundRow();
            Underside underside = new Underside(level, template, restY, neighbours, maxDepth);
            for (GroundFloor.Rectangle rectangle : groundFloor.rectangles(groundRow)) {
                for (int localZ = rectangle.minZ(); localZ <= rectangle.maxZ(); localZ++) {
                    for (int localX = rectangle.minX(); localX <= rectangle.maxX(); localX++) {
                        // Each column is filled from its own lowest block: a wall may start a row above the footing beside it.
                        int lowestRow = groundFloor.lowestRow(localX, localZ);
                        BlockPos world = template.toWorld(localX, lowestRow, localZ);
                        if ((world.getX() >> 4) != chunkPos.x() || (world.getZ() >> 4) != chunkPos.z()
                                || groundFloor.neighbours(localX, localZ, groundRow) < 2) {
                            continue;
                        }
                        int floorY = restY + lowestRow - anatomy.restRow();
                        cursor.set(world.getX(), floorY, world.getZ());
                        int filled = fillUnder(level, window, ground, cursor, maxDepth, sunken, neighbours, underside, localX, localZ);
                        if (sunken && filled > 0) {
                            settled.add(new SunkenMound.Settled(world.getX(), world.getZ(), floorY - 1, filled));
                        }
                    }
                }
            }
            if (!settled.isEmpty()) {
                heapSeabed(level, window, ground, heights, settled, otherBoxes(start, piece));
            }
        }
    }

    /**
     * The terrain pass makes a base in the water as whole columns from the natural bed up. A canyon or cave carved
     * under water afterwards can cut through a column or run under it, and the base would hang in the water. Such a
     * column is closed again down to the ground the carver left. Only water in the base's own columns is replaced.
     */
    static void mendBases(WorldGenLevel level, StructureProfile profile, PlacementWindow window, ChunkPos chunkPos, LocalGround ground,
                          NaturalHeights heights) {
        if (profile.shape() == null) {
            return;
        }
        Rect chunk = new Rect(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), chunkPos.getMaxBlockX(), chunkPos.getMaxBlockZ());
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (Building building : profile.shape().buildings()) {
            Rect pad = building.floorBounds().grown(1);
            if (!building.footings() || !pad.intersects(chunk)) {
                continue;
            }
            List<Box> neighbours = otherBuildings(profile, building.piece().index());
            for (int z = Math.max(pad.minZ(), chunk.minZ()); z <= Math.min(pad.maxZ(), chunk.maxZ()); z++) {
                for (int x = Math.max(pad.minX(), chunk.minX()); x <= Math.min(pad.maxX(), chunk.maxX()); x++) {
                    NaturalHeights.Column natural = heights.at(x, z);
                    if (!building.onPad(x, z) || !natural.isWet() || covers(neighbours, x, z) || covers(profile.shape().keptBoxes(), x, z)) {
                        continue;
                    }
                    int columnX = x;
                    int columnZ = z;
                    int lowest = CarvedBase.lowestWater(y -> baseBlock(level, window, cursor.set(columnX, y, columnZ)),
                            building.level(), natural.floor(), level.getMinY());
                    for (int y = building.level(); lowest != CarvedBase.NOTHING && y >= lowest; y--) {
                        if (baseBlock(level, window, cursor.set(x, y, z)) == CarvedBase.Block.WATER) {
                            level.setBlock(cursor, ground.rockAt(y), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    private static CarvedBase.Block baseBlock(WorldGenLevel level, PlacementWindow window, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (window.wroteAt(pos)) {
            // The structure's own: a well shaft or a cellar under its floor keeps what it holds.
            return CarvedBase.Block.GROUND;
        }
        if (isWaterGap(state)) {
            return CarvedBase.Block.WATER;
        }
        if (!state.getFluidState().isEmpty()) {
            // Lava, or something waterlogged that is no plain water.
            return state.getFluidState().is(FluidTags.WATER) ? CarvedBase.Block.GROUND : CarvedBase.Block.LAVA;
        }
        return isOpen(state) ? CarvedBase.Block.AIR : CarvedBase.Block.GROUND;
    }

    private static boolean covers(List<Box> boxes, int x, int z) {
        for (Box box : boxes) {
            if (box.covers(x, z)) {
                return true;
            }
        }
        return false;
    }

    /** The boxes of the structure's other buildings. Nothing is filled inside them: that space is theirs. */
    private static List<Box> otherBuildings(StructureProfile profile, int pieceIndex) {
        List<Box> boxes = new ArrayList<>();
        if (profile.shape() != null) {
            for (Building building : profile.shape().buildings()) {
                if (building.piece().index() != pieceIndex) {
                    boxes.add(building.box());
                }
            }
        }
        return boxes;
    }

    private static boolean insideAny(List<Box> boxes, int x, int y, int z) {
        for (Box box : boxes) {
            if (box.covers(x, z) && y >= box.minY() && y <= box.maxY()) {
                return true;
            }
        }
        return false;
    }

    /** The boxes of the structure's other pieces, which a mound never enters. */
    private static List<BoundingBox> otherBoxes(StructureStart start, StructurePiece piece) {
        List<BoundingBox> boxes = new ArrayList<>();
        for (StructurePiece other : start.getPieces()) {
            if (other != piece && PieceTemplate.of(other) != null) {
                boxes.add(other.getBoundingBox());
            }
        }
        return boxes;
    }

    private static boolean insideAny(List<BoundingBox> boxes, BlockPos pos) {
        for (BoundingBox box : boxes) {
            if (box.isInside(pos)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Heaps the seabed up around the settled columns, the way sediment piles up against a wreck. Only water is ever
     * replaced, never inside another piece's box, and the heap may spill into the neighbouring chunks the worldgen
     * region lets this chunk write to.
     */
    private static void heapSeabed(WorldGenLevel level, PlacementWindow window, LocalGround ground, NaturalHeights heights,
                                   List<SunkenMound.Settled> settled, List<BoundingBox> others) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (SunkenMound.Settled column : settled) {
            minX = Math.min(minX, column.x());
            minZ = Math.min(minZ, column.z());
            maxX = Math.max(maxX, column.x());
            maxZ = Math.max(maxZ, column.z());
        }
        int reach = SunkenMound.WIDEST_RADIUS;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX - reach; x <= maxX + reach; x++) {
            for (int z = minZ - reach; z <= maxZ + reach; z++) {
                int top = SunkenMound.top(x, z, settled);
                if (top == SunkenMound.NONE) {
                    continue;
                }
                NaturalHeights.Column natural = heights.at(x, z);
                top = SunkenMound.underWater(top, natural.surface(), natural.waterDepth());
                if (top == SunkenMound.NONE) {
                    continue;
                }
                for (int y = top; y > level.getMinY(); y--) {
                    cursor.set(x, y, z);
                    if (!level.ensureCanWrite(cursor) || window.wroteAt(cursor) || insideAny(others, cursor)) {
                        break;
                    }
                    if (!isWaterGap(level.getBlockState(cursor))) {
                        break;
                    }
                    level.setBlock(cursor, ground.bedAt(x, y, z), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /**
     * Pieces such as igloos and shipwrecks choose their height while placing and keep only a placeholder position.
     * Their real rest row is where most of their rest columns had their lowest solid block written.
     */
    private static @Nullable Integer placedRestY(PieceTemplate template, PlacementWindow window, ChunkPos chunkPos) {
        PieceAnatomy anatomy = template.anatomy();
        Map<Integer, Integer> votes = new HashMap<>();
        int cells = 0;
        for (PieceAnatomy.FloorRun run : anatomy.restRuns()) {
            for (int localX = run.firstX(); localX <= run.lastX(); localX++) {
                BlockPos world = template.toWorld(localX, anatomy.restRow(), run.z());
                if ((world.getX() >> 4) != chunkPos.x() || (world.getZ() >> 4) != chunkPos.z()) {
                    continue;
                }
                cells++;
                int lowest = window.lowestSolidAt(world.getX(), world.getZ());
                if (lowest != Integer.MAX_VALUE) {
                    votes.merge(lowest, 1, Integer::sum);
                }
            }
        }
        Map.Entry<Integer, Integer> best = null;
        for (Map.Entry<Integer, Integer> entry : votes.entrySet()) {
            if (best == null || entry.getValue() > best.getValue()) {
                best = entry;
            }
        }
        // Too few agreeing columns means the piece was mostly not placed here (or decayed away); leave it alone.
        return best != null && best.getValue() * 2 >= cells ? best.getKey() : null;
    }

    /** Returns how many blocks were filled under the floor cell. */
    private static int fillUnder(WorldGenLevel level, PlacementWindow window, LocalGround ground, BlockPos.MutableBlockPos floor,
                                 int maxDepth, boolean sunken, List<Box> neighbours, Underside underside, int localX, int localZ) {
        // Only under blocks the structure really placed; ruin processors that dropped a block leave the gap alone.
        if (!window.wroteSolidAt(floor)) {
            return 0;
        }
        int x = floor.getX();
        int z = floor.getZ();
        int floorY = floor.getY();
        int minY = level.getMinY();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos(x, floorY - 1, z);
        int groundY = Integer.MIN_VALUE;
        for (int y = floorY - 1; y >= Math.max(minY, floorY - 1 - maxDepth); y--) {
            BlockState state = level.getBlockState(probe.setY(y));
            FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty() && !(sunken && fluid.is(FluidTags.WATER))) {
                // Water under a floor above the water line is a pier, a boat or a hut over a pond; lava is never
                // filled. Leave it standing.
                return 0;
            }
            if (window.wroteAt(probe) || insideAny(neighbours, x, y, z)) {
                // The structure's own space (a cellar, a shaft, a room of a lower piece). Not a gap.
                return 0;
            }
            if (!isOpen(state) && !(sunken && isWaterGap(state))) {
                groundY = y;
                break;
            }
        }
        if (groundY >= floorY - 1) {
            return 0;
        }
        // No ground within reach: a ravine or deep cave under the floor. It can still be plugged.
        boolean bottomless = groundY == Integer.MIN_VALUE;
        if (bottomless && sunken) {
            return 0;
        }
        if (!sunken && (bottomless || floorY - 1 - groundY > SUBSOIL_DEPTH) && isCaveMouth(level, window, x, floorY, z)) {
            // The floor sits over a cave that runs on under the natural ground. A full column would stand in the
            // cave like a pillar, so the hole is only plugged, flush with the cave ceiling around it.
            return plug(level, ground, probe, floorY, SUBSOIL_DEPTH);
        }
        if (bottomless) {
            // A ravine carved straight down under the floor. It gets a lip of ground where solid ground beside it
            // can carry one, and stays open where the cell is too far out over the drop.
            return plug(level, ground, probe, floorY, underside.plugThickness(localX, localZ));
        }
        // Filled from the ground up, so even sand or gravel always has something under it.
        for (int y = groundY + 1; y < floorY; y++) {
            int depthBelowFloor = floorY - y;
            // Under water the sides of the fill are seen, so it is seabed all the way down rather than stone.
            BlockState fill;
            if (sunken) {
                fill = ground.bedAt(x, y, z);
            } else {
                fill = depthBelowFloor > SUBSOIL_DEPTH ? ground.rockAt(y) : ground.fillAt(x, y, z);
            }
            level.setBlock(probe.setY(y), fill, Block.UPDATE_CLIENTS);
        }
        return floorY - 1 - groundY;
    }

    /** Ground under a floor from the top down, with nothing below it: sand and gravel would fall, so they are not used. */
    private static int plug(WorldGenLevel level, LocalGround ground, BlockPos.MutableBlockPos column, int floorY, int thickness) {
        int x = column.getX();
        int z = column.getZ();
        for (int y = floorY - 1; y >= floorY - thickness; y--) {
            level.setBlock(column.setY(y), ground.firm(ground.fillAt(x, y, z), y), Block.UPDATE_CLIENTS);
        }
        return thickness;
    }

    /**
     * What lies under the cells of one piece's ground floor, for {@link RavinePlug}. It reads blocks only, in this
     * chunk and the ones beside it, and reads them so that a cell is classed the same whether or not the foundations
     * pass has already been at it.
     */
    private record Underside(WorldGenLevel level, PieceTemplate template, int restY, List<Box> neighbours, int maxDepth) {
        int plugThickness(int localX, int localZ) {
            int ownFloorY = this.floorY(localX, localZ);
            return RavinePlug.thickness(localX, localZ, (x, z) -> this.kind(x, z, ownFloorY));
        }

        private int floorY(int localX, int localZ) {
            PieceAnatomy anatomy = this.template.anatomy();
            return this.restY + anatomy.groundFloor().lowestRow(localX, localZ) - anatomy.restRow();
        }

        /**
         * @param besideFloorY the floor of the cell that asks, used for a column that is no floor cell itself: the
         *                     ground beside the building carries a plug when it is solid right beside it
         */
        private RavinePlug.Kind kind(int localX, int localZ, int besideFloorY) {
            GroundFloor groundFloor = this.template.anatomy().groundFloor();
            int groundRow = this.template.groundRow();
            if (!groundFloor.contains(localX, localZ, groundRow)) {
                BlockPos beside = this.template.toWorld(localX, 0, localZ);
                boolean solid = this.below(beside.getX(), besideFloorY - 1, beside.getZ()) == RavinePlug.Below.GROUND;
                return solid ? RavinePlug.Kind.CARRIES : RavinePlug.Kind.NEITHER;
            }
            int row = groundFloor.lowestRow(localX, localZ);
            BlockPos world = this.template.toWorld(localX, row, localZ);
            int floorY = this.floorY(localX, localZ);
            // A cell whose block a ruin processor dropped has no floor to plug under.
            if (isOpen(this.level.getBlockState(new BlockPos(world.getX(), floorY, world.getZ())))) {
                return RavinePlug.Kind.NEITHER;
            }
            RavinePlug.Kind kind = RavinePlug.kind(depth -> this.below(world.getX(), floorY - depth, world.getZ()), this.maxDepth);
            // A lone post never gets ground under it, so no plug runs on through one.
            boolean post = groundFloor.neighbours(localX, localZ, groundRow) < 2;
            return post && kind == RavinePlug.Kind.HANGS ? RavinePlug.Kind.NEITHER : kind;
        }

        private RavinePlug.Below below(int x, int y, int z) {
            BlockState state = this.level.getBlockState(new BlockPos(x, y, z));
            if (!state.getFluidState().isEmpty() || insideAny(this.neighbours, x, y, z)) {
                return RavinePlug.Below.BARRED;
            }
            return isOpen(state) ? RavinePlug.Below.OPEN : RavinePlug.Below.GROUND;
        }
    }

    /**
     * True when the air under the floor carries on sideways under natural ground: next to the cell, the space at
     * the same height is open while the block above it is solid terrain the structure did not place.
     */
    private static boolean isCaveMouth(WorldGenLevel level, PlacementWindow window, int x, int floorY, int z) {
        BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos ceiling = new BlockPos.MutableBlockPos();
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] direction : directions) {
            int sideX = x + direction[0];
            int sideZ = z + direction[1];
            if (!isOpen(level.getBlockState(side.set(sideX, floorY - 1, sideZ)))) {
                continue;
            }
            ceiling.set(sideX, floorY, sideZ);
            BlockState above = level.getBlockState(ceiling);
            if (!isOpen(above) && above.getFluidState().isEmpty() && !window.wroteAt(ceiling)) {
                return true;
            }
        }
        return false;
    }

    /** Water, or water plants such as seagrass and kelp standing in it. */
    private static boolean isWaterGap(BlockState state) {
        return state.getFluidState().is(FluidTags.WATER) && (state.canBeReplaced() || state.is(Blocks.WATER)
                || state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT));
    }

    /** Air, or something a block can simply replace that is not a fluid: grass, flowers, snow layers. */
    static boolean isOpen(BlockState state) {
        return state.isAir() || (state.canBeReplaced() && state.getFluidState().isEmpty());
    }
}
