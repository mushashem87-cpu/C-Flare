package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.exempt.ExemptManager;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * C-Flare built-in exemption commands (no permission plugin needed):
 * /cflare exempt &lt;player&gt; [duration] [reason]  - exempt (permanent when no duration is given)
 * /cflare unexempt &lt;name&gt;                      - remove the exemption
 * /cflare exemptlist                           - show active exemptions
 *
 * An exempt player is skipped by every check, alert and punishment.
 * The list is saved in exempts.tsv and re-applied when the player joins.
 */
public class GrimExempt implements BuildableCommand {
    private static final String KEY = "cflare-exempt-text";
    private static final String PERMISSION = "cflare.exemptmanage";

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("exempt")
                        .permission(PERMISSION)
                        .required("target", arguments.singlePlayerSelectorParser())
                        .optional("duration", StringParser.stringParser(), SuggestionProvider.blocking((ctx, in) -> List.of(
                                Suggestion.suggestion("10m"), Suggestion.suggestion("1h"),
                                Suggestion.suggestion("1d"), Suggestion.suggestion("7d"),
                                Suggestion.suggestion("perm"))))
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(this::handleExempt)
        );

        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("unexempt")
                        .permission(PERMISSION)
                        .required("name", StringParser.stringParser(), SuggestionProvider.blocking((ctx, in) ->
                                ExemptManager.INSTANCE.listActive().stream()
                                        .map(e -> Suggestion.suggestion(e.name()))
                                        .toList()))
                        .handler(this::handleUnexempt)
        );

        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("exemptlist")
                        .permission(PERMISSION)
                        .handler(this::handleList)
        );
    }

    private void handleExempt(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        PlayerSelector selector = context.get("target");
        Sender target = selector.getSinglePlayer();

        String durationText = context.getOrDefault("duration", "perm");
        long duration = MuteManager.parseDuration(durationText);
        if (duration == MuteManager.INVALID) {
            send(sender, "%prefix% &cInvalid duration. Examples: 30m, 2h, 7d, 1w, 1d12h, perm");
            return;
        }
        String reason = context.getOrDefault("reason", "No reason");

        UUID uuid = target.getUniqueId();
        ExemptManager.INSTANCE.add(uuid, target.getName(), duration, reason, sender.getName());
        boolean liveNow = GrimAPI.INSTANCE.getPlayerDataManager().exemptOnline(uuid);

        String time = duration == ExemptManager.PERMANENT ? "permanently" : "for " + MuteManager.formatDuration(duration);
        send(sender, "%prefix% &#A02030" + target.getName() + " &fis now exempt from all checks " + time + ". &7Reason: &f" + reason
                + (liveNow ? "" : " &8(applies when he joins)"));

        broadcast("&#800000&lExempt &8» &f" + target.getName() + " &7exempted " + time
                + " &7by &f" + sender.getName() + " &8(&7" + reason + "&8)");
    }

    private void handleUnexempt(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String name = context.get("name");
        ExemptManager.Entry entry = ExemptManager.INSTANCE.findByName(name);
        if (entry == null || !ExemptManager.INSTANCE.remove(entry.uuid())) {
            send(sender, "%prefix% &c" + name + " is not on the exempt list.");
            return;
        }
        GrimAPI.INSTANCE.getPlayerDataManager().clearExemptionOnline(entry.uuid());
        send(sender, "%prefix% &#A02030" + entry.name() + " &fis no longer exempt. &7Checks start again when he rejoins.");

        broadcast("&#800000&lExempt &8» &f" + entry.name() + " &7is checked again &8(removed by &f" + sender.getName() + "&8)");
    }

    private void handleList(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        List<ExemptManager.Entry> list = ExemptManager.INSTANCE.listActive();
        if (list.isEmpty()) {
            send(sender, "%prefix% &fNo exempt players.");
            return;
        }
        send(sender, "%prefix% &fExempt players &7(" + list.size() + ")&f:");
        for (ExemptManager.Entry e : list) {
            String left = e.isPermanent() ? "permanent" : MuteManager.formatDuration(e.remainingMillis()) + " left";
            send(sender, "&8- &#A02030" + e.name() + " &7| &f" + left + " &7| &f" + e.reason() + " &7| by &f" + e.issuer());
        }
    }

    /** Tells every staff member with alerts enabled (and the console) that the exempt list changed. */
    private static void broadcast(String text) {
        try {
            Component message = MessageUtil.miniMessage(text);
            GrimAPI.INSTANCE.getAlertManager().sendAlert(message, null);
        } catch (RuntimeException ignored) {
            // never let a notification break the command
        }
    }

    private static void send(Sender sender, String text) {
        sender.sendMessage(MessageUtil.getParsedComponent(sender, KEY, text));
    }
}
