package ac.grim.grimac.command.commands;

import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.discord.DiscordLinkStore;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;

/**
 * In-game Discord configuration command for C-Flare:
 * <ul>
 *   <li>{@code /dislink} — shows current Discord invite &amp; webhook status.</li>
 *   <li>{@code /dislink <inviteUrl>} — sets the Discord invite shown on ban screens.</li>
 *   <li>{@code /dislink clear} — clears the saved Discord invite link.</li>
 *   <li>{@code /dislink webhook <webhookUrl>} — sets the Discord webhook URL for flag &amp; ban alerts and sends a test embed.</li>
 *   <li>{@code /dislink webhook clear} — disables Discord webhook alerts.</li>
 *   <li>{@code /dislink test} — sends a test alert embed to the configured webhook.</li>
 * </ul>
 * Also available under {@code /cflare dislink ...}.
 */
public class GrimDislink implements BuildableCommand {
    private static final String KEY = "cflare-dislink";
    private static final String PERM = "cflare.discord";

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        registerAll(commandManager, commandManager.commandBuilder("dislink"));
        registerAll(commandManager, commandManager.commandBuilder("cflare", "cf", "cflareac").literal("dislink"));
    }

    private void registerAll(CommandManager<Sender> commandManager, Command.Builder<Sender> base) {
        commandManager.command(
                base.permission(PERM)
                        .handler(this::showStatus)
        );
        commandManager.command(
                base.permission(PERM)
                        .literal("clear")
                        .handler(this::clearInvite)
        );
        commandManager.command(
                base.permission(PERM)
                        .literal("test")
                        .handler(this::testWebhook)
        );
        commandManager.command(
                base.permission(PERM)
                        .literal("webhook")
                        .literal("clear")
                        .handler(this::clearWebhook)
        );
        commandManager.command(
                base.permission(PERM)
                        .literal("webhook")
                        .required("url", StringParser.greedyStringParser())
                        .handler(this::setWebhook)
        );
        commandManager.command(
                base.permission(PERM)
                        .required("url", StringParser.greedyStringParser())
                        .handler(this::setInvite)
        );
    }

    private void showStatus(CommandContext<Sender> ctx) {
        Sender sender = ctx.sender();
        String invite = DiscordLinkStore.getInvite();
        String webhook = DiscordLinkStore.getMaskedWebhook();
        send(sender, "&8&m--------------------------------");
        send(sender, "&4&l✦ &c&lC-FLARE &fDiscord Settings");
        send(sender, "&7Invite Link: &b" + (invite.isBlank() ? "&cNot set" : invite));
        send(sender, "&7Webhook Alerts: &a" + webhook);
        send(sender, "&7Usage:");
        send(sender, "&f  /dislink &b<https://discord.gg/...>");
        send(sender, "&f  /dislink webhook &b<https://discord.com/api/webhooks/...>");
        send(sender, "&f  /dislink test &7| &f/dislink clear &7| &f/dislink webhook clear");
        send(sender, "&8&m--------------------------------");
    }

    private void setInvite(CommandContext<Sender> ctx) {
        Sender sender = ctx.sender();
        String url = ctx.get("url");
        if (url != null) url = url.trim();

        if (!DiscordLinkStore.isValidInvite(url)) {
            send(sender, "&cInvalid link. Use a full URL like &bhttps://discord.gg/yourserver");
            return;
        }
        DiscordLinkStore.setInvite(url);
        send(sender, "&aDiscord invite link saved! &7Ban screen will now show: &b" + url);
    }

    private void clearInvite(CommandContext<Sender> ctx) {
        DiscordLinkStore.setInvite("");
        send(ctx.sender(), "&eDiscord invite link cleared.");
    }

    private void setWebhook(CommandContext<Sender> ctx) {
        Sender sender = ctx.sender();
        String url = ctx.get("url");
        if (url != null) url = url.trim();

        if (!DiscordLinkStore.isValidWebhook(url)) {
            send(sender, "&cInvalid Discord webhook URL. Must start with &bhttps://discord.com/api/webhooks/...");
            return;
        }
        DiscordLinkStore.setWebhook(url);
        send(sender, "&aDiscord webhook saved! &7Sending test alert...");
        DiscordLinkStore.sendTestEmbed(sender.getName()).thenAccept(ok -> {
            if (ok) {
                send(sender, "&aWebhook test delivered successfully!");
            } else {
                send(sender, "&cWebhook saved, but the test message failed. Check console & URL.");
            }
        });
    }

    private void clearWebhook(CommandContext<Sender> ctx) {
        DiscordLinkStore.setWebhook("");
        send(ctx.sender(), "&eDiscord webhook alerts disabled.");
    }

    private void testWebhook(CommandContext<Sender> ctx) {
        Sender sender = ctx.sender();
        if (DiscordLinkStore.getWebhook().isBlank()) {
            send(sender, "&cNo webhook configured. Run &f/dislink webhook <url> &cfirst.");
            return;
        }
        send(sender, "&7Sending test alert to Discord...");
        DiscordLinkStore.sendTestEmbed(sender.getName()).thenAccept(ok -> {
            if (ok) {
                send(sender, "&aWebhook test delivered successfully!");
            } else {
                send(sender, "&cWebhook test failed. Check console & webhook URL.");
            }
        });
    }

    private static void send(Sender sender, String legacyText) {
        sender.sendMessage(MessageUtil.getParsedComponent(sender, KEY, legacyText));
    }
}
