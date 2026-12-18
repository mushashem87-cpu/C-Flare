package ac.grim.grimac.command.commands;

import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * C-Flare command centre: {@code /cflare}, {@code /cflare help}.
 * <p>
 * The help screen is built in code from a registry, so it always matches the real commands and only shows
 * the commands the sender is allowed to use. Every command is clickable (puts it into the chat bar) and has a hover.
 */
public class GrimHelp implements BuildableCommand {
    private static final TextColor MAROON = TextColor.color(0x800000);
    private static final TextColor LIGHT_MAROON = TextColor.color(0xA02030);

    /** One help line. {@code permission} is the node needed to see/use it. */
    private record Entry(String category, String syntax, String description, String permission) {
        String suggestion() {
            int cut = syntax.indexOf(" <");
            int cut2 = syntax.indexOf(" [");
            int end = syntax.length();
            if (cut >= 0) end = Math.min(end, cut);
            if (cut2 >= 0) end = Math.min(end, cut2);
            String base = syntax.substring(0, end);
            return end == syntax.length() ? base : base + " ";
        }
    }

    private static final List<Entry> ENTRIES = List.of(
            new Entry("Alerts", "/cflare alerts", "Toggle violation alerts for yourself", "cflare.alerts"),
            new Entry("Alerts", "/cflare verbose", "Show every flag to you, without buffers", "cflare.verbose"),
            new Entry("Alerts", "/cflare brands", "Toggle client brand notices on join", "cflare.brand"),
            new Entry("Alerts", "/cflare sendalert <message>", "Send a custom alert to staff", "cflare.sendalert"),

            new Entry("Players", "/cflare profile <player>", "View ping, version, brand and sensitivity", "cflare.profile"),
            new Entry("Players", "/cflare spectate <player>", "Spectate a player (invisible to checks)", "cflare.spectate"),
            new Entry("Players", "/cflare stopspectating", "Return from spectating", "cflare.spectate"),
            new Entry("Players", "/cflare history <player>", "Session history, newest first", "cflare.history"),
            new Entry("Players", "/cflare list <list>", "Show lists of specific data", "cflare.list"),

            new Entry("Moderation", "/cflare exempt <player> [duration] [reason]", "Stop all checks on a player", "cflare.exemptmanage"),
            new Entry("Moderation", "/cflare unexempt <player>", "Check the player again (from his next join)", "cflare.exemptmanage"),
            new Entry("Moderation", "/cflare exemptlist", "Show exempt players", "cflare.exemptmanage"),
            new Entry("Moderation", "/cflare mute <player> [reason]", "Permanent built-in mute", "cflare.mute"),
            new Entry("Moderation", "/cflare tempmute <player> <duration> [reason]", "Temporary built-in mute (30m, 2h, 7d)", "cflare.mute"),
            new Entry("Moderation", "/cflare unmute <player>", "Remove a mute", "cflare.mute"),
            new Entry("Moderation", "/cflare mutelist", "Show muted players", "cflare.mute"),
            new Entry("Moderation", "/cflare ban <player> [reason]", "Permanent built-in ban with the C-Flare ban screen", "cflare.ban"),
            new Entry("Moderation", "/cflare tempban <player> <duration> [reason]", "Temporary built-in ban (30m, 2h, 7d)", "cflare.ban"),
            new Entry("Moderation", "/cflare unban <name>", "Remove a ban", "cflare.ban"),
            new Entry("Moderation", "/cflare banlist", "Show banned players", "cflare.ban"),
            new Entry("Moderation", "/cflare baninfo <name|id>", "Details of a ban", "cflare.ban"),
            new Entry("Moderation", "/cflare kick <player> [reason]", "Kick with the C-Flare screen", "cflare.ban"),

            new Entry("System", "/cflare info", "Plugin status overview", "cflare.help"),
            new Entry("System", "/cflare version", "Show the installed version", "cflare.version"),
            new Entry("System", "/cflare reload", "Reload the configuration", "cflare.reload"),
            new Entry("System", "/cflare perf", "Developer: ms per prediction", "cflare.performance"),
            new Entry("System", "/cflare debug [player]", "Developer: prediction output", "cflare.debug"),
            new Entry("System", "/cflare log <id>", "Upload a debug log for a prediction flag", "cflare.log"),
            new Entry("System", "/cflare dump", "Generate a debug dump", "cflare.dump"),
            new Entry("System", "/cflare testwebhook", "Send a test Discord webhook message", "cflare.testwebhook")
    );

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        // /cflare
        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .permission("cflare.help")
                        .handler(this::handleHelp)
        );
        // /cflare help
        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("help", Description.of("Display help information"))
                        .permission("cflare.help")
                        .handler(this::handleHelp)
        );
    }

    private void handleHelp(@NotNull CommandContext<Sender> context) {
        send(context.sender());
    }

    static void send(Sender sender) {
        // category -> visible entries (insertion ordered)
        Map<String, List<Entry>> visible = new LinkedHashMap<>();
        int total = 0;
        for (Entry entry : ENTRIES) {
            if (!sender.hasPermission(entry.permission())) continue;
            visible.computeIfAbsent(entry.category(), k -> new ArrayList<>()).add(entry);
            total++;
        }

        Component line = Component.text("\u2501".repeat(24), MAROON);
        sender.sendMessage(Component.empty());
        sender.sendMessage(line);
        sender.sendMessage(Component.text()
                .append(MessageUtil.miniMessage("%prefix%"))
                .append(Component.text(" Command center ", NamedTextColor.GRAY))
                .append(Component.text("\u2022 ", NamedTextColor.DARK_GRAY))
                .append(Component.text(total + " available", NamedTextColor.WHITE))
                .build());
        sender.sendMessage(line);

        for (Map.Entry<String, List<Entry>> category : visible.entrySet()) {
            sender.sendMessage(Component.text("\u258E " + category.getKey(), MAROON).decorate(TextDecoration.BOLD));
            for (Entry entry : category.getValue()) {
                sender.sendMessage(Component.text()
                        .append(Component.text("  " + entry.syntax(), LIGHT_MAROON)
                                .clickEvent(ClickEvent.suggestCommand(entry.suggestion()))
                                .hoverEvent(HoverEvent.showText(Component.text()
                                        .append(Component.text(entry.syntax(), LIGHT_MAROON))
                                        .append(Component.newline())
                                        .append(Component.text(entry.description(), NamedTextColor.GRAY))
                                        .append(Component.newline())
                                        .append(Component.text("Permission: ", NamedTextColor.DARK_GRAY))
                                        .append(Component.text(entry.permission(), NamedTextColor.WHITE))
                                        .append(Component.newline())
                                        .append(Component.text("Click to put it in your chat bar", NamedTextColor.DARK_GRAY))
                                        .build())))
                        .append(Component.text(" - ", NamedTextColor.DARK_GRAY))
                        .append(Component.text(entry.description(), NamedTextColor.GRAY))
                        .build());
            }
        }
        sender.sendMessage(line);
        sender.sendMessage(Component.text("Aliases: /cf, /cflareac", NamedTextColor.DARK_GRAY));
    }
}
