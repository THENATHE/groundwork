package com.thenathe.groundwork.qa;

import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.api.SurfacePart;
import com.thenathe.groundwork.api.SurfaceParts;
import com.thenathe.groundwork.entrance.EntrancePlanner;
import com.thenathe.groundwork.entrance.Entrances;
import com.thenathe.groundwork.entrance.JoinElement;
import com.thenathe.groundwork.entrance.OnwardElement;
import com.thenathe.groundwork.entrance.ShaftElement;
import com.thenathe.groundwork.entrance.ShaftRoute;
import com.thenathe.groundwork.entrance.Side;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

/**
 * Survey of surface entrances: finds underground structures, records what was decided for each, generates the
 * entrance and walks it from the door down, block by block, to see whether a player reaches the structure.
 *
 * <p>{@code /gwqa entrances <structure> <count> <label>} writes one line per structure to
 * {@code groundwork-qa/<label>.jsonl} and two pictures per built entrance to {@code groundwork-qa/views}.
 */
public final class EntranceQa implements ModInitializer {
    private static final int SEARCH_SPACING_BLOCKS = 1200;
    private static final int MAX_WALKED = 400_000;
    /** A walk that reaches this many places inside the structure's own boxes has arrived in it. */
    private static final int ARRIVED_CELLS = 12;
    private static final int MAX_SAFE_FALL = 3;

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                Commands.literal("gwqa").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("entrances")
                                .then(Commands.argument("structure", IdentifierArgument.id())
                                        .then(Commands.argument("count", IntegerArgument.integer(1, 64))
                                                .then(Commands.argument("label", StringArgument.word())
                                                        .executes(context -> survey(context.getSource(),
                                                                IdentifierArgument.getId(context, "structure"),
                                                                IntegerArgument.getInteger(context, "count"),
                                                                StringArgument.getString(context, "label")))))))
                        .then(Commands.literal("designs")
                                .then(Commands.argument("label", StringArgument.word())
                                        .executes(context -> showDesigns(context.getSource(), StringArgument.getString(context, "label")))))));
    }

    /** Stands every entrance design on a lawn high in the air, 48 blocks apart, and draws each from two corners. */
    private static int showDesigns(CommandSourceStack source, String label) {
        ServerLevel level = source.getLevel();
        List<Identifier> designs = level.getStructureTemplateManager().listTemplates()
                .filter(id -> id.getNamespace().equals(Groundwork.MOD_ID) && id.getPath().startsWith("entrance/")).sorted().toList();
        int floor = 200;
        int index = 0;
        for (Identifier design : designs) {
            StructureTemplate template = level.getStructureTemplateManager().getOrEmpty(design);
            Vec3i size = template.getSize();
            BlockPos origin = new BlockPos(index++ * 48, floor, 0);
            for (int x = -8; x < size.getX() + 8; x++) {
                for (int z = -8; z < size.getZ() + 8; z++) {
                    level.setBlock(origin.offset(x, 0, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(origin.offset(x, -1, z), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            StructurePlaceSettings settings = new StructurePlaceSettings().addProcessor(JigsawReplacementProcessor.INSTANCE).setKnownShape(true);
            template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS);
            BlockPos centre = origin.offset(size.getX() / 2, Math.min(size.getY() / 3, 4), size.getZ() / 2);
            int reach = Math.max(size.getX(), size.getZ());
            String name = label + "_" + design.getPath().substring("entrance/".length()).replace('/', '_');
            double eyeY = floor + 5 + reach * 0.45;
            picture(level, centre.getX() + reach * 0.55 + 5, eyeY, centre.getZ() + reach * 0.85 + 7, centre, name + "_front");
            picture(level, centre.getX() - reach * 0.55 - 5, eyeY, centre.getZ() - reach * 0.85 - 7, centre, name + "_back");
            picture(level, centre.getX() + 0.5, floor + 2.7, centre.getZ() + size.getZ() / 2.0 + 0.5, centre.offset(0, -2, -size.getZ() / 2), name + "_inside");
            JsonObject line = new JsonObject();
            line.addProperty("design", design.toString());
            line.addProperty("size", size.getX() + "x" + size.getY() + "x" + size.getZ());
            line.addProperty("origin", origin.toShortString());
            writeLine(label, line);
        }
        writeLine(label + ".done", status(Identifier.fromNamespaceAndPath(Groundwork.MOD_ID, "entrance"), "finished"));
        source.sendSuccess(() -> Component.literal("Drew " + designs.size() + " designs"), false);
        return designs.size();
    }

    private static int survey(CommandSourceStack source, Identifier structureId, int count, String label) {
        ServerLevel level = source.getLevel();
        Optional<Holder.Reference<Structure>> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
                .get(ResourceKey.create(Registries.STRUCTURE, structureId));
        if (holder.isEmpty()) {
            source.sendFailure(Component.literal("Unknown structure " + structureId));
            writeLine(label + ".done", status(structureId, "unknown structure"));
            return 0;
        }
        Structure structure = holder.get().value();
        EntrancePlanner.Context context = new EntrancePlanner.Context(level.registryAccess(), level.getChunkSource().getGenerator(),
                level.getChunkSource().getGeneratorState(), level.getStructureTemplateManager(), level, level.dimension());
        int written = 0;
        for (BlockPos pos : locate(level, holder.get(), count)) {
            ChunkAccess startChunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS, true);
            StructureStart host = startChunk.getStartForStructure(structure);
            if (host == null) {
                continue;
            }
            JsonObject line = new JsonObject();
            line.addProperty("structure", structureId.toString());
            line.addProperty("startChunk", host.getChunkPos().toString());
            BoundingBox first = host.getPieces().getFirst().getBoundingBox();
            line.addProperty("firstPiece", first.toString());
            line.addProperty("firstPieceType", host.getPieces().getFirst().getClass().getSimpleName());
            line.addProperty("pieces", host.getPieces().size());

            long began = System.nanoTime();
            EntrancePlanner.Decision decision = EntrancePlanner.decide(host, context, Entrances.settings());
            line.addProperty("decideMicros", (System.nanoTime() - began) / 1000L);
            line.addProperty("outcome", decision.outcome() == null ? "not an entrance kind" : decision.outcome().name());
            Optional<SurfacePart> listed = SurfaceParts.of(level, structureId, host.getChunkPos());
            line.addProperty("listedByApi", listed.isPresent());
            if (decision.built() && listed.isPresent()) {
                SurfacePart part = listed.get();
                line.addProperty("sameAsDecidedAgain", part.equals(decision.part()));
                StructureStart entrance = startChunk.getStartForStructure(decision.start().getStructure());
                line.addProperty("startStored", entrance != null);
                if (entrance != null) {
                    describe(line, part, entrance, first);
                    walkAndPicture(level, line, part, entrance, host, label + "_" + written);
                }
            }
            writeLine(label, line);
            written++;
        }
        int total = written;
        source.sendSuccess(() -> Component.literal("Surveyed the entrances of " + total + " of " + structureId), false);
        writeLine(label + ".done", status(structureId, "done " + total));
        return written;
    }

    private static List<BlockPos> locate(ServerLevel level, Holder<Structure> holder, int count) {
        Set<Long> seen = new HashSet<>();
        List<BlockPos> found = new ArrayList<>();
        for (int ring = 0; ring < 10 && found.size() < count; ring++) {
            for (int dx = -ring; dx <= ring && found.size() < count; dx++) {
                for (int dz = -ring; dz <= ring && found.size() < count; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    BlockPos origin = new BlockPos(dx * SEARCH_SPACING_BLOCKS, 64, dz * SEARCH_SPACING_BLOCKS);
                    Pair<BlockPos, Holder<Structure>> result = level.getChunkSource().getGenerator()
                            .findNearestMapStructure(level, HolderSet.direct(holder), origin, 50, false);
                    if (result != null && seen.add(ChunkPos.pack(result.getFirst()))) {
                        found.add(result.getFirst());
                    }
                }
            }
        }
        return found;
    }

    private static void describe(JsonObject line, SurfacePart part, StructureStart entrance, BoundingBox first) {
        line.addProperty("design", part.design().toString());
        line.addProperty("door", part.door().toShortString());
        line.addProperty("doorFacing", part.doorFacing().getName());
        line.addProperty("bounds", part.bounds().toString());
        line.addProperty("size", part.bounds().getXSpan() + "x" + part.bounds().getYSpan() + "x" + part.bounds().getZSpan());
        for (StructurePiece piece : entrance.getPieces()) {
            if (piece instanceof PoolElementStructurePiece pooled && pooled.getElement() instanceof ShaftElement shaft) {
                ShaftRoute route = shaft.route();
                line.addProperty("well", route.wellX() + ", " + route.wellZ());
                line.addProperty("drop", route.topY() - route.walkY());
                line.addProperty("passage", route.passageLength());
                line.addProperty("arrival", route.arrival().name());
                line.addProperty("route", route.wellX() + " " + route.wellZ() + " " + route.topY() + " " + route.entry().name() + " " + route.walkY()
                        + " " + route.endX() + " " + route.endZ() + " " + route.cornerX() + " " + route.cornerZ());
                int centreX = (first.minX() + first.maxX()) >> 1;
                int centreZ = (first.minZ() + first.maxZ()) >> 1;
                line.addProperty("wellFromStructure", Math.max(Math.abs(route.wellX() - centreX), Math.abs(route.wellZ() - centreZ)));
                return;
            }
        }
    }

    private static void walkAndPicture(ServerLevel level, JsonObject line, SurfacePart part, StructureStart entrance, StructureStart host, String name) {
        BoundingBox area = entrance.getBoundingBox().inflatedBy(20);
        long began = System.nanoTime();
        for (int cx = area.minX() >> 4; cx <= area.maxX() >> 4; cx++) {
            for (int cz = area.minZ() >> 4; cz <= area.maxZ() >> 4; cz++) {
                level.getChunk(cx, cz);
            }
        }
        line.addProperty("generationMillis", (System.nanoTime() - began) / 1_000_000L);
        line.addProperty("chunksGenerated", ((area.maxX() >> 4) - (area.minX() >> 4) + 1) * ((area.maxZ() >> 4) - (area.minZ() >> 4) + 1));
        new Walk(level, part, entrance, host).report(line);
        ground(level, line, part);

        BlockPos door = part.door();
        Direction out = part.doorFacing();
        Direction side = out.getClockWise();
        BlockPos centre = part.bounds().getCenter();
        int reach = Math.max(part.bounds().getXSpan(), part.bounds().getZSpan());
        double frontX = centre.getX() + out.getStepX() * (reach + 10) + side.getStepX() * (reach / 2 + 6);
        double frontZ = centre.getZ() + out.getStepZ() * (reach + 10) + side.getStepZ() * (reach / 2 + 6);
        double backX = centre.getX() - out.getStepX() * (reach + 10) - side.getStepX() * (reach / 2 + 6);
        double backZ = centre.getZ() - out.getStepZ() * (reach + 10) - side.getStepZ() * (reach / 2 + 6);
        double eyeY = door.getY() + 8 + reach / 3.0;
        picture(level, frontX, eyeY, frontZ, centre, name + "_front");
        picture(level, backX, eyeY, backZ, centre, name + "_back");
        line.addProperty("views", name);
    }

    private static void picture(ServerLevel level, double eyeX, double eyeY, double eyeZ, BlockPos target, String name) {
        double dx = target.getX() + 0.5 - eyeX;
        double dy = target.getY() + 2.0 - eyeY;
        double dz = target.getZ() + 0.5 - eyeZ;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        try {
            ViewRenderer.render(level, eyeX, eyeY, eyeZ, yaw, pitch, Path.of("groundwork-qa", "views", name + ".png"));
        } catch (RuntimeException e) {
            Groundwork.LOGGER.warn("QA: could not draw {}", name, e);
        }
    }

    /** How the ground meets the building: the height of the ground just outside each wall against the floor. */
    private static void ground(ServerLevel level, JsonObject line, SurfacePart part) {
        BoundingBox bounds = part.bounds();
        int floor = part.door().getY();
        int highest = Integer.MIN_VALUE;
        int lowest = Integer.MAX_VALUE;
        String lowestAt = "";
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = bounds.minX() - 1; x <= bounds.maxX() + 1; x++) {
            for (int z = bounds.minZ() - 1; z <= bounds.maxZ() + 1; z++) {
                boolean rim = x < bounds.minX() || x > bounds.maxX() || z < bounds.minZ() || z > bounds.maxZ();
                if (!rim) {
                    continue;
                }
                int y = floor + 12;
                while (y > floor - 24 && !isGround(level, cursor.set(x, y, z))) {
                    y--;
                }
                int standing = y + 1 - floor;
                highest = Math.max(highest, standing);
                if (standing < lowest) {
                    lowest = standing;
                    // What lies over the lowest ground tells a pond or a cave mouth from a slope.
                    lowestAt = x + ", " + (y + 1) + ", " + z + " under "
                            + BuiltInRegistries.BLOCK.getKey(level.getBlockState(cursor.set(x, y + 1, z)).getBlock()).getPath();
                }
            }
        }
        line.addProperty("rimGroundHighest", highest);
        line.addProperty("rimGroundLowest", lowest);
        line.addProperty("rimLowestAt", lowestAt);
    }

    private static boolean isGround(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS) && !state.getCollisionShape(level, pos).isEmpty();
    }

    /** A flood from the door over every place a player can walk, climb or safely drop to. */
    private static final class Walk {
        private final ServerLevel level;
        private final SurfacePart part;
        private final List<BoundingBox> hostPieces = new ArrayList<>();
        private final BoundingBox hostFirst;
        private final BoundingBox limit;
        private final BoundingBox entranceBox;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private final List<OnwardElement> waysOn = new ArrayList<>();
        private BoundingBox joinBox;
        private ShaftRoute route;

        Walk(ServerLevel level, SurfacePart part, StructureStart entrance, StructureStart host) {
            this.level = level;
            this.part = part;
            for (StructurePiece piece : host.getPieces()) {
                this.hostPieces.add(piece.getBoundingBox());
            }
            this.hostFirst = host.getPieces().getFirst().getBoundingBox();
            this.entranceBox = entrance.getBoundingBox();
            this.limit = BoundingBox.encapsulating(entrance.getBoundingBox(), this.hostFirst).inflatedBy(3);
            for (StructurePiece piece : entrance.getPieces()) {
                if (piece instanceof PoolElementStructurePiece pooled && pooled.getElement() instanceof JoinElement) {
                    this.joinBox = piece.getBoundingBox();
                }
                if (piece instanceof PoolElementStructurePiece pooled && pooled.getElement() instanceof ShaftElement shaft) {
                    this.route = shaft.route();
                }
                if (piece instanceof PoolElementStructurePiece pooled && pooled.getElement() instanceof OnwardElement onward) {
                    this.waysOn.add(onward);
                }
            }
        }

        void report(JsonObject line) {
            BlockPos start = this.startOutsideDoor();
            if (start == null) {
                line.addProperty("walk", "nowhere to stand outside the door");
                line.addProperty("connected", false);
                return;
            }
            LongSet seen = new LongOpenHashSet();
            LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
            seen.add(start.asLong());
            queue.enqueue(start.asLong());
            int inStructure = 0;
            int inFirst = 0;
            int lowest = start.getY();
            long lowestCell = start.asLong();
            int darkest = 15;
            long darkestCell = start.asLong();
            long lightSum = 0;
            int lightCells = 0;
            while (!queue.isEmpty() && seen.size() < MAX_WALKED) {
                long cell = queue.dequeueLong();
                int x = BlockPos.getX(cell);
                int y = BlockPos.getY(cell);
                int z = BlockPos.getZ(cell);
                if (y < lowest) {
                    lowest = y;
                    lowestCell = cell;
                }
                // A way on runs inside the structure's boxes whether or not anything was built there, so it proves nothing.
                boolean structureCell = this.inHost(x, y, z) && !this.onWayOn(x, y, z);
                if (structureCell) {
                    inStructure++;
                    inFirst += this.hostFirst.isInside(x, y, z) ? 1 : 0;
                } else if (this.route != null && y < this.route.topY() - 1 && this.route.at(x, y, z).open()) {
                    int light = this.level.getBrightness(LightLayer.BLOCK, this.cursor.set(x, y, z));
                    if (light < darkest) {
                        darkest = light;
                        darkestCell = cell;
                    }
                    lightSum += light;
                    lightCells++;
                }
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    for (int dy = 1; dy >= -MAX_SAFE_FALL; dy--) {
                        if (this.canMove(x, y, z, direction, dy)) {
                            long next = BlockPos.asLong(x + direction.getStepX(), y + dy, z + direction.getStepZ());
                            if (seen.add(next)) {
                                queue.enqueue(next);
                            }
                            break;
                        }
                    }
                }
                for (int dy = -1; dy <= 1; dy += 2) {
                    if (this.climbable(x, y, z) || (dy < 0 && this.climbable(x, y - 1, z))) {
                        long next = BlockPos.asLong(x, y + dy, z);
                        if (this.limit.isInside(x, y + dy, z) && this.open(x, y + dy, z) && this.open(x, y + dy + 1, z) && seen.add(next)) {
                            queue.enqueue(next);
                        }
                    }
                }
            }
            if (this.route != null) {
                line.addProperty("overTheLastStretch", this.overTheLastStretch());
                line.add("stairDown", this.walkTheStair(true));
                line.add("stairUp", this.walkTheStair(false));
            }
            line.addProperty("walkedCells", seen.size());
            line.addProperty("reachedInStructure", inStructure);
            line.addProperty("reachedInFirstPiece", inFirst);
            line.addProperty("lowestReached", lowest);
            line.addProperty("connected", inStructure >= ARRIVED_CELLS);
            if (inStructure < ARRIVED_CELLS) {
                line.add("whereTheWalkEnded", this.blocksAround(BlockPos.of(lowestCell)));
            }
            if (lightCells > 0) {
                line.addProperty("darkestBlockLight", darkest);
                line.addProperty("darkestAt", BlockPos.of(darkestCell).toShortString());
                if (darkest < 8) {
                    line.add("aroundTheDarkSpot", this.blocksAround(BlockPos.of(darkestCell).above(1)));
                }
                line.addProperty("meanBlockLight", Math.round(10.0 * lightSum / lightCells) / 10.0);
            }
        }

        /**
         * Takes a player's box down or up the stair along the middle of its steps, a tenth of a block at a time, against
         * the blocks' real collision shapes: no jumping (a rise of more than 0.6 stops the walk), and every drop is noted.
         */
        private JsonObject walkTheStair(boolean down) {
            List<double[]> line = new ArrayList<>();
            int cells = 2 * (this.route.topY() + 1 - this.route.walkY()) + 2;
            // The stair is stepped onto from the building's floor on the well's entry side.
            line.add(new double[] {this.route.wellX() + 2 * this.route.entry().dx() + 0.5, this.route.wellZ() + 2 * this.route.entry().dz() + 0.5});
            for (int position = 0; position < cells; position++) {
                int ring = Math.floorMod(position, 8);
                Side at = Side.values()[(this.route.entry().ordinal() + ring / 2) & 3];
                Side next = at.clockwise();
                line.add(new double[] {this.route.wellX() + at.dx() + (ring % 2 == 1 ? next.dx() : 0) + 0.5,
                        this.route.wellZ() + at.dz() + (ring % 2 == 1 ? next.dz() : 0) + 0.5});
            }
            JsonObject result = new JsonObject();
            double feet = this.route.topY() + 1;
            if (!down) {
                // Find the foot of the stair first, then turn round there.
                double[] foot = this.follow(line, feet, true, new JsonObject());
                if (foot == null) {
                    result.addProperty("ok", false);
                    return result;
                }
                line = new ArrayList<>(line.subList(0, (int) foot[0] + 1)).reversed();
                feet = foot[1];
            }
            double[] end = this.follow(line, feet, down, result);
            result.addProperty("ok", end != null && (down ? end[1] <= this.route.walkY() + 0.01 : end[1] >= this.route.topY() + 0.99));
            return result;
        }

        /** Returns the index of the point where the walk ended and the height of the feet there, or null when it was stopped. */
        @org.jspecify.annotations.Nullable
        private double[] follow(List<double[]> line, double feet, boolean toTheFloor, JsonObject result) {
            double largestRise = 0.0;
            double largestDrop = 0.0;
            double walked = 0.0;
            int reached = 0;
            for (int i = 1; i < line.size(); i++) {
                double[] from = line.get(i - 1);
                double[] to = line.get(i);
                for (int tenth = 1; tenth <= 10; tenth++) {
                    double x = from[0] + (to[0] - from[0]) * tenth / 10.0;
                    double z = from[1] + (to[1] - from[1]) * tenth / 10.0;
                    double stood = Double.NaN;
                    for (double y = feet + 0.625; y >= feet - 1.5; y -= 0.0625) {
                        if (this.level.noCollision(player(x, y, z)) && !this.level.noCollision(player(x, y - 0.0625, z))) {
                            stood = y;
                            break;
                        }
                    }
                    if (Double.isNaN(stood)) {
                        result.addProperty("stoppedAt", String.format("%.1f, %.2f, %.1f", x, feet, z));
                        result.add("aroundTheStop", this.blocksAround(BlockPos.containing(x, feet + 1.0, z)));
                        return null;
                    }
                    largestRise = Math.max(largestRise, stood - feet);
                    largestDrop = Math.max(largestDrop, feet - stood);
                    feet = stood;
                    walked += 0.1;
                }
                reached = i;
                if (toTheFloor && feet <= this.route.walkY() + 0.01) {
                    break;
                }
            }
            result.addProperty("largestRise", largestRise);
            result.addProperty("largestDrop", largestDrop);
            result.addProperty("blocksWalked", Math.round(walked));
            return new double[] {reached, feet};
        }

        private static AABB player(double x, double y, double z) {
            return new AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
        }

        /** The blocks over the walking line around the passage's end, from eight before it to eight past it: head row, then ceiling. */
        private String overTheLastStretch() {
            StringBuilder rows = new StringBuilder();
            for (int up = ShaftRoute.HEADROOM - 1; up <= ShaftRoute.HEADROOM; up++) {
                for (int along = 8; along >= -8; along--) {
                    int x = this.route.endX() + this.route.arrival().dx() * along;
                    int z = this.route.endZ() + this.route.arrival().dz() * along;
                    BlockState state = this.level.getBlockState(this.cursor.set(x, this.route.walkY() + up, z));
                    rows.append(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()).append(along == 0 ? " | " : " ");
                }
                rows.append("/ ");
            }
            return rows.toString();
        }

        private boolean onWayOn(int x, int y, int z) {
            for (OnwardElement way : this.waysOn) {
                if (way.walks(x, y, z) || way.walks(x, y - 1, z) || way.walks(x, y + 1, z)) {
                    return true;
                }
            }
            return false;
        }

        /** The blocks around a place, row by row from two above to two below, for finding out what stopped a walk. */
        private JsonObject blocksAround(BlockPos centre) {
            JsonObject rows = new JsonObject();
            rows.addProperty("at", centre.toShortString());
            for (int y = centre.getY() + 2; y >= centre.getY() - 2; y--) {
                StringBuilder row = new StringBuilder();
                for (int z = centre.getZ() - 3; z <= centre.getZ() + 3; z++) {
                    for (int x = centre.getX() - 3; x <= centre.getX() + 3; x++) {
                        BlockState state = this.level.getBlockState(this.cursor.set(x, y, z));
                        row.append(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()).append(x == centre.getX() + 3 ? " / " : " ");
                    }
                }
                rows.addProperty("y" + y, row.toString());
            }
            return rows;
        }

        private BlockPos startOutsideDoor() {
            // The block outside the door, or the doorway itself where the ground outside is not level with it.
            for (BlockPos from : List.of(this.part.approach(), this.part.door())) {
                for (int dy = 0; dy <= 4; dy++) {
                    for (int sign = -1; sign <= 1; sign += 2) {
                        BlockPos candidate = from.above(dy * sign);
                        if (this.canStand(candidate.getX(), candidate.getY(), candidate.getZ())) {
                            return candidate;
                        }
                    }
                }
            }
            return null;
        }

        private boolean canMove(int x, int y, int z, Direction direction, int dy) {
            int nextX = x + direction.getStepX();
            int nextZ = z + direction.getStepZ();
            int nextY = y + dy;
            if (!this.limit.isInside(nextX, nextY, nextZ) || !this.canStand(nextX, nextY, nextZ)) {
                return false;
            }
            if (dy > 0) {
                return this.open(x, y + 2, z);
            }
            // Walking off an edge: the column walked into has to be open from head height down to the landing place.
            for (int row = nextY + 2; row <= y + 1; row++) {
                if (!this.open(nextX, row, nextZ)) {
                    return false;
                }
            }
            return true;
        }

        private boolean canStand(int x, int y, int z) {
            if (!this.open(x, y, z) || !this.open(x, y + 1, z)) {
                return false;
            }
            BlockState below = this.level.getBlockState(this.cursor.set(x, y - 1, z));
            return this.climbable(x, y, z) || below.getFluidState().isEmpty() && !below.getCollisionShape(this.level, this.cursor).isEmpty();
        }

        private boolean open(int x, int y, int z) {
            BlockState state = this.level.getBlockState(this.cursor.set(x, y, z));
            if (!state.getFluidState().isEmpty()) {
                return false;
            }
            return state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.CLIMBABLE) || state.getCollisionShape(this.level, this.cursor).isEmpty();
        }

        private boolean climbable(int x, int y, int z) {
            return this.level.getBlockState(this.cursor.set(x, y, z)).is(BlockTags.CLIMBABLE);
        }

        private boolean inHost(int x, int y, int z) {
            for (BoundingBox piece : this.hostPieces) {
                if (piece.isInside(x, y, z)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static JsonObject status(Identifier structure, String message) {
        JsonObject line = new JsonObject();
        line.addProperty("structure", structure.toString());
        line.addProperty("status", message);
        return line;
    }

    private static void writeLine(String label, JsonObject line) {
        Path file = Path.of("groundwork-qa", label + ".jsonl");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            Groundwork.LOGGER.warn("QA: could not write {}", file, e);
        }
    }
}
