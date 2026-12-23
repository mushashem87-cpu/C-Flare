package ac.grim.grimac.command.commands;

import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.shield.ConfidenceEngine;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.platform.api.sender.Sender;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;

/** {@code /cflare shield <player>}: shows the latest diagnostic Shield report. Read only. */
public class GrimShield implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("shield")
                        .permission("cflare.shield")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .handler(this::handle)
        );
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        PlayerSelector selector = context.getOrDefault("target", null);
        if (selector == null) return;
        PlatformPlayer target = selector.getSinglePlayer().getPlatformPlayer();
        if (target == null) {
            sender.sendMessage(Component.text("That player is not on this server.", NamedTextColor.RED));
            return;
        }
        String report = ConfidenceEngine.getShadowReport(target.getUniqueId());
        if (report == null) {
            sender.sendMessage(Component.text("No Shield data for that player yet.", NamedTextColor.GRAY));
            return;
        }
        for (String line : report.split("\n")) {
            sender.sendMessage(Component.text(line, NamedTextColor.GRAY));
        }
    }
}
