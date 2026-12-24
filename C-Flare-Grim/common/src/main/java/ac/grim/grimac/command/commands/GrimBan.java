package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.ban.BanManager;
import ac.grim.grimac.manager.ban.BanScreen;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * C-Flare built-in ban system:
 * /cflare ban &lt;player&gt; [reason]
 * /cflare tempban &lt;player&gt; &lt;duration&gt; [reason]
 * /cflare unban &lt;name&gt;
 * /cflare banlist
 * /cflare baninfo &lt;name|id&gt;
 * /cflare kick &lt;player&gt; [reason]
 * They can be used from punishment command lists, e.g. "cflare tempban %player% 7d Cheating (%check_name%)".
 * Reasons accept &amp; colour codes. The banned player sees the C-Flare ban screen with reason, duration and ban ID.
 */
public class GrimBan implements BuildableCommand {
    private static final String KEY = "cflare-ban-text";

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("ban")
                        .permission("cflare.ban")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(ctx -> applyBan(ctx, MuteManager.PERMANENT))
        );

        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("tempban")
                        .permission("cflare.ban")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .required("duration", StringParser.stringParser(), SuggestionProvider.blocking((ctx, in) -> List.of(
                                Suggestion.suggestion("1h"), Suggestion.suggestion("1d"),
                                Suggestion.suggestion("7d"), Suggestion.suggestion("30d"))))
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(this::handleTempBan)
        );

        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("unban")
                        .permission("cflare.ban")
                        .required("name", StringParser.stringParser(), SuggestionProvider.blocking((ctx, in) ->
                                BanManager.INSTANCE.listActive().stream()
                                        .map(e -> Suggestion.suggestion(e.name()))
                                        .toList()))
                        .handler(this::handleUnban)
        );

        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("banlist")
                        .permission("cflare.ban")
                        .handler(this::handleList)
        );

        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("baninfo")
                        .permission("cflare.ban")
                        .required("query", StringParser.stringParser())
                        .handler(this::handleInfo)
        );

        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("kick")
                        .permission("cflare.ban")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(this::handleKick)
        );
    }

    private void handleTempBan(@NotNull CommandContext<Sender> context) {
        String durationText = context.get("duration");
        long duration = MuteManager.parseDuration(durationText);
        if (duration == MuteManager.INVALID) {
            send(context.sender(), "%prefix% &cInvalid duration. Examples: 30m, 2h, 7d, 1w, 1d12h, perm");
            return;
        }
        applyBan(context, duration);
    }

    private void applyBan(CommandContext<Sender> context, long duration) {
        Sender sender = context.sender();
        PlayerSelector selector = context.get("target");
        Sender target = selector.getSinglePlayer();
        String reason = context.getOrDefault("reason", "No reason");

        BanManager.Entry entry = BanManager.INSTANCE.ban(target.getUniqueId(), target.getName(), duration, reason, sender.getName());

        String time = duration == MuteManager.PERMANENT ? "permanently" : "for " + MuteManager.formatDuration(duration);
        send(sender, "%prefix% &fBanned &#A02030" + target.getName() + " &f" + time + ". &7Reason: &f" + reason + " &8(#" + entry.id() + ")");
        String screen = BanScreen.banned(entry);
        ac.grim.grimac.manager.ban.BanAnimationService anim = ac.grim.grimac.manager.ban.BanAnimationService.get();
        if (anim == null || !anim.playAndKick(target.getUniqueId(), screen, reason, entry.id())) {
            kick(target.getUniqueId(), screen);
        }
    }

    private void handleKick(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        PlayerSelector selector = context.get("target");
        Sender target = selector.getSinglePlayer();
        String reason = context.getOrDefault("reason", "No reason");

        send(sender, "%prefix% &fKicked &#A02030" + target.getName() + "&f. &7Reason: &f" + reason);
        kick(target.getUniqueId(), BanScreen.kicked(reason));
    }

    private void handleUnban(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String name = context.get("name");
        BanManager.Entry entry = BanManager.INSTANCE.findByName(name);
        if (entry == null || !BanManager.INSTANCE.unban(entry.uuid())) {
            send(sender, "%prefix% &c" + name + " is not banned.");
            return;
        }
        send(sender, "%prefix% &fUnbanned &#A02030" + entry.name() + "&f. &8(#" + entry.id() + ")");
    }

    private void handleList(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        List<BanManager.Entry> list = BanManager.INSTANCE.listActive();
        if (list.isEmpty()) {
            send(sender, "%prefix% &fNo active bans.");
            return;
        }
        send(sender, "%prefix% &fActive bans &7(" + list.size() + ")&f:");
        for (BanManager.Entry e : list) {
            String left = e.isPermanent() ? "permanent" : MuteManager.formatDuration(e.remainingMillis()) + " left";
            send(sender, "&8- &#A02030" + e.name() + " &8#" + e.id() + " &7| &f" + left + " &7| &f" + e.reason() + " &7| by &f" + e.issuer());
        }
    }

    private void handleInfo(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String query = context.get("query");
        BanManager.Entry entry = BanManager.INSTANCE.findById(query);
        if (entry == null) entry = BanManager.INSTANCE.findByName(query);
        if (entry == null) {
            send(sender, "%prefix% &cNo active ban found for &f" + query + "&c.");
            return;
        }
        String left = entry.isPermanent() ? "permanent" : MuteManager.formatDuration(entry.remainingMillis()) + " left";
        send(sender, "%prefix% &fBan &8#" + entry.id() + " &7| &#A02030" + entry.name());
        send(sender, "&7Reason: &f" + entry.reason());
        send(sender, "&7Duration: &f" + left + " &7| By: &f" + entry.issuer());
    }

    /** Kicks an online player on the thread that owns him (Folia safe). Offline players are simply skipped. */
    private static void kick(UUID uuid, String screen) {
        PlatformPlayer player = GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromUUID(uuid);
        if (player == null) return;
        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().execute(player, GrimAPI.INSTANCE.getGrimPlugin(),
                () -> player.kickPlayer(screen), null, 1);
    }

    private static void send(Sender sender, String text) {
        sender.sendMessage(MessageUtil.getParsedComponent(sender, KEY, text));
    }
}
