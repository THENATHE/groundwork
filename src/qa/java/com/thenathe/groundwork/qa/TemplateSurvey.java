package com.thenathe.groundwork.qa;

import com.google.gson.JsonObject;
import com.thenathe.groundwork.mixin.StructureTemplateAccess;
import com.thenathe.groundwork.structure.BlockTraits;
import com.thenathe.groundwork.structure.PieceAnatomies;
import com.thenathe.groundwork.structure.PieceAnatomy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * {@code /gwqa templates <label>}: reads every structure template the server knows and writes, one line each, what
 * {@link PieceAnatomy} makes of it together with the template's blocks as a grid of trait letters. The criteria in
 * {@code PieceReading} were chosen on this output for the vanilla templates; run it again after changing them.
 */
final class TemplateSurvey {
    private static final String LETTERS = ".MKETLPFtW";

    private TemplateSurvey() {
    }

    static int run(CommandSourceStack source, String label) {
        StructureTemplateManager manager = source.getServer().getStructureTemplateManager();
        List<Identifier> ids = manager.listTemplates().sorted().toList();
        StringBuilder lines = new StringBuilder();
        int read = 0;
        for (Identifier id : ids) {
            StructureTemplate template = manager.get(id).orElse(null);
            if (template == null) {
                continue;
            }
            lines.append(describe(id, template)).append('\n');
            read++;
        }
        Path file = Path.of("groundwork-qa", label + ".jsonl");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            source.sendFailure(Component.literal("Could not write " + file + ": " + e));
            return 0;
        }
        int total = read;
        source.sendSuccess(() -> Component.literal("Read " + total + " templates"), false);
        return read;
    }

    private static JsonObject describe(Identifier id, StructureTemplate template) {
        Vec3i size = template.getSize();
        PieceAnatomy anatomy = PieceAnatomies.of(template);
        PieceAnatomy.Measures measures = anatomy.measures();
        JsonObject line = new JsonObject();
        line.addProperty("id", id.toString());
        line.addProperty("size", size.getX() + " " + size.getY() + " " + size.getZ());
        line.addProperty("kind", anatomy.kind().name());
        line.addProperty("base", anatomy.base().name());
        line.addProperty("restRow", anatomy.restRow());
        line.addProperty("walled", anatomy.isWalled());
        line.addProperty("wideBase", anatomy.hasWideBase());
        line.addProperty("restShare", Math.round(measures.restShare() * 100) / 100.0);
        line.addProperty("measures", measures.toString());
        List<StructureTemplate.Palette> palettes = ((StructureTemplateAccess) template).groundwork$palettes();
        long cells = (long) size.getX() * size.getY() * size.getZ();
        if (!palettes.isEmpty() && cells <= 200_000) {
            char[] grid = new char[(int) cells];
            java.util.Arrays.fill(grid, '.');
            for (StructureTemplate.StructureBlockInfo info : palettes.getFirst().blocks()) {
                BlockPos pos = info.pos();
                grid[(pos.getY() * size.getZ() + pos.getZ()) * size.getX() + pos.getX()] = LETTERS.charAt(BlockTraits.of(info.state()).ordinal());
            }
            line.addProperty("grid", new String(grid));
        }
        return line;
    }
}
