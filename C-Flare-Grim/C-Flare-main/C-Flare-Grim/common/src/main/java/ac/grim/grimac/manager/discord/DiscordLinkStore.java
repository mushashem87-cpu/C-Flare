package ac.grim.grimac.manager.discord;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.manager.ban.BanManager;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Persistent storage & async webhook sender for C-Flare's {@code /dislink} command.
 * <p>
 * Stores two values in {@code plugins/C-Flare/discord.properties}:
 * <ul>
 *   <li>{@code invite} — Discord server invite URL shown on ban/kick screens.</li>
 *   <li>{@code webhook} — Discord Webhook URL for instant flag &amp; ban embed alerts.</li>
 * </ul>
 */
public final class DiscordLinkStore {
    private static final String FILE_NAME = "discord.properties";
    private static final Pattern INVITE_PATTERN = Pattern.compile("^https?://[^\\s]+$", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEBHOOK_PATTERN = Pattern.compile(
            "^https://(?:ptb\\.|canary\\.)?discord(?:app)?\\.com/api(?:/v\\d+)?/webhooks/\\d+/[\\w-]+(?:\\?thread_id=\\d+)?$",
            Pattern.CASE_INSENSITIVE
    );

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    // Rate-limit per (uuid + checkName) so Discord never hits 429 during rapid flags
    private static final long FLAG_COOLDOWN_MS = 4_000L;
    private static final Map<String, Long> LAST_FLAG_SENT = new ConcurrentHashMap<>();

    private static volatile boolean loaded = false;
    private static volatile String invite = "";
    private static volatile String webhook = "";

    private DiscordLinkStore() {
    }

    // --------------------------------------------------------- validation

    public static boolean isValidInvite(@Nullable String url) {
        return url != null && INVITE_PATTERN.matcher(url.trim()).matches();
    }

    public static boolean isValidWebhook(@Nullable String url) {
        return url != null && WEBHOOK_PATTERN.matcher(url.trim()).matches();
    }

    // --------------------------------------------------------- getters / setters

    public static String getInvite() {
        ensureLoaded();
        if (!invite.isBlank()) return invite;
        try {
            return GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("ban-screen.discord", "");
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String getWebhook() {
        ensureLoaded();
        return webhook;
    }

    public static String getMaskedWebhook() {
        String w = getWebhook();
        if (w.isBlank()) return "Not set";
        int idx = w.lastIndexOf('/');
        if (idx <= 0 || idx + 8 >= w.length()) return "Configured";
        return w.substring(0, idx + 1) + w.substring(idx + 1, idx + 5) + "..." + w.substring(w.length() - 4);
    }

    public static synchronized void setInvite(String url) {
        ensureLoaded();
        invite = url == null ? "" : url.trim();
        save();
    }

    public static synchronized void setWebhook(String url) {
        ensureLoaded();
        webhook = url == null ? "" : url.trim();
        save();
    }

    // --------------------------------------------------------- webhook alerts

    public static CompletableFuture<Boolean> sendTestEmbed(String senderName) {
        String url = getWebhook();
        if (!isValidWebhook(url)) return CompletableFuture.completedFuture(false);

        String inviteText = getInvite().isBlank() ? "Not set" : getInvite();
        String json = "{\"username\":\"C-FLARE\",\"embeds\":[{"
                + "\"title\":\"✦ C-FLARE Discord Connected\","
                + "\"description\":\"Discord webhook alerts are active for flags and bans.\","
                + "\"color\":2278750,"
                + "\"fields\":["
                + field("Triggered By", senderName, true) + ","
                + field("Discord Invite", inviteText, true)
                + "],"
                + "\"footer\":{\"text\":\"C-Flare Shield v11\"},"
                + "\"timestamp\":" + q(Instant.now().toString())
                + "}]}";
        return postJson(url, json);
    }

    public static void sendBanEmbed(BanManager.Entry entry) {
        String url = getWebhook();
        if (!isValidWebhook(url)) return;

        String duration = entry.isPermanent() ? "Permanent" : MuteManager.formatDuration(entry.remainingMillis());
        String inviteText = getInvite();
        StringBuilder fields = new StringBuilder();
        fields.append(field("Player", entry.name(), true)).append(',');
        fields.append(field("Ban ID", "#" + entry.id(), true)).append(',');
        fields.append(field("Duration", duration, true)).append(',');
        fields.append(field("Reason", entry.reason(), false)).append(',');
        fields.append(field("Issued By", entry.issuer(), true)).append(',');
        fields.append(field("Replay File", "replays/" + entry.id() + "-" + entry.name() + "-*.json", true));
        if (!inviteText.isBlank()) {
            fields.append(',').append(field("Discord", inviteText, false));
        }

        String json = "{\"username\":\"C-FLARE\",\"embeds\":[{"
                + "\"title\":\"✦ C-FLARE BAN — " + esc(entry.name()) + "\","
                + "\"color\":16726861,"
                + "\"fields\":[" + fields + "],"
                + "\"footer\":{\"text\":\"C-Flare Shield v11 • Ban Replay Saved\"},"
                + "\"timestamp\":" + q(Instant.ofEpochMilli(entry.createdAt()).toString())
                + "}]}";
        postJson(url, json);
    }

    public static void sendFlagEmbed(GrimPlayer player, Check check, int vl, String detail) {
        String url = getWebhook();
        if (!isValidWebhook(url)) return;

        long now = System.currentTimeMillis();
        String key = player.getUniqueId() + ":" + check.getCheckName();
        Long last = LAST_FLAG_SENT.get(key);
        if (last != null && now - last < FLAG_COOLDOWN_MS) return;
        LAST_FLAG_SENT.put(key, now);
        if (LAST_FLAG_SENT.size() > 512) {
            LAST_FLAG_SENT.entrySet().removeIf(e -> now - e.getValue() > 60_000L);
        }

        int color = vl >= 15 ? 16726861 : (vl >= 8 ? 16752412 : 2282478);
        String safeDetail = (detail == null || detail.isBlank()) ? "No details" : detail;
        if (safeDetail.length() > 300) safeDetail = safeDetail.substring(0, 300) + "...";

        String json = "{\"username\":\"C-FLARE\",\"embeds\":[{"
                + "\"title\":\"⚠ " + esc(player.getName()) + " › " + esc(check.getCheckName()) + " [VL " + vl + "]\","
                + "\"color\":" + color + ","
                + "\"fields\":["
                + field("Details", "`" + safeDetail.replace('`', '\'') + "`", false)
                + "],"
                + "\"footer\":{\"text\":\"C-Flare Shield v11\"},"
                + "\"timestamp\":" + q(Instant.ofEpochMilli(now).toString())
                + "}]}";
        postJson(url, json);
    }

    private static CompletableFuture<Boolean> postJson(String url, String json) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            return HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding())
                    .thenApply(resp -> {
                        int code = resp.statusCode();
                        if (code >= 200 && code < 300) return true;
                        LogUtil.warn("C-Flare Discord webhook returned HTTP " + code);
                        return false;
                    })
                    .exceptionally(err -> {
                        LogUtil.warn("C-Flare Discord webhook error: " + err.getMessage());
                        return false;
                    });
        } catch (Throwable t) {
            LogUtil.warn("C-Flare Discord webhook failed: " + t.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    // --------------------------------------------------------- persistence

    private static Path file() {
        return GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().resolve(FILE_NAME);
    }

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try {
            Path path = file();
            if (!Files.exists(path)) return;
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
            }
            invite = props.getProperty("invite", "").trim();
            webhook = props.getProperty("webhook", "").trim();
        } catch (IOException | RuntimeException e) {
            LogUtil.warn("C-Flare Discord: could not read " + FILE_NAME + ": " + e.getMessage());
        }
    }

    private static synchronized void save() {
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            Properties props = new Properties();
            props.setProperty("invite", invite);
            props.setProperty("webhook", webhook);
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "C-Flare Discord invite & webhook settings (managed by /dislink)");
            }
        } catch (IOException | RuntimeException e) {
            LogUtil.error("C-Flare Discord: failed to save " + FILE_NAME + ": " + e.getMessage());
        }
    }

    private static String field(String name, String value, boolean inline) {
        return "{\"name\":" + q(name) + ",\"value\":" + q(value == null || value.isBlank() ? "-" : value)
                + ",\"inline\":" + inline + "}";
    }

    private static String q(String s) {
        return "\"" + esc(s) + "\"";
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 4);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(' ');
                    else out.append(c);
                }
            }
        }
        return out.toString();
    }
}
