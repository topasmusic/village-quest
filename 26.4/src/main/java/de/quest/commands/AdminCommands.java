package de.quest.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionProviderCheck;

public final class AdminCommands {
    public static final PermissionProviderCheck<CommandSourceStack> OPERATOR =
            Commands.hasPermission(CommandPermissionLevels.LEVEL_MODERATORS);

    private AdminCommands() {}

    // Vanilla serializes the permission level. Retain the player-list check at execution
    // because a command source can acquire a different player via /execute as.
    static Command<CommandSourceStack> guard(Command<CommandSourceStack> command) {
        return context -> {
            var source = context.getSource();
            if (canManageRespawn(source)) {
                return command.run(context);
            }
            source.sendFailure(Component.translatable("command.failed"));
            return 0;
        };
    }

    static CommandNode<CommandSourceStack> guardTree(ArgumentBuilder<CommandSourceStack, ?> root) {
        return guardNode(root.build());
    }

    private static CommandNode<CommandSourceStack> guardNode(CommandNode<CommandSourceStack> node) {
        var builder = node.createBuilder();
        if (node.getCommand() != null) {
            builder.executes(guard(node.getCommand()));
        }
        for (var child : node.getChildren()) {
            builder.then(guardNode(child));
        }
        return builder.build();
    }

    public static void register() {
    }

    public static boolean canManageRespawn(CommandSourceStack source) {
        var player = source.getPlayer();
        if (player == null) {
            return true;
        }
        return source.getServer().getPlayerList().isOp(player.nameAndId());
    }
}
