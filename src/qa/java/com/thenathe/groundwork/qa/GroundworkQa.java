package com.thenathe.groundwork.qa;

import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.thenathe.groundwork.GenerationTimer;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.mixin.StructureTemplateAccess;
import com.thenathe.groundwork.structure.BlockTraits;
import com.thenathe.groundwork.structure.GroundFloor;
import com.thenathe.groundwork.structure.PieceAnatomy;
import com.thenathe.groundwork.structure.PieceTemplate;
import com.thenathe.groundwork.structure.StructureProfile;
import com.thenathe.groundwork.structure.StructureProfiles;
import com.thenathe.groundwork.terrain.ColumnShape;
import com.thenathe.groundwork.terrain.NaturalHeights;
import com.thenathe.groundwork.terrain.Rect;
import com.thenathe.groundwork.terrain.StructureShape;
import com.thenathe.groundwork.terrain.TerrainShape;
import com.thenathe.groundwork.terrain.TerrainShaper;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Development-only survey commands. {@code /gwqa survey <structure> <count> <label>} finds structures, generates the
 * chunks around them and writes one JSON line per structure to {@code groundwork-qa/<label>.jsonl}: how many contact
 * cells float over air, sit over water, and how steep the terrain is two blocks outside each grounded piece.
 * {@code /gwqa timegen <chunkX> <chunkZ> <radius> <label>} times generating a square of chunks.
 */
