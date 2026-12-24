package ac.grim.grimac.manager.ban;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.discord.DiscordLinkStore;
import ac.grim.grimac.manager.mute.MuteManager;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Builds a clean, royal disconnect/ban screen using pure Unicode and legacy colour codes.
 * Intentionally avoids server resource-pack PUA glyphs because Minecraft automatically unloads
 * server resource packs on disconnect (which otherwise renders missing tofu boxes).
 */
public final class BanScreen {
    private static final String S = "\u00A7";
    private static final String LINE = S + "4" + S + "m                                          " + S + "r";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private BanScreen() {
    }

    public static String banned(BanManager.Entry entry) {
        String duration = entry.isPermanent() ? S + "4Permanent" : S + "f" + MuteManager.formatDuration(entry.remainingMillis()) + " left";
        String expires = entry.isPermanent() ? "Never" : DATE.format(Instant.ofEpochMilli(entry.expiresAt()));
        return build(
                S + "c" + S + "l\u2692 YOU ARE BANNED \u2692",
                S + "7Your session was terminated by C-Flare Shield",
                entry.reason(), duration, expires, "#" + entry.id(), true);
    }

    public static String kicked(String reason) {
        return build(
                S + "e" + S + "l\u26A0 DISCONNECTED \u26A0",
                S + "7Removed by C-Flare Security",
                reason, null, null, null, false);
    }

    private static String build(String headline, String subtitle, String reason, String duration, String expires, String id, boolean showAppeal) {
        String title = config("ban-screen.title", "C-FLARE");
        String appeal = showAppeal ? config("ban-screen.appeal", "") : "";
        boolean showDiscordOnKick = "true".equalsIgnoreCase(config("ban-screen.show-discord-on-kick", "false"));
        String discord = (showAppeal || showDiscordOnKick) ? DiscordLinkStore.getInvite() : "";
        boolean replaySaved = showAppeal && !"false".equalsIgnoreCase(config("replay.enabled", "true"));
        String footer = config("ban-screen.footer", "");

        StringBuilder sb = new StringBuilder();
        sb.append(LINE).append('\n');
        sb.append(S).append("6").append(S).append("l\u2726 ").append(S).append("4").append(S).append("l").append(title)
                .append(S).append("6").append(S).append("l \u2726").append('\n');
        sb.append(S).append("r\n");
        sb.append(headline).append('\n');
        sb.append(subtitle).append('\n');
        sb.append(S).append("r\n");
        sb.append(S).append("8\u2503 ").append(S).append("7Reason: ").append(S).append("f").append(color(reason)).append('\n');
        if (duration != null) sb.append(S).append("8\u2503 ").append(S).append("7Duration: ").append(duration).append('\n');
        if (expires != null) sb.append(S).append("8\u2503 ").append(S).append("7Expires: ").append(S).append("f").append(expires).append('\n');
        if (id != null) sb.append(S).append("8\u2503 ").append(S).append("7Case ID: ").append(S).append("6").append(id).append('\n');
        if (id != null && replaySaved) {
            sb.append(S).append("8\u2503 ").append(S).append("7Replay: ").append(S).append("a\u2714 Saved ").append(S).append("8(").append(id).append(")\n");
        }
        if (!discord.isBlank() || !appeal.isBlank()) {
            sb.append(S).append("r\n");
            if (!discord.isBlank()) sb.append(S).append("9\u25C6 ").append(S).append("7Discord: ").append(S).append("b").append(discord).append('\n');
            if (!appeal.isBlank()) sb.append(S).append("6\u25C6 ").append(S).append("7Appeal: ").append(S).append("e").append(appeal).append('\n');
        }
        if (!footer.isBlank()) sb.append(S).append("8").append(color(footer)).append('\n');
        sb.append(LINE);
        return sb.toString();
    }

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
