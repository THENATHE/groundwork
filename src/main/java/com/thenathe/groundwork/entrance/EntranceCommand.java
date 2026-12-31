package com.thenathe.groundwork.entrance;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.thenathe.groundwork.api.SurfacePart;
import com.thenathe.groundwork.api.SurfaceParts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** {@code /groundwork entrances [radius]}: lists the surface parts near the one who asks, read through the public API. */
public final class EntranceCommand {
    private static final int DEFAULT_RADIUS = 256;
    private static final int MAX_RADIUS = 4096;
    private static final int MAX_LINES = 12;

    private EntranceCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("entrances")
                .executes(context -> list(context.getSource(), DEFAULT_RADIUS))
                .then(Commands.argument("radius", IntegerArgument.integer(1, MAX_RADIUS))
                        .executes(context -> list(context.getSource(), IntegerArgument.getInteger(context, "radius"))));
    }

    private static int list(CommandSourceStack source, int radius) {
        BlockPos here = BlockPos.containing(source.getPosition());
        BoundingBox area = new BoundingBox(here.getX() - radius, here.getY(), here.getZ() - radius, here.getX() + radius, here.getY(), here.getZ() + radius);
        List<SurfacePart> parts = new ArrayList<>(SurfaceParts.within(source.getLevel(), area));
        if (parts.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No entrances known within " + radius + " blocks. Only generated chunks count."), false);
            return 0;
        }
        parts.sort(Comparator.comparingDouble(part -> part.door().distSqr(here)));
        source.sendSuccess(() -> Component.literal(parts.size() + (parts.size() == 1 ? " entrance" : " entrances") + " within " + radius + " blocks:"), false);
        for (SurfacePart part : parts.subList(0, Math.min(parts.size(), MAX_LINES))) {
            BlockPos door = part.door();
            String line = "  " + part.design().getPath().substring(part.design().getPath().lastIndexOf('/') + 1).replace('_', ' ')
                    + " over " + part.structure() + ": door at " + door.getX() + " " + door.getY() + " " + door.getZ()
                    + " facing " + part.doorFacing().getName() + ", " + (int) Math.sqrt(door.distSqr(here)) + " blocks away";
            source.sendSuccess(() -> Component.literal(line), false);
        }
        if (parts.size() > MAX_LINES) {
            source.sendSuccess(() -> Component.literal("  and " + (parts.size() - MAX_LINES) + " more further away."), false);
        }
        return parts.size();
    }
}