public final class GroundworkQa implements ModInitializer {
    private static final int SEARCH_SPACING_BLOCKS = 1600;
    /** How far around a building's box the ground is read for steps. */
    private static final int EDGE_BAND = 8;
    /** Natural cliffs are counted this far around a building, from this far outside its box, and at this height. */
    private static final int CLIFF_BAND = 16;
    private static final int CLIFF_CLEAR = 3;
    private static final int CLIFF_HEIGHT = 4;
    private static final int MAX_GAP_SCAN = 40;
    private static final int CLIFF = 4;

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                Commands.literal("gwqa").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("survey")
                                .then(Commands.argument("structure", IdentifierArgument.id())
                                        .then(Commands.argument("count", IntegerArgument.integer(1, 64))
                                                .then(Commands.argument("label", StringArgument.word())
                                                        .executes(context -> survey(context.getSource(),
                                                                IdentifierArgument.getId(context, "structure").toString(),
                                                                IntegerArgument.getInteger(context, "count"),
                                                                StringArgument.getString(context, "label")))))))
                        .then(Commands.literal("cutaway")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("y", IntegerArgument.integer())
                                                .then(Commands.argument("z", IntegerArgument.integer())
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> cutaway(context.getSource(),
                                                                        IntegerArgument.getInteger(context, "x"),
                                                                        IntegerArgument.getInteger(context, "y"),
                                                                        IntegerArgument.getInteger(context, "z"),
                                                                        StringArgument.getString(context, "label"))))))))
                        .then(Commands.literal("closeup")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("y", IntegerArgument.integer())
                                                .then(Commands.argument("z", IntegerArgument.integer())
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> {
                                                                    ServerLevel level = context.getSource().getLevel();
                                                                    int x = IntegerArgument.getInteger(context, "x");
                                                                    int y = IntegerArgument.getInteger(context, "y");
                                                                    int z = IntegerArgument.getInteger(context, "z");
                                                                    String label = StringArgument.getString(context, "label");
                                                                    for (int cx = (x - 16) >> 4; cx <= (x + 16) >> 4; cx++) {
                                                                        for (int cz = (z - 16) >> 4; cz <= (z + 16) >> 4; cz++) {
                                                                            level.getChunk(cx, cz);
                                                                        }
                                                                    }
                                                                    SliceRenderer.renderWindow(level, x, y, z, Path.of("groundwork-qa", "cutaways", label + ".png"), 10, 9, 6, 18);
                                                                    JsonObject line = new JsonObject();
                                                                    line.addProperty("cutaway", label);
                                                                    writeLine("cutaway", line);
                                                                    return 1;
                                                                }))))))
                        .then(Commands.literal("blocks")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("y", IntegerArgument.integer())
                                                .then(Commands.argument("z", IntegerArgument.integer())
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> {
                                                                    ServerLevel level = context.getSource().getLevel();
                                                                    int x = IntegerArgument.getInteger(context, "x");
                                                                    int y = IntegerArgument.getInteger(context, "y");
                                                                    int z = IntegerArgument.getInteger(context, "z");
                                                                    StringBuilder text = new StringBuilder();
                                                                    for (int dy = 3; dy >= -3; dy--) {
                                                                        for (int dx = -3; dx <= 3; dx++) {
                                                                            text.append(level.getBlockState(new BlockPos(x + dx, y + dy, z))).append(dx == 3 ? "\n" : " | ");
                                                                        }
                                                                    }
                                                                    JsonObject line = new JsonObject();
                                                                    line.addProperty("blocks", text.toString());
                                                                    writeLine(StringArgument.getString(context, "label"), line);
                                                                    return 1;
                                                                }))))))
                        .then(Commands.literal("area")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("y", IntegerArgument.integer())
                                                .then(Commands.argument("z", IntegerArgument.integer())
                                                        .then(Commands.argument("half", IntegerArgument.integer(8, 160))
                                                                .then(Commands.argument("label", StringArgument.word())
                                                                        .executes(context -> {
                                                                            // A map and two sections of any area, for layouts too large for one survey box.
                                                                            ServerLevel level = context.getSource().getLevel();
                                                                            int x = IntegerArgument.getInteger(context, "x");
                                                                            int y = IntegerArgument.getInteger(context, "y");
                                                                            int z = IntegerArgument.getInteger(context, "z");
                                                                            int half = IntegerArgument.getInteger(context, "half");
                                                                            String label = StringArgument.getString(context, "label");
                                                                            for (int cx = (x - half - 20) >> 4; cx <= (x + half + 20) >> 4; cx++) {
                                                                                for (int cz = (z - half - 20) >> 4; cz <= (z + half + 20) >> 4; cz++) {
                                                                                    level.getChunk(cx, cz);
                                                                                }
                                                                            }
                                                                            SliceRenderer.render(level, new BoundingBox(x - half, y - 16, z - half, x + half, y + 16, z + half),
                                                                                    Path.of("groundwork-qa", "cutaways", label + ".png"));
                                                                            JsonObject line = new JsonObject();
                                                                            line.addProperty("cutaway", label);
                                                                            writeLine("cutaway", line);
                                                                            return 1;
                                                                        })))))))
                        .then(Commands.literal("surface")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("z", IntegerArgument.integer())
                                                .then(Commands.argument("half", IntegerArgument.integer(0, 64))
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> {
                                                                    // Counts the top blocks in a square, to check paths and ground blocks. The hash takes
                                                                    // in every whole opaque block from y 40 to y 140, with its place, so two
                                                                    // runs of a seed can be told to be the same block for block. Plants, snow and fluids are
                                                                    // left out: they go on changing after generation.
                                                                    ServerLevel level = context.getSource().getLevel();
                                                                    int x = IntegerArgument.getInteger(context, "x");
                                                                    int z = IntegerArgument.getInteger(context, "z");
                                                                    int half = IntegerArgument.getInteger(context, "half");
                                                                    java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
                                                                    java.util.zip.CRC32 digest = new java.util.zip.CRC32();
                                                                    BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                                                                    for (int bx = x - half; bx <= x + half; bx++) {
                                                                        for (int bz = z - half; bz <= z + half; bz++) {
                                                                            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) - 1;
                                                                            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(cursor.set(bx, top, bz)).getBlock()).toString();
                                                                            counts.merge(id, 1, Integer::sum);
                                                                            for (int by = 140; by >= 40; by--) {
                                                                                net.minecraft.world.level.block.state.BlockState there = level.getBlockState(cursor.set(bx, by, bz));
                                                                                if (there.isSolidRender()) {
                                                                                    for (int part : new int[] {bx, by, bz, net.minecraft.world.level.block.Block.getId(there)}) {
                                                                                        digest.update(java.nio.ByteBuffer.allocate(4).putInt(part).array());
                                                                                    }
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                    JsonObject line = new JsonObject();
                                                                    line.addProperty("counts", counts.toString());
                                                                    line.addProperty("hash", Long.toHexString(digest.getValue()));
                                                                    writeLine(StringArgument.getString(context, "label"), line);
                                                                    return 1;
                                                                }))))))
                        .then(Commands.literal("heights")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("z", IntegerArgument.integer())
                                                .then(Commands.argument("half", IntegerArgument.integer(0, 160))
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> {
                                                                    // Writes the top block of every column in a square, for height and wall analysis.
                                                                    ServerLevel level = context.getSource().getLevel();
                                                                    int x = IntegerArgument.getInteger(context, "x");
                                                                    int z = IntegerArgument.getInteger(context, "z");
                                                                    int half = IntegerArgument.getInteger(context, "half");
                                                                    StringBuilder text = new StringBuilder();
                                                                    BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                                                                    for (int cx = (x - half) >> 4; cx <= (x + half) >> 4; cx++) {
                                                                        for (int cz = (z - half) >> 4; cz <= (z + half) >> 4; cz++) {
                                                                            level.getChunk(cx, cz);
                                                                        }
                                                                    }
                                                                    for (int bz = z - half; bz <= z + half; bz++) {
                                                                        for (int bx = x - half; bx <= x + half; bx++) {
                                                                            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) - 1;
                                                                            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(cursor.set(bx, top, bz));
                                                                            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
                                                                            text.append(bx).append(' ').append(bz).append(' ').append(top).append(' ').append(id).append('\n');
                                                                        }
                                                                    }
                                                                    try {
                                                                        Path file = Path.of("groundwork-qa", "heights", StringArgument.getString(context, "label") + ".txt");
                                                                        java.nio.file.Files.createDirectories(file.getParent());
                                                                        java.nio.file.Files.writeString(file, text);
                                                                    } catch (java.io.IOException e) {
                                                                        throw new IllegalStateException(e);
                                                                    }
                                                                    return 1;
                                                                }))))))
                        .then(Commands.literal("view")
                                .then(Commands.argument("x", DoubleArgument.doubleArg())
                                        .then(Commands.argument("y", DoubleArgument.doubleArg())
                                                .then(Commands.argument("z", DoubleArgument.doubleArg())
                                                        .then(Commands.argument("yaw", FloatArgument.floatArg())
                                                                .then(Commands.argument("pitch", FloatArgument.floatArg())
                                                                        .then(Commands.argument("label", StringArgument.word())
                                                                                .executes(context -> {
                                                                                    // A perspective view drawn on the server, for when no game client can run.
                                                                                    ServerLevel level = context.getSource().getLevel();
                                                                                    double x = DoubleArgument.getDouble(context, "x");
                                                                                    double z = DoubleArgument.getDouble(context, "z");
                                                                                    for (int cx = ((int) x - 224) >> 4; cx <= ((int) x + 224) >> 4; cx++) {
                                                                                        for (int cz = ((int) z - 224) >> 4; cz <= ((int) z + 224) >> 4; cz++) {
                                                                                            level.getChunk(cx, cz);
                                                                                        }
                                                                                    }
                                                                                    String label = StringArgument.getString(context, "label");
                                                                                    ViewRenderer.render(level, x, DoubleArgument.getDouble(context, "y") + 1.62, z,
                                                                                            FloatArgument.getFloat(context, "yaw"), FloatArgument.getFloat(context, "pitch"),
                                                                                            Path.of("groundwork-qa", "views", label + ".png"));
                                                                                    JsonObject line = new JsonObject();
                                                                                    line.addProperty("view", label);
                                                                                    writeLine("cutaway", line);
                                                                                    return 1;
                                                                                }))))))))
                        .then(Commands.literal("rims")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("z", IntegerArgument.integer())
                                                .then(Commands.argument("half", IntegerArgument.integer(0, 160))
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> rims(context.getSource(),
                                                                        IntegerArgument.getInteger(context, "x"),
                                                                        IntegerArgument.getInteger(context, "z"),
                                                                        IntegerArgument.getInteger(context, "half"),
                                                                        StringArgument.getString(context, "label"))))))))
                        .then(Commands.literal("shape")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("z", IntegerArgument.integer())
                                                .then(Commands.argument("half", IntegerArgument.integer(0, 48))
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> shape(context.getSource(),
                                                                        IntegerArgument.getInteger(context, "x"),
                                                                        IntegerArgument.getInteger(context, "z"),
                                                                        IntegerArgument.getInteger(context, "half"),
                                                                        StringArgument.getString(context, "label"))))))))
                        .then(Commands.literal("pieces")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("z", IntegerArgument.integer())
                                                .then(Commands.argument("half", IntegerArgument.integer(0, 160))
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> pieces(context.getSource(),
                                                                        IntegerArgument.getInteger(context, "x"),
                                                                        IntegerArgument.getInteger(context, "z"),
                                                                        IntegerArgument.getInteger(context, "half"),
                                                                        StringArgument.getString(context, "label"))))))))
                        .then(Commands.literal("templates")
                                .then(Commands.argument("label", StringArgument.word())
                                        .executes(context -> TemplateSurvey.run(context.getSource(), StringArgument.getString(context, "label")))))
                        .then(Commands.literal("starts")
                                .then(Commands.argument("structure", IdentifierArgument.id())
                                        .then(Commands.argument("count", IntegerArgument.integer(1, 64))
                                                .then(Commands.argument("label", StringArgument.word())
                                                        .executes(context -> WorldFacts.starts(context.getSource(),
                                                                IdentifierArgument.getId(context, "structure"),
                                                                IntegerArgument.getInteger(context, "count"),
                                                                StringArgument.getString(context, "label")))))))
                        .then(Commands.literal("blockuse")
                                .then(Commands.argument("label", StringArgument.word())
                                        .executes(context -> WorldFacts.blockUse(context.getSource(), StringArgument.getString(context, "label")))))
                        .then(Commands.literal("floor")
                                .then(Commands.argument("label", StringArgument.word())
                                        .executes(context -> WorldFacts.floor(context.getSource(), StringArgument.getString(context, "label")))))
                        .then(Commands.literal("list")
                                .then(Commands.argument("label", StringArgument.word())
                                        .executes(context -> listStructures(context.getSource(), StringArgument.getString(context, "label")))))
                        .then(Commands.literal("timing")
                                .then(Commands.argument("label", StringArgument.word())
                                        .executes(context -> {
                                            // The timer's totals at this moment; the log only has them every half minute.
                                            JsonObject line = new JsonObject();
                                            line.addProperty("timing", com.thenathe.groundwork.GenerationTimer.summary());
                                            writeLine(StringArgument.getString(context, "label"), line);
                                            return 1;
                                        })))
                        .then(Commands.literal("heightcheck")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("z", IntegerArgument.integer())
                                                .then(Commands.argument("label", StringArgument.word())
                                                        .executes(context -> heightCheck(context.getSource(),
                                                                IntegerArgument.getInteger(context, "x"),
                                                                IntegerArgument.getInteger(context, "z"),
                                                                StringArgument.getString(context, "label")))))))
                        .then(Commands.literal("timegen")
                                .then(Commands.argument("x", IntegerArgument.integer())
                                        .then(Commands.argument("z", IntegerArgument.integer())
                                                .then(Commands.argument("radius", IntegerArgument.integer(1, 64))
                                                        .then(Commands.argument("label", StringArgument.word())
                                                                .executes(context -> timeGeneration(context.getSource(),
                                                                        IntegerArgument.getInteger(context, "x"),
                                                                        IntegerArgument.getInteger(context, "z"),
                                                                        IntegerArgument.getInteger(context, "radius"),
                                                                        StringArgument.getString(context, "label"))))))))));
    }

    /** Writes every structure the world knows that Groundwork could shape, with whether it is tagged as a village. */
    private static int listStructures(CommandSourceStack source, String label) {
        Registry<Structure> registry = source.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE);
        int written = 0;
        for (Identifier id : new java.util.TreeSet<>(registry.keySet())) {
            Structure structure = registry.getValue(id);
            if (structure == null || structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
                continue;
            }
            JsonObject line = new JsonObject();
            line.addProperty("structure", id.toString());
            line.addProperty("village", registry.wrapAsHolder(structure).is(net.minecraft.tags.StructureTags.VILLAGE));
            line.addProperty("adaptation", structure.terrainAdaptation().getSerializedName());
            line.addProperty("kind", structure.getClass().getSimpleName());
            writeLine(label, line);
            written++;
        }
        return written;
    }

    private static int survey(CommandSourceStack source, String structureId, int count, String label) {
        ServerLevel level = source.getLevel();
        Identifier id = Identifier.tryParse(structureId);
        Optional<Holder.Reference<Structure>> holder = id == null ? Optional.empty()
                : level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(ResourceKey.create(Registries.STRUCTURE, id));
        if (holder.isEmpty()) {
            source.sendFailure(Component.literal("Unknown structure " + structureId));
            writeLine(label, failure(structureId, "unknown structure"));
            return 0;
        }
        Set<Long> seen = new HashSet<>();
        List<BlockPos> found = new ArrayList<>();
        int ring = 0;
        while (found.size() < count && ring < 8) {
            for (int dx = -ring; dx <= ring && found.size() < count; dx++) {
                for (int dz = -ring; dz <= ring && found.size() < count; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    BlockPos origin = new BlockPos(dx * SEARCH_SPACING_BLOCKS, 64, dz * SEARCH_SPACING_BLOCKS);
                    Pair<BlockPos, Holder<Structure>> result = level.getChunkSource().getGenerator()
                            .findNearestMapStructure(level, HolderSet.direct(holder.get()), origin, 50, false);
                    if (result != null && seen.add(ChunkPos.pack(result.getFirst()))) {
                        found.add(result.getFirst());
                    }
                }
            }
            ring++;
        }
        int written = 0;
        for (BlockPos pos : found) {
            ChunkAccess startChunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS, true);
            StructureStart start = startChunk.getStartForStructure(holder.get().value());
            if (start == null) {
                continue;
            }
            BoundingBox box = start.getBoundingBox().inflatedBy(24);
            long began = System.nanoTime();
            for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
                for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                    level.getChunk(cx, cz);
                }
            }
            long generationMillis = (System.nanoTime() - began) / 1_000_000L;
            // The start chunk may have been saved and reloaded while its neighbours generated; use the live start.
            StructureStart live = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4).getStartForStructure(holder.get().value());
            if (live != null) {
                start = live;
            }
            BoundingBox placedBox = placedBox(level, start);
            JsonObject line = measure(level, structureId, start, placedBox);
            line.add("spacing", spacing(start));
            line.addProperty("generationMillis", generationMillis);
            String picture = label + "_" + written + ".png";
            try {
                SliceRenderer.render(level, placedBox, Path.of("groundwork-qa", "renders", picture));
                line.addProperty("render", picture);
            } catch (RuntimeException e) {
                line.addProperty("render", "failed: " + e.getMessage());
            }
            writeLine(label, line);
            StringBuilder buildings = new StringBuilder();
            measureBuildings(level, NaturalHeights.of(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level), start, null, buildings);
            appendText(label + ".buildings", buildings.toString());
            written++;
        }
        int total = written;
        source.sendSuccess(() -> Component.literal("Surveyed " + total + " of " + structureId), false);
        writeLine(label + ".done", failure(structureId, "done " + total));
        return written;
    }

    /** The start's box at the height it was really placed, for structures that pick their height while placing. */
    private static BoundingBox placedBox(ServerLevel level, StructureStart start) {
        BoundingBox placed = null;
        for (StructurePiece piece : start.getPieces()) {
            PieceTemplate template = PieceTemplate.of(piece);
            if (template == null || template.fixedAtStart() || template.anatomy().isEmpty()) {
                return start.getBoundingBox();
            }
            int offset = placedOffset(level, template);
            BoundingBox box = template.template().getBoundingBox(template.origin().offset(0, offset == Integer.MIN_VALUE ? 0 : offset, 0),
                    template.rotation(), template.pivot(), template.mirror());
            placed = placed == null ? box : BoundingBox.encapsulating(placed, box);
        }
        return placed == null ? start.getBoundingBox() : placed;
    }

    private static JsonObject measure(ServerLevel level, String structureId, StructureStart start, BoundingBox placedBox) {
        NaturalHeights heights = NaturalHeights.of(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        StructureProfile profile = StructureProfiles.get(start, Groundwork.settings(), level.registryAccess(), heights);
        int contactCells = 0;
        int floating = 0;
        int overWater = 0;
        int gapSum = 0;
        int maxGap = 0;
        int[] worstGap = null;
        int[] worstWater = null;
        int worstWaterDepth = 0;
        int ringSamples = 0;
        int ringCliffs = 0;
        int ringBuried = 0;
        double ringAbsSum = 0.0;
        List<BoundingBox> pieceBoxes = start.getPieces().stream().map(StructurePiece::getBoundingBox).toList();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (StructurePiece piece : start.getPieces()) {
            PieceTemplate template = PieceTemplate.of(piece);
            if (template == null || !template.rigid() || !template.anatomy().wantsLevelGround()) {
                continue;
            }
            PieceAnatomy anatomy = template.anatomy();
            int offset = template.fixedAtStart() ? 0 : placedOffset(level, template);
            if (offset == Integer.MIN_VALUE) {
                continue;
            }
            int contactY = template.restY() + offset;
            for (PieceAnatomy.FloorRun run : anatomy.restRuns()) {
                for (int localX = run.firstX(); localX <= run.lastX(); localX++) {
                    BlockPos world = template.toWorld(localX, anatomy.restRow(), run.z());
                    BlockState floor = level.getBlockState(cursor.set(world.getX(), contactY, world.getZ()));
                    if (floor.isAir() || !floor.getFluidState().isEmpty()) {
                        continue;
                    }
                    contactCells++;
                    int gap = 0;
                    boolean water = false;
                    for (int y = contactY - 1; y >= Math.max(level.getMinY(), contactY - MAX_GAP_SCAN); y--) {
                        BlockState below = level.getBlockState(cursor.setY(y));
                        if (!below.getFluidState().isEmpty()) {
                            water = true;
                            break;
                        }
                        if (!(below.isAir() || below.canBeReplaced())) {
                            break;
                        }
                        gap++;
                    }
                    if (water) {
                        overWater++;
                        int depth = 0;
                        for (int y = contactY - 1; y >= Math.max(level.getMinY(), contactY - MAX_GAP_SCAN)
                                && !level.getFluidState(cursor.setY(y)).isEmpty(); y--) {
                            depth++;
                        }
                        if (depth > worstWaterDepth) {
                            worstWaterDepth = depth;
                            worstWater = new int[]{world.getX(), contactY, world.getZ()};
                        }
                    } else if (gap > 0) {
                        floating++;
                        gapSum += gap;
                        if (gap > maxGap) {
                            worstGap = new int[]{world.getX(), contactY, world.getZ()};
                        }
                        maxGap = Math.max(maxGap, gap);
                    }
                }
            }
            BoundingBox box = piece.getBoundingBox();
            int groundTop = template.groundTopY() + offset;
            for (int[] column : ring(box, 2)) {
                if (insideAny(pieceBoxes, column[0], column[1], 1)) {
                    continue;
                }
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column[0], column[1]) - 1;
                int difference = top - groundTop;
                ringSamples++;
                ringAbsSum += Math.abs(difference);
                if (Math.abs(difference) >= CLIFF) {
                    ringCliffs++;
                }
                if (difference >= 3) {
                    ringBuried++;
                }
            }
        }
        // Groundwork must never fill water: count every fluid block around the structure for an exact before/after check.
        BoundingBox startBox = start.getBoundingBox();
        int seaLevel = level.getSeaLevel();
        // A region that is identical in every run, so fluid counts compare exactly.
        BoundingBox around = new BoundingBox(startBox.minX() - 8, Math.min(startBox.minY(), seaLevel - 64), startBox.minZ() - 8,
                startBox.maxX() + 8, Math.max(startBox.maxY(), seaLevel + 32), startBox.maxZ() + 8);
        int fluidBlocks = 0;
        StringBuilder fluidList = new StringBuilder();
        for (int x = around.minX(); x <= around.maxX(); x++) {
            for (int z = around.minZ(); z <= around.maxZ(); z++) {
                for (int y = Math.max(level.getMinY(), around.minY()); y <= Math.min(level.getMaxY(), around.maxY()); y++) {
                    if (!level.getFluidState(cursor.set(x, y, z)).isEmpty()) {
                        fluidBlocks++;
                        fluidList.append(x).append(' ').append(y).append(' ').append(z).append('\n');
                    }
                }
            }
        }
        try {
            Path fluids = Path.of("groundwork-qa", "fluids", structureId.replace(':', '_') + "_" + around.getCenter().getX() + "_" + around.getCenter().getZ() + ".txt");
            Files.createDirectories(fluids.getParent());
            Files.writeString(fluids, fluidList, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Groundwork.LOGGER.warn("QA: could not write the fluid list", e);
        }
        JsonObject line = new JsonObject();
        line.addProperty("fluidBlocks", fluidBlocks);
        line.addProperty("structure", structureId);
        line.addProperty("x", start.getBoundingBox().getCenter().getX());
        line.addProperty("z", start.getBoundingBox().getCenter().getZ());
        line.addProperty("role", profile.role().name());
        line.addProperty("reason", profile.reason());
        line.addProperty("terrain", profile.terrain());
        line.addProperty("contactCells", contactCells);
        line.addProperty("floatingCells", floating);
        line.addProperty("overWaterCells", overWater);
        line.addProperty("gapSum", gapSum);
        line.addProperty("maxGap", maxGap);
        if (worstGap != null) {
            line.addProperty("worstGap", worstGap[0] + " " + worstGap[1] + " " + worstGap[2]);
        }
        if (worstWater != null) {
            line.addProperty("worstWater", worstWater[0] + " " + worstWater[1] + " " + worstWater[2] + " depth " + worstWaterDepth);
        }
        line.addProperty("ringSamples", ringSamples);
        line.addProperty("ringCliffs", ringCliffs);
        line.addProperty("ringBuried", ringBuried);
        line.addProperty("ringMeanAbs", ringSamples == 0 ? 0.0 : ringAbsSum / ringSamples);
        return line;
    }

    /**
     * Self-placing pieces (igloos, shipwrecks) keep only a placeholder height. Find the real one by matching the
     * template's contact-layer blocks against the world at every candidate height.
     */
    private static int placedOffset(ServerLevel level, PieceTemplate template) {
        List<StructureTemplate.StructureBlockInfo> samples = new ArrayList<>();
        for (StructureTemplate.StructureBlockInfo info : ((StructureTemplateAccess) template.template()).groundwork$palettes().getFirst().blocks()) {
            if (info.pos().getY() == template.anatomy().restRow() && BlockTraits.of(info.state()).carries()) {
                samples.add(info);
            }
        }
        if (samples.isEmpty()) {
            return Integer.MIN_VALUE;
        }
        int stride = Math.max(1, samples.size() / 24);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int bestOffset = Integer.MIN_VALUE;
        int bestMatches = 0;
        for (int offset = -160; offset <= 160; offset++) {
            int matches = 0;
            int tried = 0;
            for (int i = 0; i < samples.size(); i += stride) {
                StructureTemplate.StructureBlockInfo info = samples.get(i);
                BlockPos world = template.toWorld(info.pos().getX(), info.pos().getY(), info.pos().getZ());
                tried++;
                if (level.getBlockState(cursor.set(world.getX(), world.getY() + offset, world.getZ())).is(info.state().getBlock())) {
                    matches++;
                }
            }
            if (matches > bestMatches && matches * 2 >= tried) {
                bestMatches = matches;
                bestOffset = offset;
            }
        }
        return bestOffset;
    }

    private static List<int[]> ring(BoundingBox box, int offset) {
        List<int[]> columns = new ArrayList<>();
        int minX = box.minX() - offset;
        int maxX = box.maxX() + offset;
        int minZ = box.minZ() - offset;
        int maxZ = box.maxZ() + offset;
        for (int x = minX; x <= maxX; x++) {
            columns.add(new int[]{x, minZ});
            columns.add(new int[]{x, maxZ});
        }
        for (int z = minZ + 1; z < maxZ; z++) {
            columns.add(new int[]{minX, z});
            columns.add(new int[]{maxX, z});
        }
        return columns;
    }

    private static boolean insideAny(List<BoundingBox> boxes, int x, int z, int margin) {
        for (BoundingBox box : boxes) {
            if (x >= box.minX() - margin && x <= box.maxX() + margin && z >= box.minZ() - margin && z <= box.maxZ() + margin) {
                return true;
            }
        }
        return false;
    }

    private static int cutaway(CommandSourceStack source, int x, int y, int z, String label) {
        ServerLevel level = source.getLevel();
        for (int cx = (x - 24) >> 4; cx <= (x + 24) >> 4; cx++) {
            for (int cz = (z - 24) >> 4; cz <= (z + 24) >> 4; cz++) {
                level.getChunk(cx, cz);
            }
        }
        SliceRenderer.renderWindow(level, x, y, z, Path.of("groundwork-qa", "cutaways", label + ".png"));
        JsonObject line = new JsonObject();
        line.addProperty("cutaway", label);
        writeLine("cutaway", line);
        return 1;
    }

    /**
     * Reads the natural heights of a 9 by 9 chunk area both ways, as lattices and column by column, in the two
     * lattice shapes the mod uses (a whole chunk, and five columns each way four blocks apart). Writes how many
     * columns differed and what each way cost. The area is read once unmeasured first, so the figures are not
     * those of a cold JVM.
     */
    private static int heightCheck(CommandSourceStack source, int blockX, int blockZ, String label) {
        ServerLevel level = source.getLevel();
        NaturalHeights heights = NaturalHeights.of(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        JsonObject line = new JsonObject();
        line.addProperty("dimension", level.dimension().identifier().toString());
        line.addProperty("x", blockX);
        line.addProperty("z", blockZ);
        for (boolean measured : new boolean[] {false, true}) {
            for (int[] shape : new int[][] {{16, 1}, {5, 4}}) {
                int columns = 0;
                int differing = 0;
                long latticeNanos = 0L;
                long singleNanos = 0L;
                String firstDifference = "";
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dz = -4; dz <= 4; dz++) {
                        NaturalHeights.LatticeTrial trial = heights.tryLattice(((blockX >> 4) + dx) << 4, ((blockZ >> 4) + dz) << 4, shape[0], shape[1]);
                        columns += trial.columns();
                        differing += trial.differing();
                        latticeNanos += trial.latticeNanos();
                        singleNanos += trial.singleNanos();
                        if (firstDifference.isEmpty()) {
                            firstDifference = trial.firstDifference();
                        }
                    }
                }
                if (measured) {
                    JsonObject result = new JsonObject();
                    result.addProperty("columns", columns);
                    result.addProperty("differing", differing);
                    result.addProperty("latticeMicrosPerLattice", latticeNanos / 81 / 1000);
                    result.addProperty("latticeMicrosPerColumn", latticeNanos / Math.max(1, columns) / 1000.0);
                    result.addProperty("singleMicrosPerColumn", singleNanos / Math.max(1, columns) / 1000.0);
                    result.addProperty("firstDifference", firstDifference);
                    line.add(shape[0] + "x" + shape[0] + "step" + shape[1], result);
                }
            }
        }
        writeLine(label, line);
        return 1;
    }

    /**
     * How the ground right outside each building stands against the building's own ground row: for every rigid
     * jigsaw piece at least 5 blocks wide in the area, the top ground block of each column one block outside its box,
     * less the row the piece rests on (its lowest row, where village houses keep their foundation). 0 is level,
     * +1 a rim around the house, negative a drop. Written as counts per difference.
     */
    private static int rims(CommandSourceStack source, int blockX, int blockZ, int half, String label) {
        ServerLevel level = source.getLevel();
        java.util.Map<Integer, Integer> counts = new java.util.TreeMap<>();
        java.util.Map<Integer, Integer> perPiece = new java.util.TreeMap<>();
        StringBuilder examples = new StringBuilder();
        Set<BoundingBox> seen = new HashSet<>();
        int pieces = 0;
        for (int cx = (blockX - half) >> 4; cx <= (blockX + half) >> 4; cx++) {
            for (int cz = (blockZ - half) >> 4; cz <= (blockZ + half) >> 4; cz++) {
                level.getChunk(cx, cz);
                for (StructureStart start : level.structureManager().startsForStructure(cx, cz, structure -> true)) {
                    for (StructurePiece piece : start.getPieces()) {
                        BoundingBox box = piece.getBoundingBox();
                        if (!(piece instanceof PoolElementStructurePiece pool)
                                || pool.getElement().getProjection() != StructureTemplatePool.Projection.RIGID
                                || box.getXSpan() < 5 || box.getZSpan() < 5 || !seen.add(box)) {
                            continue;
                        }
                        pieces++;
                        int[] own = new int[9];
                        for (int x = box.minX() - 1; x <= box.maxX() + 1; x++) {
                            for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z++) {
                                boolean ring = x < box.minX() || x > box.maxX() || z < box.minZ() || z > box.maxZ();
                                if (!ring) {
                                    continue;
                                }
                                level.getChunk(x >> 4, z >> 4);
                                int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                                counts.merge(Math.clamp(top - box.minY(), -4, 4), 1, Integer::sum);
                                own[Math.clamp(top - box.minY(), -4, 4) + 4]++;
                            }
                        }
                        // The difference most of this piece's ring has: a whole house sunk or raised shows here.
                        int most = 0;
                        for (int i = 1; i < 9; i++) {
                            if (own[i] > own[most]) {
                                most = i;
                            }
                        }
                        perPiece.merge(most - 4, 1, Integer::sum);
                        if (most - 4 == 1 || most - 4 == -1) {
                            examples.append(box.minX()).append(',').append(box.minY()).append(',').append(box.minZ()).append(':').append(most - 4).append(' ');
                        }
                    }
                }
            }
        }
        JsonObject line = new JsonObject();
        line.addProperty("pieces", pieces);
        line.addProperty("ringMinusPieceRow", counts.toString());
        line.addProperty("piecesByMostCommonDifference", perPiece.toString());
        line.addProperty("offByOne", examples.toString());
        writeLine(label, line);
        return 1;
    }

    /**
     * Writes what the shaping plans for every column of a square, next to what the world holds there: the natural
     * height, the planned top, the runs made solid and cleared, and the world's top block.
     */
    /** The target surface of every structure the chunks of an area know, as the terrain pass works it out. */
    private static TerrainShape shapeAround(ServerLevel level, NaturalHeights heights, Rect area) {
        List<StructureShape> shapes = new ArrayList<>();
        Set<BoundingBox> seen = new HashSet<>();
        for (int cx = area.minX() >> 4; cx <= area.maxX() >> 4; cx++) {
            for (int cz = area.minZ() >> 4; cz <= area.maxZ() >> 4; cz++) {
                level.getChunk(cx, cz);
                for (StructureStart start : level.structureManager().startsForStructure(cx, cz, structure -> true)) {
                    if (seen.add(start.getBoundingBox())) {
                        StructureProfile profile = StructureProfiles.get(start, Groundwork.settings(), level.registryAccess(), heights);
                        if (profile.terrain()) {
                            shapes.add(profile.shape());
                        }
                    }
                }
            }
        }
        return TerrainShape.of(shapes, heights, TerrainShaper.outlineNoise(level.getChunkSource().randomState()), heights.world());
    }

    private static int shape(CommandSourceStack source, int blockX, int blockZ, int half, String label) {
        ServerLevel level = source.getLevel();
        NaturalHeights heights = NaturalHeights.of(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        Rect area = new Rect(blockX - half, blockZ - half, blockX + half, blockZ + half);
        TerrainShape shaped = shapeAround(level, heights, area);
        StringBuilder lines = new StringBuilder();
        for (int z = area.minZ(); z <= area.maxZ(); z++) {
            for (int x = area.minX(); x <= area.maxX(); x++) {
                NaturalHeights.Column natural = heights.at(x, z);
                ColumnShape column = shaped.column(x, z);
                JsonObject line = new JsonObject();
                line.addProperty("x", x);
                line.addProperty("z", z);
                line.addProperty("naturalFloor", natural.floor());
                line.addProperty("naturalSurface", natural.surface());
                line.addProperty("top", column.top());
                line.addProperty("solidFrom", column.solidFrom());
                line.addProperty("clearTo", column.clearTo());
                line.addProperty("roomFrom", column.roomFrom());
                line.addProperty("roomTo", column.roomTo());
                line.addProperty("replacesWater", column.replacesWater());
                line.addProperty("gameSupport", column.gameSupport());
                int worldTop = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                BlockPos top = new BlockPos(x, worldTop, z);
                line.addProperty("worldTop", worldTop);
                line.addProperty("worldBlock", BuiltInRegistries.BLOCK.getKey(level.getBlockState(top).getBlock()).getPath());
                line.addProperty("biome", level.getBiome(top).unwrapKey().map(key -> key.identifier().getPath()).orElse("?"));
                lines.append(line).append('\n');
            }
        }
        try {
            Files.createDirectories(Path.of("groundwork-qa"));
            Files.writeString(Path.of("groundwork-qa", label + ".shape.jsonl"), lines.toString());
        } catch (IOException e) {
            source.sendFailure(Component.literal("Could not write the shape: " + e));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Wrote the shape of " + (2 * half + 1) * (2 * half + 1) + " columns"), false);
        return 1;
    }

    /**
     * One line per building in the area: how it sits on its ground, what is left inside and over its box, and how
     * much natural water was replaced around it. A building is a rigid piece that stands on the ground.
     *
     * <p>The ground floor is worked out here from the template, not taken from the mod, so the measure stays the same
     * whatever the mod makes of a footprint: every column whose lowest solid block is at most one row above the row
     * the terrain's top block shares.
     */
    private static int pieces(CommandSourceStack source, int blockX, int blockZ, int half, String label) {
        ServerLevel level = source.getLevel();
        NaturalHeights heights = NaturalHeights.of(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        List<StructureStart> starts = new ArrayList<>();
        Set<BoundingBox> seen = new HashSet<>();
        for (int cx = (blockX - half) >> 4; cx <= (blockX + half) >> 4; cx++) {
            for (int cz = (blockZ - half) >> 4; cz <= (blockZ + half) >> 4; cz++) {
                level.getChunk(cx, cz);
                for (StructureStart start : level.structureManager().startsForStructure(cx, cz, structure -> true)) {
                    // Surface structures only: one built into a cave has no ground of its own to measure.
                    Structure structure = start.getStructure();
                    boolean surface = structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES
                            && structure.terrainAdaptation() != TerrainAdjustment.BURY && structure.terrainAdaptation() != TerrainAdjustment.ENCAPSULATE;
                    if (surface && seen.add(start.getBoundingBox())) {
                        starts.add(start);
                    }
                }
            }
        }
        StringBuilder lines = new StringBuilder();
        int written = 0;
        Rect area = new Rect(blockX - half, blockZ - half, blockX + half, blockZ + half);
        for (StructureStart start : starts) {
            written += measureBuildings(level, heights, start, area, lines);
        }
        Path file = Path.of("groundwork-qa", label + ".jsonl");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        // The timer only reports every half minute by itself; a short run would end without its last figures.
        Groundwork.LOGGER.info("{}", GenerationTimer.summary());
        int total = written;
        source.sendSuccess(() -> Component.literal("Measured " + total + " buildings"), false);
        return written;
    }

    /**
     * How the larger rigid pieces of a start stand to each other, pair by pair, seen from above: inside each other,
     * one over the other, wall to wall, or with a slot of one or two blocks between. Pairs the jigsaw joined (a house
     * and its annex) are counted apart from pairs that only ended up beside each other. Each count is followed by
     * the tallest difference between the two pieces' ground levels among those pairs.
     */
    private static JsonObject spacing(StructureStart start) {
        List<PoolElementStructurePiece> large = new ArrayList<>();
        for (StructurePiece piece : start.getPieces()) {
            BoundingBox box = piece.getBoundingBox();
            if (piece instanceof PoolElementStructurePiece pool && pool.getElement().getProjection() == StructureTemplatePool.Projection.RIGID
                    && box.getXSpan() * box.getZSpan() >= 16) {
                large.add(pool);
            }
        }
        java.util.Map<String, int[]> counts = new java.util.TreeMap<>();
        StringBuilder examples = new StringBuilder();
        for (int i = 0; i < large.size(); i++) {
            for (int j = i + 1; j < large.size(); j++) {
                BoundingBox a = large.get(i).getBoundingBox();
                BoundingBox b = large.get(j).getBoundingBox();
                int gap = Math.max(Math.max(a.minX() - b.maxX(), b.minX() - a.maxX()), Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ())) - 1;
                if (gap > 2) {
                    continue;
                }
                String kind = gap >= 0 ? "gap" + gap : a.intersects(b) ? "inside" : "stacked";
                if (joined(large.get(i), b) || joined(large.get(j), a)) {
                    kind = "joined_" + kind;
                }
                int step = Math.abs(a.minY() - b.minY());
                int[] count = counts.computeIfAbsent(kind, key -> new int[2]);
                count[0]++;
                count[1] = Math.max(count[1], step);
                if (!kind.startsWith("joined") && examples.length() < 600) {
                    examples.append(kind).append(' ').append(templateName(large.get(i))).append('@').append(a.minX()).append(',').append(a.minY()).append(',').append(a.minZ())
                            .append(' ').append(templateName(large.get(j))).append('@').append(b.minX()).append(',').append(b.minY()).append(',').append(b.minZ()).append("; ");
                }
            }
        }
        JsonObject line = new JsonObject();
        line.addProperty("largePieces", large.size());
        counts.forEach((kind, count) -> {
            line.addProperty(kind, count[0]);
            line.addProperty(kind + "Step", count[1]);
        });
        line.addProperty("examples", examples.toString());
        return line;
    }

    /** True when the jigsaw attached a piece to whatever stands in a box: one of its junctions lies in that box. */
    private static boolean joined(PoolElementStructurePiece piece, BoundingBox other) {
        for (JigsawJunction junction : piece.getJunctions()) {
            if (junction.getDestProjection() == StructureTemplatePool.Projection.RIGID && junction.getSourceX() >= other.minX() && junction.getSourceX() <= other.maxX()
                    && junction.getSourceZ() >= other.minZ() && junction.getSourceZ() <= other.maxZ()) {
                return true;
            }
        }
        return false;
    }

    /** Appends one line for every building of a start whose middle lies in the area (every building when it is null). */
    private static int measureBuildings(ServerLevel level, NaturalHeights heights, StructureStart start, @Nullable Rect area, StringBuilder lines) {
        Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
        LongSet placed = templateBlocks(start);
        List<StructurePiece> all = start.getPieces();
        BoundingBox whole = start.getBoundingBox();
        TerrainShape planned = shapeAround(level, heights, new Rect(whole.minX() - 32, whole.minZ() - 32, whole.maxX() + 32, whole.maxZ() + 32));
        int written = 0;
        for (int index = 0; index < all.size(); index++) {
            StructurePiece piece = all.get(index);
            BoundingBox box = piece.getBoundingBox();
            PieceTemplate template = PieceTemplate.of(piece);
            if (template == null || !template.rigid() || !template.fixedAtStart() || !template.anatomy().wantsLevelGround()
                    || (area != null && !area.contains((box.minX() + box.maxX()) >> 1, (box.minZ() + box.maxZ()) >> 1))) {
                continue;
            }
            for (int cx = (box.minX() - EDGE_BAND - 1) >> 4; cx <= (box.maxX() + EDGE_BAND + 1) >> 4; cx++) {
                for (int cz = (box.minZ() - EDGE_BAND - 1) >> 4; cz <= (box.maxZ() + EDGE_BAND + 1) >> 4; cz++) {
                    level.getChunk(cx, cz);
                }
            }
            JsonObject line = measureBuilding(level, heights, planned, template, placed);
            line.addProperty("start", String.valueOf(id));
            line.addProperty("piece", index);
            lines.append(line).append('\n');
            written++;
        }
        return written;
    }

    /**
     * The top block of a column that is ground: trees, plants and whatever the structure placed are passed over, so
     * a tree beside a house or a neighbour's roof is not read as a wall of earth.
     */
    private static int groundTopOf(ServerLevel level, LongSet placed, BlockPos.MutableBlockPos cursor, int x, int z) {
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
        while (y > level.getMinY()) {
            BlockState state = level.getBlockState(cursor.set(x, y, z));
            // Trees are not ground, and the game does not place them the same way on every run. Mangrove roots are no log.
            boolean plant = state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Blocks.MANGROVE_ROOTS) || state.is(Blocks.MUDDY_MANGROVE_ROOTS) || !state.isSolid();
            if (!plant && !placed.contains(cursor.asLong())) {
                break;
            }
            y--;
        }
        return y;
    }

    private static JsonObject measureBuilding(ServerLevel level, NaturalHeights heights, TerrainShape planned, PieceTemplate template, LongSet placed) {
        BoundingBox box = template.piece().getBoundingBox();
        int groundTop = template.groundTopY();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        int groundFloorCells = 0;
        int airCells = 0;
        int deepestGap = 0;
        int[] deepestCell = null;
        int overWaterCells = 0;
        int naturallyWetCells = 0;
        int landDistance = Integer.MAX_VALUE;
        List<Integer> naturalFloors = new ArrayList<>();
        for (int[] cell : groundFloor(template)) {
            groundFloorCells++;
            NaturalHeights.Column natural = heights.at(cell[0], cell[2]);
            if (natural.isWet()) {
                naturallyWetCells++;
            } else {
                naturalFloors.add(natural.floor());
            }
            landDistance = Math.min(landDistance, natural.isWet() ? landDistance(heights, cell[0], cell[2]) : 0);
            BlockState floorBlock = level.getBlockState(cursor.set(cell[0], cell[1], cell[2]));
            if (isOpen(floorBlock) || floorBlock.is(BlockTags.LEAVES)) {
                // A processor dropped the block, or another piece cleared it. The crown of a village tree is the
                // lowest block of its column and no floor: it hangs in the air by design.
                continue;
            }
            int gap = 0;
            boolean water = false;
            for (int y = cell[1] - 1; y >= Math.max(level.getMinY(), cell[1] - MAX_GAP_SCAN); y--) {
                BlockState below = level.getBlockState(cursor.setY(y));
                if (!below.getFluidState().isEmpty()) {
                    water = true;
                    break;
                }
                if (!isOpen(below)) {
                    break;
                }
                gap++;
            }
            if (water) {
                overWaterCells++;
            } else if (gap > 0) {
                airCells++;
                if (gap > deepestGap) {
                    deepestGap = gap;
                    deepestCell = cell;
                }
            }
        }

        // Ground left in the building's own space, and ground hanging over it with air underneath.
        int groundInBox = 0;
        int groundOverBox = 0;
        int waterReplaced = 0;
        int[] ringDifference = new int[9];
        for (int x = box.minX() - 1; x <= box.maxX() + 1; x++) {
            for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z++) {
                boolean inside = x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ();
                NaturalHeights.Column natural = heights.at(x, z);
                for (int y = natural.floor() + 1; y <= natural.surface(); y++) {
                    BlockState state = level.getBlockState(cursor.set(x, y, z));
                    if (state.getFluidState().isEmpty() && !state.isAir() && !placed.contains(cursor.asLong())) {
                        waterReplaced++;
                    }
                }
                if (!inside) {
                    int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                    ringDifference[Math.clamp(top - groundTop, -4, 4) + 4]++;
                    continue;
                }
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                for (int y = groundTop + 1; y <= top; y++) {
                    if (!isGround(level.getBlockState(cursor.set(x, y, z))) || placed.contains(cursor.asLong())) {
                        continue;
                    }
                    if (y <= box.maxY()) {
                        groundInBox++;
                    } else if (isOpen(level.getBlockState(cursor.setY(y - 1)))) {
                        groundOverBox++;
                    }
                }
            }
        }
        // The ground itself around the building. The edge is the block outside the box against the level. A step is
        // the difference between neighbouring dry columns in the band around it: "tallestStep" as the world has it
        // (ravines and natural cliffs included), "madeStep" by how much the planned surface is steeper there than
        // the natural ground was, which is what the shaping itself added as a wall or a pit.
        int edgeLow = 0;
        int edgeHigh = 0;
        int edgeOff = 0;
        int tallestStep = 0;
        int[] tallestStepAt = null;
        int madeStep = 0;
        int[] madeStepAt = null;
        for (int x = box.minX() - EDGE_BAND; x <= box.maxX() + EDGE_BAND; x++) {
            for (int z = box.minZ() - EDGE_BAND; z <= box.maxZ() + EDGE_BAND; z++) {
                if (x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ()) {
                    continue;
                }
                int top = groundTopOf(level, placed, cursor, x, z);
                if (x >= box.minX() - 1 && x <= box.maxX() + 1 && z >= box.minZ() - 1 && z <= box.maxZ() + 1) {
                    edgeLow = Math.min(edgeLow, top - groundTop);
                    edgeHigh = Math.max(edgeHigh, top - groundTop);
                    if (Math.abs(top - groundTop) >= 2) {
                        edgeOff++;
                    }
                }
                NaturalHeights.Column natural = heights.at(x, z);
                for (int[] step : new int[][]{{1, 0}, {0, 1}}) {
                    int nx = x + step[0];
                    int nz = z + step[1];
                    boolean inBand = nx <= box.maxX() + EDGE_BAND && nz <= box.maxZ() + EDGE_BAND;
                    boolean inBox = nx >= box.minX() && nx <= box.maxX() && nz >= box.minZ() && nz <= box.maxZ();
                    if (!inBand || inBox) {
                        continue;
                    }
                    int difference = Math.abs(groundTopOf(level, placed, cursor, nx, nz) - top);
                    if (difference > tallestStep) {
                        tallestStep = difference;
                        tallestStepAt = new int[]{x, top, z};
                    }
                    NaturalHeights.Column beside = heights.at(nx, nz);
                    if (natural.isWet() || beside.isWet()) {
                        continue;
                    }
                    int made = Math.abs(planned.surface(nx, nz) - planned.surface(x, z)) - Math.abs(beside.floor() - natural.floor());
                    if (made > madeStep) {
                        madeStep = made;
                        madeStepAt = new int[]{x, planned.surface(x, z), z};
                    }
                }
            }
        }
        // Faces the shaping left standing: made ground that ends three or more blocks above the column beside it,
        // counted by how much taller the face is than the natural one was there. Water counts at its surface, so
        // "sheerAtWater" is a bank that drops straight into a lake. And made ground left bare: columns the shaping
        // changed whose top block is plain stone under the open sky, in a biome whose untouched ground around the
        // building is not stony. Stony shores and peaks are stone by nature, and a grove's powder snow hides its ground.
        int sheerCells = 0;
        int sheerAtWater = 0;
        int tallestFace = 0;
        int[] tallestFaceAt = null;
        Map<String, int[]> groundByBiome = new HashMap<>();
        for (int x = box.minX() - EDGE_BAND; x <= box.maxX() + EDGE_BAND; x++) {
            for (int z = box.minZ() - EDGE_BAND; z <= box.maxZ() + EDGE_BAND; z++) {
                if (x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ()) {
                    continue;
                }
                NaturalHeights.Column natural = heights.at(x, z);
                ColumnShape column = planned.column(x, z);
                boolean changed = column.top() != natural.floor() || column.replacesWater();
                int worldTop = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                BlockState topBlock = level.getBlockState(cursor.set(x, worldTop, z));
                BlockState above = level.getBlockState(cursor.setY(worldTop + 1));
                boolean open = (above.isAir() || above.canBeReplaced()) && above.getFluidState().isEmpty() && !placed.contains(cursor.asLong())
                        && !placed.contains(cursor.setY(worldTop).asLong());
                boolean stone = topBlock.is(BlockTags.BASE_STONE_OVERWORLD);
                // Per biome: untouched columns, untouched columns topped with stone, changed columns topped with stone.
                int[] ground = groundByBiome.computeIfAbsent(level.getBiome(cursor).getRegisteredName(), biome -> new int[3]);
                if (open && !changed && !natural.isWet()) {
                    ground[0]++;
                    ground[1] += stone ? 1 : 0;
                } else if (open && changed && stone) {
                    ground[2]++;
                }
                if (column.top() <= natural.floor()) {
                    continue;
                }
                int tallest = 0;
                boolean water = false;
                for (int[] step : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = x + step[0];
                    int nz = z + step[1];
                    if (nx >= box.minX() && nx <= box.maxX() && nz >= box.minZ() && nz <= box.maxZ()) {
                        continue;
                    }
                    NaturalHeights.Column beside = heights.at(nx, nz);
                    ColumnShape besideShape = planned.column(nx, nz);
                    boolean stillWater = beside.isWet() && !besideShape.replacesWater();
                    int visible = stillWater ? beside.surface() : besideShape.top();
                    int face = column.top() - visible - Math.max(0, natural.surface() - beside.surface());
                    if (face > tallest) {
                        tallest = face;
                        water = stillWater;
                    }
                }
                if (tallest >= 3) {
                    sheerCells++;
                    sheerAtWater += water ? 1 : 0;
                    if (tallest > tallestFace) {
                        tallestFace = tallest;
                        tallestFaceAt = new int[]{x, column.top(), z};
                    }
                }
            }
        }
        // Natural cliffs near the building: columns more than three blocks outside the box whose natural surface,
        // water counted at its surface, stands four or more above or below a column beside it. "cliffAltered" are
        // those the plan moved or filled, "cliffBuried" those at a cliff's foot that it raised.
        int cliffCells = 0;
        int cliffAltered = 0;
        int cliffBuried = 0;
        for (int x = box.minX() - CLIFF_BAND; x <= box.maxX() + CLIFF_BAND; x++) {
            for (int z = box.minZ() - CLIFF_BAND; z <= box.maxZ() + CLIFF_BAND; z++) {
                if (x >= box.minX() - CLIFF_CLEAR && x <= box.maxX() + CLIFF_CLEAR && z >= box.minZ() - CLIFF_CLEAR && z <= box.maxZ() + CLIFF_CLEAR) {
                    continue;
                }
                NaturalHeights.Column natural = heights.at(x, z);
                boolean top = false;
                boolean foot = false;
                for (int[] step : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int difference = natural.surface() - heights.at(x + step[0], z + step[1]).surface();
                    top |= difference >= CLIFF_HEIGHT;
                    foot |= difference <= -CLIFF_HEIGHT;
                }
                if (!top && !foot) {
                    continue;
                }
                cliffCells++;
                ColumnShape column = planned.column(x, z);
                if (column.top() != natural.floor() || column.replacesWater()) {
                    cliffAltered++;
                    cliffBuried += foot && (column.top() > natural.floor() || column.replacesWater()) ? 1 : 0;
                }
            }
        }

        int bareCells = 0;
        for (int[] ground : groundByBiome.values()) {
            boolean stonyByNature = ground[0] < 8 || 10 * ground[1] >= 3 * ground[0];
            bareCells += stonyByNature ? 0 : ground[2];
        }

        int rim = 0;
        for (int i = 1; i < ringDifference.length; i++) {
            if (ringDifference[i] > ringDifference[rim]) {
                rim = i;
            }
        }
        naturalFloors.sort(Integer::compare);

        JsonObject line = new JsonObject();
        line.addProperty("building", templateName(template.piece()));
        line.addProperty("box", box.minX() + " " + box.minY() + " " + box.minZ() + " " + box.maxX() + " " + box.maxY() + " " + box.maxZ());
        line.addProperty("x", (box.minX() + box.maxX()) >> 1);
        line.addProperty("z", (box.minZ() + box.maxZ()) >> 1);
        line.addProperty("level", groundTop);
        if (!naturalFloors.isEmpty()) {
            line.addProperty("naturalGround", naturalFloors.get(naturalFloors.size() / 2));
        }
        line.addProperty("contactCells", template.anatomy().restCells());
        line.addProperty("groundFloorCells", groundFloorCells);
        line.addProperty("fittingOnlyCells", fittingOnlyCells(template));
        line.addProperty("airCells", airCells);
        line.addProperty("deepestGap", deepestGap);
        if (deepestCell != null) {
            line.addProperty("deepestGapAt", deepestCell[0] + " " + deepestCell[1] + " " + deepestCell[2]);
        }
        line.addProperty("overWaterCells", overWaterCells);
        line.addProperty("naturallyWetCells", naturallyWetCells);
        line.addProperty("landDistance", landDistance == Integer.MAX_VALUE ? -1 : landDistance);
        line.addProperty("groundInBox", groundInBox);
        line.addProperty("groundOverBox", groundOverBox);
        line.addProperty("waterReplaced", waterReplaced);
        line.addProperty("rim", rim - 4);
        line.addProperty("edgeLow", edgeLow);
        line.addProperty("edgeHigh", edgeHigh);
        line.addProperty("edgeOff", edgeOff);
        line.addProperty("tallestStep", tallestStep);
        if (tallestStepAt != null) {
            line.addProperty("tallestStepAt", tallestStepAt[0] + " " + tallestStepAt[1] + " " + tallestStepAt[2]);
        }
        line.addProperty("madeStep", madeStep);
        if (madeStepAt != null) {
            line.addProperty("madeStepAt", madeStepAt[0] + " " + madeStepAt[1] + " " + madeStepAt[2]);
        }
        line.addProperty("sheerCells", sheerCells);
        line.addProperty("sheerAtWater", sheerAtWater);
        line.addProperty("tallestFace", tallestFace);
        line.addProperty("cliffCells", cliffCells);
        line.addProperty("cliffAltered", cliffAltered);
        line.addProperty("cliffBuried", cliffBuried);
        if (tallestFaceAt != null) {
            line.addProperty("tallestFaceAt", tallestFaceAt[0] + " " + tallestFaceAt[1] + " " + tallestFaceAt[2]);
        }
        line.addProperty("bareCells", bareCells);
        return line;
    }

    /** How many columns would count as ground floor only because of a fitting on the ground row or the row above. */
    private static int fittingOnlyCells(PieceTemplate template) {
        Vec3i size = template.template().getSize();
        GroundFloor carrying = template.anatomy().groundFloor();
        int groundRow = template.groundRow();
        int cells = 0;
        for (int z = 0; z < size.getZ(); z++) {
            for (int x = 0; x < size.getX(); x++) {
                if (carrying.withFittings().contains(x, z, groundRow) && !carrying.contains(x, z, groundRow)) {
                    cells++;
                }
            }
        }
        return cells;
    }

    /** The ground-floor cells of a piece in the world: {x, y of the column's lowest carrying block, z}. */
    private static List<int[]> groundFloor(PieceTemplate template) {
        Vec3i size = template.template().getSize();
        GroundFloor carrying = template.anatomy().groundFloor();
        int groundRow = template.groundRow();
        List<int[]> cells = new ArrayList<>();
        for (int z = 0; z < size.getZ(); z++) {
            for (int x = 0; x < size.getX(); x++) {
                if (carrying.contains(x, z, groundRow)) {
                    BlockPos world = template.toWorld(x, carrying.lowestRow(x, z), z);
                    cells.add(new int[]{world.getX(), world.getY(), world.getZ()});
                }
            }
        }
        return cells;
    }

    /** How many blocks of water lie between a wet column and the nearest dry one, looking up to 12 blocks around. */
    private static int landDistance(NaturalHeights heights, int x, int z) {
        for (int distance = 1; distance <= 12; distance++) {
            for (int dx = -distance; dx <= distance; dx++) {
                for (int dz = -distance; dz <= distance; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == distance && !heights.at(x + dx, z + dz).isWet()) {
                        return distance;
                    }
                }
            }
        }
        return 13;
    }

    /** Every position where one of the start's templates places a block of its own. */
    private static LongSet templateBlocks(StructureStart start) {
        LongSet placed = new LongOpenHashSet();
        for (StructurePiece piece : start.getPieces()) {
            PieceTemplate template = PieceTemplate.of(piece);
            if (template == null || !template.fixedAtStart() || template.anatomy().isEmpty()) {
                continue;
            }
            for (StructureTemplate.StructureBlockInfo info : ((StructureTemplateAccess) template.template()).groundwork$palettes().getFirst().blocks()) {
                if (!info.state().isAir()) {
                    placed.add(template.toWorld(info.pos().getX(), info.pos().getY(), info.pos().getZ()).asLong());
                }
            }
        }
        return placed;
    }

    /** "house_5" from a pool element such as LegacySingle[Left[revampedvillages:taiga/house/house_5]]. */
    static String templateName(StructurePiece piece) {
        if (!(piece instanceof PoolElementStructurePiece pool)) {
            return piece.getClass().getSimpleName();
        }
        String element = pool.getElement().toString();
        int end = element.indexOf(']');
        String location = end < 0 ? element : element.substring(element.lastIndexOf('[', end) + 1, end);
        return location.substring(Math.max(location.lastIndexOf('/'), location.lastIndexOf(':')) + 1);
    }

    private static boolean isOpen(BlockState state) {
        return state.isAir() || (state.canBeReplaced() && state.getFluidState().isEmpty());
    }

    /** Ground as the measures count it in a finished world: terrain, a snow cap, and soil a villager worked. */
    private static boolean isGround(BlockState state) {
        return BlockTraits.isCarriedTerrain(state) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH);
    }

    private static int timeGeneration(CommandSourceStack source, int chunkX, int chunkZ, int radius, String label) {
        ServerLevel level = source.getLevel();
        long began = System.nanoTime();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                level.getChunk(chunkX + dx, chunkZ + dz);
            }
        }
        long millis = (System.nanoTime() - began) / 1_000_000L;
        JsonObject line = new JsonObject();
        line.addProperty("timegen", (2 * radius + 1) * (2 * radius + 1));
        line.addProperty("millis", millis);
        writeLine(label, line);
        source.sendSuccess(() -> Component.literal("Generated in " + millis + " ms"), false);
        return 1;
    }

    private static JsonObject failure(String structure, String message) {
        JsonObject line = new JsonObject();
        line.addProperty("structure", structure);
        line.addProperty("status", message);
        return line;
    }

    private static void writeLine(String label, JsonObject line) {
        appendText(label, line + "\n");
    }

    private static void appendText(String label, String text) {
        Path file = Path.of("groundwork-qa", label + ".jsonl");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            Groundwork.LOGGER.warn("QA: could not write {}", file, e);
        }
    }
}
