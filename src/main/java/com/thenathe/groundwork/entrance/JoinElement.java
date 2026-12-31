package com.thenathe.groundwork.entrance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.groundwork.Groundwork;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElementType;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Where an entrance's passage opens into the underground structure.
 *
 * <p>This is the one part of an entrance that reads blocks. It lies inside a single chunk and is placed when that
 * chunk is decorated, after the structure's own pieces there, so what it reads is settled and no other thread is
 * writing it. It looks for places to stand inside the structure's piece boxes, picks one on a floor of some size
 * near the passage's end, and opens a corridor to it, with a ladder when the levels differ.
 *
 * <p>Inside the structure's boxes it only opens blocks, mends the floor under the corridor and lines the corridor
 * where bare stone or earth lies against it; outside them the corridor is lined like the passage. The element also remembers which structure the entrance belongs to, so
 * the surface-part index can be rebuilt from a saved chunk.
 */
public final class JoinElement extends StructurePoolElement {
    public static final MapCodec<JoinElement> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Identifier.CODEC.fieldOf("structure").forGetter(element -> element.structure),
            BlockPos.CODEC.fieldOf("anchor").forGetter(element -> element.anchor),
            BoundingBox.CODEC.fieldOf("first").forGetter(element -> element.first),
            BoundingBox.CODEC.listOf().fieldOf("pieces").forGetter(element -> element.pieces),
            Codec.INT_STREAM.fieldOf("route").forGetter(element -> ShaftElement.encodeRoute(element.route)),
            BoundingBox.CODEC.fieldOf("box").forGetter(element -> element.box),
            ShaftStyle.CODEC.fieldOf("style").forGetter(element -> element.style),
            Codec.BOOL.optionalFieldOf("opens_blind", true).forGetter(element -> element.opensBlind)
    ).apply(instance, (structure, anchor, first, pieces, route, box, style, opensBlind) ->
            new JoinElement(structure, anchor, first, pieces, ShaftElement.decodeRoute(route.toArray()), box, style, opensBlind)));

    public static final StructurePoolElementType<JoinElement> TYPE = () -> CODEC;

    /** A floor smaller than this is a ledge or a niche, not a room. */
    private static final int MIN_FLOOR_CELLS = 6;
    private static final int LEVEL_COST = 4;
    private static final int OTHER_PIECE_COST = 6;
    /** A floor with fewer places to stand than this is taken only when it is clearly nearer. */
    private static final int ROOMY_FLOOR_CELLS = 40;
    private static final int SMALL_FLOOR_COST = 12;
    private static final int MAX_TRIES = 16;
    private static final int LINED_WHERE_NATURAL = 1;
    private static final int LINED_WHOLE = 2;

    private final Identifier structure;
    private final BlockPos anchor;
    private final BoundingBox first;
    private final List<BoundingBox> pieces;
    private final ShaftRoute route;
    private final BoundingBox box;
    private final ShaftStyle style;
    private final boolean opensBlind;

    /**
     * @param structure the id of the underground structure
     * @param anchor    the bottom centre of its first piece
     * @param first     the box of its first piece
     * @param pieces    the boxes of its pieces that reach into the join's chunk, the first included
     * @param box        the part of the join's chunk the join may work in
     * @param opensBlind whether a way is opened towards the middle of the first piece when nothing in the chunk can be
     *                   stood on; false where a way on (see {@link Onward}) does that better
     */
    public JoinElement(Identifier structure, BlockPos anchor, BoundingBox first, List<BoundingBox> pieces, ShaftRoute route, BoundingBox box,
                       ShaftStyle style, boolean opensBlind) {
        super(StructureTemplatePool.Projection.TERRAIN_MATCHING, Optional.empty());
        this.structure = structure;
        this.anchor = anchor;
        this.first = first;
        this.pieces = List.copyOf(pieces);
        this.route = route;
        this.box = box;
        this.style = style;
        this.opensBlind = opensBlind;
    }

    public Identifier structure() {
        return this.structure;
    }

    public BlockPos anchor() {
        return this.anchor;
    }

    public BoundingBox box() {
        return this.box;
    }

    public BlockPos origin() {
        return new BlockPos(this.box.minX(), this.box.minY(), this.box.minZ());
    }

    @Override
    public Vec3i getSize(StructureTemplateManager structureTemplateManager, Rotation rotation) {
        return new Vec3i(this.box.getXSpan(), this.box.getYSpan(), this.box.getZSpan());
    }

    @Override
    public List<StructureTemplate.JigsawBlockInfo> getShuffledJigsawBlocks(StructureTemplateManager structureTemplateManager, BlockPos position,
                                                                           Rotation rotation, RandomSource random) {
        return List.of();
    }

    @Override
    public BoundingBox getBoundingBox(StructureTemplateManager structureTemplateManager, BlockPos position, Rotation rotation) {
        return this.box;
    }

    @Override
    public boolean place(StructureTemplateManager structureTemplateManager, WorldGenLevel level, StructureManager structureManager,
                         ChunkGenerator generator, BlockPos position, BlockPos referencePos, Rotation rotation, BoundingBox chunkBB,
                         RandomSource random, LiquidSettings liquidSettings, boolean keepJigsaws) {
        if (chunkBB.minX() <= this.route.endX() && this.route.endX() <= chunkBB.maxX()
                && chunkBB.minZ() <= this.route.endZ() && this.route.endZ() <= chunkBB.maxZ()) {
            new Work(level, chunkBB).open();
        }
        return true;
    }

    @Override
    public StructurePoolElementType<?> getType() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "GroundworkJoin[" + this.structure + " at " + this.route.endX() + ", " + this.route.endZ() + "]";
    }

    private record Spot(int x, int y, int z, int cost) {
    }

    /** One join being made: the chunk's blocks, the places to stand in the structure, and the corridor to one of them. */
    private final class Work {
        private final WorldGenLevel level;
        private final BoundingBox chunk;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private final int endX = JoinElement.this.route.endX();
        private final int endZ = JoinElement.this.route.endZ();
        private final int walkY = JoinElement.this.route.walkY();
        private final Side arrival = JoinElement.this.route.arrival();
        private final LongSet standing = new LongOpenHashSet();
        private final Long2IntOpenHashMap floorOf = new Long2IntOpenHashMap();
        private final List<Integer> floorSizes = new ArrayList<>();

        Work(WorldGenLevel level, BoundingBox chunk) {
            this.level = level;
            this.chunk = chunk;
        }

        void open() {
            this.findStandingPlaces();
            this.groupIntoFloors();
            for (Spot spot : this.spotsBestFirst()) {
                int floor = this.floorOf.get(BlockPos.asLong(spot.x(), spot.y(), spot.z()));
                for (boolean straightFirst : new boolean[] {true, false}) {
                    List<int[]> corridor = this.corridorTo(spot, straightFirst, floor);
                    if (corridor != null) {
                        if (Groundwork.DEBUG) {
                            Groundwork.LOGGER.info("Join of {} from {}, {}, {}: to {}, {}, {} on a floor of {} cells ({} places to stand), corridor of {}",
                                    JoinElement.this.structure, this.endX, this.walkY, this.endZ, spot.x(), spot.y(), spot.z(),
                                    this.floorSizes.get(floor), this.standing.size(), corridor.size());
                        }
                        this.build(corridor, spot.y());
                        return;
                    }
                }
            }
            if (!JoinElement.this.opensBlind) {
                return;
            }
            // Nowhere to stand in this chunk's share of the structure: open the way to the middle of its first piece.
            Spot middle = new Spot(Math.clamp((JoinElement.this.first.minX() + JoinElement.this.first.maxX()) >> 1, this.chunk.minX(), this.chunk.maxX()),
                    this.walkY, Math.clamp((JoinElement.this.first.minZ() + JoinElement.this.first.maxZ()) >> 1, this.chunk.minZ(), this.chunk.maxZ()), 0);
            if (Groundwork.DEBUG) {
                Groundwork.LOGGER.info("Join of {} from {}, {}, {}: nowhere to stand among {} places, opening towards the middle of the first piece",
                        JoinElement.this.structure, this.endX, this.walkY, this.endZ, this.standing.size());
            }
            List<int[]> corridor = this.corridorTo(middle, true, -1);
            if (corridor != null) {
                this.build(corridor, this.walkY);
            }
        }

        private void findStandingPlaces() {
            for (BoundingBox piece : JoinElement.this.pieces) {
                int minX = Math.max(piece.minX(), this.chunk.minX());
                int maxX = Math.min(piece.maxX(), this.chunk.maxX());
                int minZ = Math.max(piece.minZ(), this.chunk.minZ());
                int maxZ = Math.min(piece.maxZ(), this.chunk.maxZ());
                for (int z = minZ; z <= maxZ; z++) {
                    for (int x = minX; x <= maxX; x++) {
                        for (int y = Math.max(piece.minY() + 1, JoinElement.this.box.minY() + 1); y < Math.min(piece.maxY(), JoinElement.this.box.maxY()); y++) {
                            if (this.carries(x, y - 1, z) && this.isOpen(x, y, z) && this.isOpen(x, y + 1, z)) {
                                this.standing.add(BlockPos.asLong(x, y, z));
                            }
                        }
                    }
                }
            }
        }

        /** Places to stand that a player can walk between, one step up or down at a time, form a floor. */
        private void groupIntoFloors() {
            this.floorOf.defaultReturnValue(-1);
            LongArrayList queue = new LongArrayList();
            for (long start : this.standing) {
                if (this.floorOf.containsKey(start)) {
                    continue;
                }
                int floor = this.floorSizes.size();
                int size = 0;
                queue.clear();
                queue.add(start);
                this.floorOf.put(start, floor);
                while (!queue.isEmpty()) {
                    long cell = queue.removeLong(queue.size() - 1);
                    size++;
                    int x = BlockPos.getX(cell);
                    int y = BlockPos.getY(cell);
                    int z = BlockPos.getZ(cell);
                    for (Side side : Side.values()) {
                        for (int dy = -1; dy <= 1; dy++) {
                            long next = BlockPos.asLong(x + side.dx(), y + dy, z + side.dz());
                            if (this.standing.contains(next) && !this.floorOf.containsKey(next)) {
                                this.floorOf.put(next, floor);
                                queue.add(next);
                            }
                        }
                    }
                }
                this.floorSizes.add(size);
            }
        }

        /** Spots on a floor of some size, the nearest to the passage's end and its level first. */
        private List<Spot> spotsBestFirst() {
            int largest = this.floorSizes.stream().mapToInt(Integer::intValue).max().orElse(0);
            int wanted = Math.min(largest, MIN_FLOOR_CELLS);
            List<Spot> spots = new ArrayList<>();
            for (long cell : this.standing) {
                int floorSize = this.floorSizes.get(this.floorOf.get(cell));
                if (floorSize < wanted) {
                    continue;
                }
                int x = BlockPos.getX(cell);
                int y = BlockPos.getY(cell);
                int z = BlockPos.getZ(cell);
                int cost = LEVEL_COST * Math.abs(y - this.walkY) + Math.abs(x - this.endX) + Math.abs(z - this.endZ)
                        + (JoinElement.this.first.isInside(x, y, z) ? 0 : OTHER_PIECE_COST)
                        + (floorSize < ROOMY_FLOOR_CELLS ? SMALL_FLOOR_COST : 0);
                spots.add(new Spot(x, y, z, cost));
            }
            spots.sort(Comparator.comparingInt(Spot::cost).thenComparingInt(Spot::x).thenComparingInt(Spot::z).thenComparingInt(Spot::y));
            return spots.size() > MAX_TRIES ? spots.subList(0, MAX_TRIES) : spots;
        }

        /**
         * The columns of a corridor from the passage's end to a spot, the end first. It stops at the first column
         * that already belongs to the spot's floor. Null when it would break something that holds contents.
         */
        private @Nullable List<int[]> corridorTo(Spot spot, boolean straightFirst, int floor) {
            List<int[]> columns = new ArrayList<>();
            int x = this.endX;
            int z = this.endZ;
            columns.add(new int[] {x, z});
            boolean firstAlongX = this.arrival.alongX() == straightFirst;
            for (int leg = 0; leg < 2; leg++) {
                boolean alongX = (leg == 0) == firstAlongX;
                while (alongX ? x != spot.x() : z != spot.z()) {
                    if (alongX) {
                        x += Integer.signum(spot.x() - x);
                    } else {
                        z += Integer.signum(spot.z() - z);
                    }
                    if (floor >= 0 && this.floorOf.get(BlockPos.asLong(x, spot.y(), z)) == floor) {
                        return columns;
                    }
                    if (this.holdsContents(x, spot.y(), z) || this.holdsContents(x, spot.y() + 1, z)) {
                        return null;
                    }
                    columns.add(new int[] {x, z});
                }
            }
            return columns;
        }

        private void build(List<int[]> corridor, int level) {
            LongSet inside = new LongOpenHashSet();
            int low = Math.min(level, this.walkY);
            int high = Math.max(level, this.walkY);
            // The end of the passage, where a ladder stands when the levels differ.
            for (int y = low; y < high + ShaftRoute.HEADROOM; y++) {
                inside.add(BlockPos.asLong(this.endX, y, this.endZ));
            }
            // The passage's own last blocks stay open: nothing here may line them shut.
            LongSet passage = new LongOpenHashSet();
            for (int y = this.walkY; y < this.walkY + ShaftRoute.HEADROOM; y++) {
                passage.add(BlockPos.asLong(this.endX + this.arrival.dx(), y, this.endZ + this.arrival.dz()));
            }
            for (int[] column : corridor.subList(1, corridor.size())) {
                int rows = this.inStructure(column[0], level, column[1]) ? 2 : ShaftRoute.HEADROOM;
                for (int y = level; y < level + rows; y++) {
                    inside.add(BlockPos.asLong(column[0], y, column[1]));
                }
            }
            this.lineAround(inside, passage);
            for (long cell : inside) {
                int x = BlockPos.getX(cell);
                int y = BlockPos.getY(cell);
                int z = BlockPos.getZ(cell);
                if (!this.isOpen(x, y, z)) {
                    this.set(x, y, z, Blocks.AIR.defaultBlockState());
                }
            }
            for (int[] column : corridor) {
                if (!this.carries(column[0], level - 1, column[1]) && !(column[0] == this.endX && column[1] == this.endZ && level > this.walkY)) {
                    this.set(column[0], level - 1, column[1], JoinElement.this.style.floorAt(column[0], level - 1, column[1]));
                }
            }
            if (level != this.walkY) {
                this.raiseLadder(low, high);
            }
        }

        /**
         * Walls, floor and ceiling around the corridor. Outside the structure's boxes every block against it becomes
         * lining. Inside them only stone, earth and liquid do, so the structure's own blocks and its open rooms stay
         * as they are and no bare ground shows.
         */
        private void lineAround(LongSet inside, LongSet passage) {
            Long2IntOpenHashMap lining = new Long2IntOpenHashMap();
            for (long cell : inside) {
                int x = BlockPos.getX(cell);
                int y = BlockPos.getY(cell);
                int z = BlockPos.getZ(cell);
                boolean cellInStructure = this.inStructure(x, y, z);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            long beside = BlockPos.asLong(x + dx, y + dy, z + dz);
                            if (inside.contains(beside) || passage.contains(beside)) {
                                continue;
                            }
                            boolean whole = !cellInStructure && !this.inStructure(x + dx, y + dy, z + dz);
                            lining.put(beside, whole || lining.get(beside) == LINED_WHOLE ? LINED_WHOLE : LINED_WHERE_NATURAL);
                        }
                    }
                }
            }
            for (Long2IntMap.Entry entry : lining.long2IntEntrySet()) {
                int x = BlockPos.getX(entry.getLongKey());
                int y = BlockPos.getY(entry.getLongKey());
                int z = BlockPos.getZ(entry.getLongKey());
                boolean underfoot = inside.contains(BlockPos.asLong(x, y + 1, z));
                if (entry.getIntValue() != LINED_WHOLE) {
                    BlockState there = this.level.getBlockState(this.cursor.set(x, y, z));
                    boolean liquid = !there.getFluidState().isEmpty();
                    if (there.hasBlockEntity() || !liquid && (underfoot || !NaturalBlocks.isTerrain(there))) {
                        continue;
                    }
                }
                this.set(x, y, z, underfoot ? JoinElement.this.style.floorAt(x, y, z) : JoinElement.this.style.wallAt(x, y, z));
            }
        }

        /** A ladder in the passage's last column, on a wall to the side of the walking line. */
        private void raiseLadder(int low, int high) {
            Side wall = this.arrival.clockwise();
            int wallX = this.endX + wall.dx();
            int wallZ = this.endZ + wall.dz();
            Direction facing = ShaftStyle.direction(wall.opposite());
            for (int y = low; y <= high + 1; y++) {
                if (!this.level.getBlockState(this.cursor.set(wallX, y, wallZ)).isFaceSturdy(this.level, this.cursor, facing)) {
                    this.set(wallX, y, wallZ, JoinElement.this.style.wallAt(wallX, y, wallZ));
                }
                this.set(this.endX, y, this.endZ, JoinElement.this.style.ladderFacing(facing));
            }
        }

        private boolean inStructure(int x, int y, int z) {
            for (BoundingBox piece : JoinElement.this.pieces) {
                if (piece.isInside(x, y, z)) {
                    return true;
                }
            }
            return false;
        }

        private boolean isOpen(int x, int y, int z) {
            BlockState state = this.level.getBlockState(this.cursor.set(x, y, z));
            return state.getFluidState().isEmpty() && !state.hasBlockEntity() && state.getCollisionShape(this.level, this.cursor).isEmpty();
        }

        private boolean carries(int x, int y, int z) {
            BlockState state = this.level.getBlockState(this.cursor.set(x, y, z));
            return state.getFluidState().isEmpty() && !state.getCollisionShape(this.level, this.cursor).isEmpty();
        }

        private boolean holdsContents(int x, int y, int z) {
            return this.level.getBlockState(this.cursor.set(x, y, z)).hasBlockEntity();
        }

        /** Writes stay inside the join's chunk and one block around it, which the generating region always holds. */
        private void set(int x, int y, int z, BlockState state) {
            if (x < this.chunk.minX() - 1 || x > this.chunk.maxX() + 1 || z < this.chunk.minZ() - 1 || z > this.chunk.maxZ() + 1
                    || y <= this.level.getMinY() || y > this.level.getMaxY()) {
                return;
            }
            this.level.setBlock(this.cursor.set(x, y, z), state, Block.UPDATE_CLIENTS);
        }
    }

    /** The chunk a join works in: the one that holds the passage's end. */
    public static ChunkPos chunkOf(ShaftRoute route) {
        return new ChunkPos(route.endX() >> 4, route.endZ() >> 4);
    }
}
