package ac.grim.grimac.manager.ban;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.discord.DiscordLinkStore;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.manager.resourcepack.EmbeddedPackServer;
import ac.grim.grimac.manager.resourcepack.PackIcons;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Builds the multi-line screen a banned / kicked player sees. Plain legacy colour codes (section sign) are used on
 * purpose: they work on every client version and every platform without any text library.
 * <p>
 * Config keys (config.yml, all optional): {@code ban-screen.appeal} (link or text, empty = hidden),
 * {@code ban-screen.discord} (Discord invite link, empty = hidden), {@code ban-screen.show-discord-on-kick},
 * {@code ban-screen.footer} (extra line, empty = hidden), {@code ban-screen.title}.
 */
public final class BanScreen {
    private static final String S = "\u00A7";
    private static final String BAR = S + "8" + S + "m" + " ".repeat(46) + S + "r";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private BanScreen() {
    }

    public static String banned(BanManager.Entry entry) {
        String duration = entry.isPermanent() ? "Permanent" : MuteManager.formatDuration(entry.remainingMillis()) + " left";
        String expires = entry.isPermanent() ? "Never" : DATE.format(Instant.ofEpochMilli(entry.expiresAt()));
        return build(
                S + "c" + S + "lYou are banned from this server",
                entry.reason(), duration, expires, "#" + entry.id(), true);
    }

    public static String kicked(String reason) {
        return build(S + "e" + S + "lYou were kicked from this server", reason, null, null, null, false);
    }

    private static String build(String headline, String reason, String duration, String expires, String id, boolean showAppeal) {
        String title = config("ban-screen.title", "C-FLARE");
        String appeal = showAppeal ? config("ban-screen.appeal", "") : ""; // a kick is not a ban: nothing to appeal
        boolean showDiscordOnKick = "true".equalsIgnoreCase(config("ban-screen.show-discord-on-kick", "false"));
        String discord = (showAppeal || showDiscordOnKick) ? DiscordLinkStore.getInvite() : "";
        boolean replaySaved = showAppeal && !"false".equalsIgnoreCase(config("replay.enabled", "true"));
        String footer = config("ban-screen.footer", "");

        StringBuilder sb = new StringBuilder();
        sb.append(BAR).append('\n');
        boolean icons = EmbeddedPackServer.useIcons();
        if (icons) {
            sb.append(PackIcons.OWNER).append(' ').append(PackIcons.WORDMARK).append(' ').append(PackIcons.IRAQ).append('\n');
        } else {
            sb.append(S).append("4").append(S).append("l\u2726 ").append(S).append("c").append(S).append("l").append(title)
                    .append(' ').append(S).append("4").append(S).append("l\u2726").append('\n');
        }
        sb.append(S).append("r\n");
        sb.append(headline).append('\n');
        sb.append(S).append("r\n");
        sb.append(S).append("7Reason: ").append(S).append("f").append(color(reason)).append('\n');
        if (duration != null) sb.append(S).append("7Duration: ").append(S).append("f").append(duration).append('\n');
        if (expires != null) sb.append(S).append("7Expires: ").append(S).append("f").append(expires).append('\n');
        if (id != null) sb.append(S).append("7Ban ID: ").append(S).append("f").append(id).append('\n');
        if (id != null && replaySaved) sb.append(icons ? PackIcons.REPLAY + " " : "").append(S).append("7Replay: ").append(S).append("aSaved ").append(S).append("7(").append(id).append(")\n");
        if (!discord.isBlank() || !appeal.isBlank()) {
            sb.append(S).append("r\n");
            if (!discord.isBlank()) sb.append(icons ? PackIcons.DISCORD + " " : "").append(S).append("7Discord: ").append(S).append("b").append(discord).append('\n');
            if (!appeal.isBlank()) sb.append(S).append("7Appeal: ").append(S).append("b").append(appeal).append('\n');
        }
        if (!footer.isBlank()) sb.append(S).append("8").append(color(footer)).append('\n');
        sb.append(BAR);
        return sb.toString();
    }

    /** Turns &amp; colour codes written by staff into section sign codes. */
    static String color(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' && i + 1 < text.length() && "0123456789abcdefklmnorABCDEFKLMNOR".indexOf(text.charAt(i + 1)) >= 0) {
                out.append('\u00A7');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String config(String key, String fallback) {
        try {
            return GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse(key, fallback);
        } catch (Throwable t) {
            return fallback;
        }
    }
}
