package ac.grim.grimac.command.commands;

import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

import ac.grim.grimac.platform.api.command.PlayerSelector;

import java.util.List;

/**
 * C-Flare built-in mute commands:
 * /grim mute &lt;player&gt; [reason]
 * /grim tempmute &lt;player&gt; &lt;duration&gt; [reason]
 * /grim unmute &lt;player&gt;
 * /grim mutelist
 * They can also be used from punishment command lists, e.g. "grim tempmute %player% 30m Cheating".
 */
public class GrimMute implements BuildableCommand {
    private static final String KEY = "cflare-mute-text";

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("mute")
                        .permission("grim.mute")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(this::handleMute)
        );

        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("tempmute")
                        .permission("grim.mute")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .required("duration", StringParser.stringParser(), SuggestionProvider.blocking((ctx, in) -> List.of(
                                Suggestion.suggestion("10m"), Suggestion.suggestion("1h"),
                                Suggestion.suggestion("1d"), Suggestion.suggestion("7d"))))
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(this::handleTempMute)
        );

        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("unmute")
                        .permission("grim.mute")
                        .required("name", StringParser.stringParser(), SuggestionProvider.blocking((ctx, in) ->
                                MuteManager.INSTANCE.listActive().stream()
                                        .map(e -> Suggestion.suggestion(e.name()))
                                        .toList()))
                        .handler(this::handleUnmute)
        );

        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("mutelist")
                        .permission("grim.mute")
                        .handler(this::handleList)
        );
    }

    private void handleMute(@NotNull CommandContext<Sender> context) {
        applyMute(context, MuteManager.PERMANENT);
    }

    private void handleTempMute(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String durationText = context.get("duration");
        long duration = MuteManager.parseDuration(durationText);
        if (duration == MuteManager.INVALID) {
            send(sender, "%prefix% &cInvalid duration. Examples: 30s, 10m, 2h, 7d, 1w, 1d12h, perm");
            return;
        }
        applyMute(context, duration);
    }

    private void applyMute(CommandContext<Sender> context, long duration) {
        Sender sender = context.sender();
        PlayerSelector selector = context.get("target");
        Sender target = selector.getSinglePlayer();
        String reason = context.getOrDefault("reason", "No reason");

        MuteManager.INSTANCE.mute(target.getUniqueId(), target.getName(), duration, reason, sender.getName());

        String time = duration == MuteManager.PERMANENT ? "permanently" : "for " + MuteManager.formatDuration(duration);
        send(sender, "%prefix% &fMuted &b" + target.getName() + " &f" + time + ". &7Reason: &f" + reason);
        send(target, "%prefix% &cYou have been muted " + time + ". &7Reason: &f" + reason);
    }

    private void handleUnmute(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String name = context.get("name");
        MuteManager.Entry entry = MuteManager.INSTANCE.findByName(name);
        if (entry == null || !MuteManager.INSTANCE.unmute(entry.uuid())) {
            send(sender, "%prefix% &c" + name + " is not muted.");
            return;
        }
        send(sender, "%prefix% &fUnmuted &b" + entry.name() + "&f.");
    }

    private void handleList(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        List<MuteManager.Entry> list = MuteManager.INSTANCE.listActive();
        if (list.isEmpty()) {
            send(sender, "%prefix% &fNo active mutes.");
            return;
        }
        send(sender, "%prefix% &fActive mutes &7(" + list.size() + ")&f:");
        for (MuteManager.Entry e : list) {
            String left = e.isPermanent() ? "permanent" : MuteManager.formatDuration(e.remainingMillis()) + " left";
            send(sender, "&8- &b" + e.name() + " &7| &f" + left + " &7| &f" + e.reason() + " &7| by &f" + e.issuer());
        }
    }

    private static void send(Sender sender, String text) {
        sender.sendMessage(MessageUtil.getParsedComponent(sender, KEY, text));
    }
}
