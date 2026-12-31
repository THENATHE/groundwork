package com.thenathe.groundwork.command;

import com.mojang.brigadier.CommandDispatcher;
import com.thenathe.groundwork.Groundwork;
import com.thenathe.groundwork.config.GroundworkSettings;
import com.thenathe.groundwork.entrance.EntranceCommand;
import com.thenathe.groundwork.structure.StructureProfile;
import com.thenathe.groundwork.structure.StructureProfiles;
import com.thenathe.groundwork.terrain.NaturalHeights;
import java.util.Map;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * {@code /groundwork reload} re-reads the config; {@code /groundwork info} explains what Groundwork decided about
 * the structures at your position. Both need operator permission (cheats in singleplayer).
 */
public final class GroundworkCommand {
    private GroundworkCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("groundwork")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("reload").executes(context -> {
                    Groundwork.reload();
                    context.getSource().sendSuccess(() -> Component.literal("Groundwork settings reloaded. New chunks use them; existing terrain is unchanged."), true);
                    return 1;
                }))
                .then(Commands.literal("info").executes(context -> info(context.getSource())))
                .then(EntranceCommand.node()));
    }

    private static int info(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        Map<Structure, ?> structures = level.structureManager().getAllStructuresAt(pos);
        if (structures.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No structure here."), false);
            return 0;
        }
        GroundworkSettings settings = Groundwork.settings();
        NaturalHeights heights = NaturalHeights.of(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        int found = 0;
        for (Structure structure : structures.keySet()) {
            StructureStart start = level.structureManager().getStructureAt(pos, structure);
            if (start == null) {
                continue;
            }
            StructureProfile profile = StructureProfiles.get(start, settings, level.registryAccess(), heights);
            String summary = profile.id() + ": " + profile.role().name().toLowerCase() + " (" + profile.reason() + ")"
                    + " - terrain " + onOff(profile.terrain())
                    + ", foundations " + onOff(profile.foundations())
                    + ", grounding " + onOff(profile.grounding())
                    + (profile.terrain() ? ", " + profile.shape().buildings().size() + " buildings in " + profile.shape().sites().size() + " sites" + (profile.cutHills() ? ", cuts hills" : "") : "");
            source.sendSuccess(() -> Component.literal(summary), false);
            found++;
        }
        if (found == 0) {
            source.sendSuccess(() -> Component.literal("Inside a structure's reach, but not on one of its pieces."), false);
        }
        return found;
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }
}
