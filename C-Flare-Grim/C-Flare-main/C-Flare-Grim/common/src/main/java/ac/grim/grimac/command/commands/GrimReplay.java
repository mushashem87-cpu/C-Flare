package ac.grim.grimac.command.commands;

import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.replay.ReplayLibrary;
import ac.grim.grimac.manager.replay.ReplayRecorder;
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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Read-only commands for browsing replay files saved by ReplayRecorder. */
public final class GrimReplay implements BuildableCommand {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(commandManager.commandBuilder("cflare", "cf", "cflareac")
                .literal("replay")
                .permission("cflare.replay")
                .handler(this::list));

        commandManager.command(commandManager.commandBuilder("cflare", "cf", "cflareac")
                .literal("replay")
                .literal("list")
                .permission("cflare.replay")
                .handler(this::list));

        commandManager.command(commandManager.commandBuilder("cflare", "cf", "cflareac")
                .literal("replay")
                .literal("info")
                .permission("cflare.replay")
                .required("file", StringParser.stringParser())
                .handler(this::info));
    }

    private void list(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        List<ReplayLibrary.ReplayFileInfo> files = ReplayRecorder.listSavedReplays(20);
        sender.sendMessage(Component.text("C-FLARE / REPLAY VAULT", NamedTextColor.LIGHT_PURPLE));
        if (files.isEmpty()) {
            sender.sendMessage(Component.text("No saved replays found. Replays are written when a ban snapshot is saved.", NamedTextColor.GRAY));
            return;
        }
        sender.sendMessage(Component.text("Showing " + files.size() + " most recent replay(s):", NamedTextColor.GRAY));
        for (ReplayLibrary.ReplayFileInfo file : files) {
            Component line = Component.text("  • " + file.fileName(), NamedTextColor.AQUA)
                    .append(Component.text("  " + formatBytes(file.sizeBytes()), NamedTextColor.DARK_GRAY))
                    .clickEvent(ClickEvent.runCommand("/cflare replay info " + file.fileName()))
                    .hoverEvent(HoverEvent.showText(Component.text("Click for replay metadata", NamedTextColor.GRAY)));
            sender.sendMessage(line);
        }
    }

    private void info(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String name = context.getOrDefault("file", "");
        ReplayLibrary.ReplayFileInfo file = ReplayRecorder.findSavedReplay(name);
        if (file == null) {
            sender.sendMessage(Component.text("Replay not found. Use /cflare replay list.", NamedTextColor.RED));
            return;
        }
        sender.sendMessage(Component.text("REPLAY / " + file.fileName(), NamedTextColor.LIGHT_PURPLE));
        sender.sendMessage(Component.text("Size: " + formatBytes(file.sizeBytes()), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("Modified: " + DATE.format(Instant.ofEpochMilli(file.modifiedAtMs())), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("Stored in the server replay folder. This command is read-only.", NamedTextColor.DARK_GRAY));
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
