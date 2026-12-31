package com.thenathe.groundwork.qa;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.thenathe.groundwork.mixin.StructureTemplateAccess;
import com.thenathe.groundwork.structure.PieceAnatomy;
import com.thenathe.groundwork.structure.PieceTemplate;
import com.thenathe.groundwork.terrain.WorldFloor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Three small fact-finding commands. What they write is what the settlement test, the list of ground blocks and
 * the test for a world without a floor were designed on; run them again when the game changes.
 *
 * <ul>
 * <li>{@code /gwqa starts <structure> <count> <label>}: the pieces of some starts of a structure, with their boxes
 * and what each is read as. Only the starts are made, no terrain.
 * <li>{@code /gwqa blockuse <label>}: for every block, in how many templates of each family it appears.
 * <li>{@code /gwqa floor <label>}: how many of the columns {@link WorldFloor} reads have a floor in this dimension.
 * </ul>
 */
final class WorldFacts {
    private static final int SEARCH_SPACING_BLOCKS = 1600;
    private static final int SEARCH_RINGS = 8;

    private WorldFacts() {
    }

    static int starts(CommandSourceStack source, Identifier structureId, int count, String label) {
        ServerLevel level = source.getLevel();
        Optional<Holder.Reference<Structure>> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
                .get(ResourceKey.create(Registries.STRUCTURE, structureId));
        StringBuilder lines = new StringBuilder();
        int written = 0;
        if (holder.isPresent()) {
            for (BlockPos pos : find(level, holder.get(), count)) {
                ChunkAccess startChunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS, true);
                StructureStart start = startChunk.getStartForStructure(holder.get().value());
                if (start != null) {
                    lines.append(describe(structureId, holder.get(), start)).append('\n');
                    written++;
                }
            }
        }
        write(label + ".jsonl", lines.toString(), source);
        write(label + ".done.jsonl", "{\"written\":" + written + "}\n", source);
        return written;
    }

    private static List<BlockPos> find(ServerLevel level, Holder<Structure> holder, int count) {
        Set<Long> seen = new HashSet<>();
        List<BlockPos> found = new ArrayList<>();
        for (int ring = 0; ring < SEARCH_RINGS && found.size() < count; ring++) {
            for (int dx = -ring; dx <= ring && found.size() < count; dx++) {
                for (int dz = -ring; dz <= ring && found.size() < count; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    BlockPos from = new BlockPos(dx * SEARCH_SPACING_BLOCKS, 64, dz * SEARCH_SPACING_BLOCKS);
                    Pair<BlockPos, Holder<Structure>> result = level.getChunkSource().getGenerator()
                            .findNearestMapStructure(level, HolderSet.direct(holder), from, 50, false);
                    if (result != null && seen.add(ChunkPos.pack(result.getFirst()))) {
                        found.add(result.getFirst());
                    }
                }
            }
        }
        return found;
    }

    private static JsonObject describe(Identifier id, Holder<Structure> holder, StructureStart start) {
        JsonObject line = new JsonObject();
        line.addProperty("structure", id.toString());
        line.addProperty("tagged", holder.is(StructureTags.VILLAGE));
        line.addProperty("chunk", start.getChunkPos().toString());
        line.add("box", corners(start.getBoundingBox()));
        JsonArray pieces = new JsonArray();
        for (StructurePiece piece : start.getPieces()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", GroundworkQa.templateName(piece));
            entry.add("box", corners(piece.getBoundingBox()));
            entry.addProperty("rigid", !(piece instanceof PoolElementStructurePiece pool)
                    || pool.getElement().getProjection() == StructureTemplatePool.Projection.RIGID);
            PieceTemplate template = PieceTemplate.of(piece);
            if (template != null) {
                PieceAnatomy anatomy = template.anatomy();
                entry.addProperty("kind", anatomy.kind().name());
                entry.addProperty("walled", anatomy.isWalled());
                entry.addProperty("columns", anatomy.measures().footprint());
                entry.addProperty("fixed", template.fixedAtStart());
            }
            pieces.add(entry);
        }
        line.add("pieces", pieces);
        return line;
    }

    private static JsonArray corners(BoundingBox box) {
        JsonArray corners = new JsonArray();
        for (int value : new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()}) {
            corners.add(value);
        }
        return corners;
    }

    static int blockUse(CommandSourceStack source, String label) {
        StructureTemplateManager manager = source.getServer().getStructureTemplateManager();
        // Block, then template family, then {templates holding it, blocks in them}.
        Map<String, Map<String, int[]>> use = new TreeMap<>();
        for (Identifier id : manager.listTemplates().sorted().toList()) {
            StructureTemplate template = manager.get(id).orElse(null);
            List<StructureTemplate.Palette> palettes = template == null ? List.of() : ((StructureTemplateAccess) template).groundwork$palettes();
            if (palettes.isEmpty()) {
                continue;
            }
            String[] path = id.getPath().split("/");
            String family = path[0].equals("village") && path.length > 2 ? path[0] + "/" + path[1] : path[0];
            Map<String, Integer> inThisTemplate = new TreeMap<>();
            for (StructureTemplate.StructureBlockInfo info : palettes.getFirst().blocks()) {
                inThisTemplate.merge(BuiltInRegistries.BLOCK.getKey(info.state().getBlock()).toString(), 1, Integer::sum);
            }
            inThisTemplate.forEach((block, blocks) -> {
                int[] counts = use.computeIfAbsent(block, key -> new TreeMap<>()).computeIfAbsent(family, key -> new int[2]);
                counts[0]++;
                counts[1] += blocks;
            });
        }
        StringBuilder lines = new StringBuilder();
        use.forEach((block, families) -> {
            JsonObject line = new JsonObject();
            line.addProperty("block", block);
            JsonObject byFamily = new JsonObject();
            families.forEach((family, counts) -> byFamily.addProperty(family, counts[0] + " templates, " + counts[1] + " blocks"));
            line.add("families", byFamily);
            lines.append(line).append('\n');
        });
        write(label + ".jsonl", lines.toString(), source);
        return use.size();
    }

    static int floor(CommandSourceStack source, String label) {
        ServerLevel level = source.getLevel();
        JsonObject line = new JsonObject();
        line.addProperty("dimension", level.dimension().identifier().toString());
        line.addProperty("minY", level.getMinY());
        line.addProperty("height", level.getHeight());
        if (level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator) {
            line.addProperty("settings", generator.generatorSettings().unwrapKey().map(key -> key.identifier().toString()).orElse("inline"));
            line.addProperty("seaLevel", generator.getSeaLevel());
            line.addProperty("columnsWithAFloor", WorldFloor.columnsWithAFloor(generator, level.getChunkSource().randomState(), level));
            line.addProperty("columnsRead", WorldFloor.COLUMNS);
            line.addProperty("floorMissing", WorldFloor.isMissing(generator, level.getChunkSource().randomState(), level));
        } else {
            line.addProperty("settings", "not a noise generator");
        }
        Path file = Path.of("groundwork-qa", label + ".jsonl");
        try {
            Files.createDirectories(file.getParent());
            String earlier = Files.exists(file) ? Files.readString(file) : "";
            Files.writeString(file, earlier + line + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            source.sendFailure(Component.literal("Could not write " + file + ": " + e));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(line.toString()), false);
        return 1;
    }

    private static void write(String name, String text, CommandSourceStack source) {
        Path file = Path.of("groundwork-qa", name);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            source.sendFailure(Component.literal("Could not write " + file + ": " + e));
        }
    }
}
