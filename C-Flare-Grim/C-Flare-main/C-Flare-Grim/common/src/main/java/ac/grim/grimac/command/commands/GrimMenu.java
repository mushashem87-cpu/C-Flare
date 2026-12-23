package ac.grim.grimac.command.commands;

import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.control.ControlMenu;
import ac.grim.grimac.manager.resourcepack.PackIcons;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.jetbrains.annotations.NotNull;

public final class GrimMenu implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(commandManager.commandBuilder("cflare", "cf", "cflareac")
                .literal("menu")
                .permission("cflare.menu")
                .optional("section", StringParser.stringParser())
                .handler(this::handle));
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String section = context.getOrDefault("section", "home");
        if (ControlMenu.open(sender, section)) return;

        sender.sendMessage(Component.text(PackIcons.WORDMARK + " C-FLARE CONTROL", NamedTextColor.LIGHT_PURPLE));
        sender.sendMessage(link("Players", "/cflare list players", "Open the online player list"));
        sender.sendMessage(link("Replay Vault", "/cflare replay list", "Browse saved forensic replays"));
        sender.sendMessage(link("Performance", "/cflare perf", "View prediction performance"));
        sender.sendMessage(link("Version", "/cflare version", "View build and platform information"));
        sender.sendMessage(Component.text("Paper provides the full inventory interface; this platform uses the command menu.", NamedTextColor.GRAY));
    }

    private static Component link(String label, String command, String hover) {
        return Component.text("  [ " + label + " ]", NamedTextColor.AQUA)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(hover, NamedTextColor.GRAY)));
    }
}
