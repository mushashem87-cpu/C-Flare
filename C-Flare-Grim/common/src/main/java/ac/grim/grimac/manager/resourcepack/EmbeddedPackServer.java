package ac.grim.grimac.manager.resourcepack;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerResourcePackSend;
import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Embedded HTTP server for the C-Flare Maroon Royal Iraq Resource Pack ({@code cflare-pack.zip}).
 * <p>
 * Starts lazily on first player join (zero external dependencies, uses JDK {@link HttpServer}),
 * computes SHA-1 automatically, and pushes the pack to joining players via PacketEvents.
 * <p>
 * Optional {@code config.yml} keys:
 * <pre>
 * resource-pack:
 *   enabled: true
 *   required: false
 *   port: 25580
 *   public-host: "127.0.0.1"   # set to your server public IP / domain
 *   external-url: ""           # if set, bypasses built-in HTTP server
 *   use-icons: true
 * </pre>
 */
public final class EmbeddedPackServer {
    private static final String RESOURCE_PATH = "/cflare-pack.zip";
    private static final UUID PACK_UUID = UUID.nameUUIDFromBytes("cflare-maroon-iraq-pack-v1".getBytes());

    private static volatile boolean started = false;
    private static volatile byte[] packBytes = null;
    private static volatile String sha1Hex = "";
    private static volatile HttpServer server = null;
    private static final Set<UUID> SENT = ConcurrentHashMap.newKeySet();

    private EmbeddedPackServer() {
    }

    public static boolean useIcons() {
        try {
            return GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("resource-pack.use-icons", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static void sendIfEnabled(@NotNull GrimPlayer player) {
        try {
            ConfigManager cfg = GrimAPI.INSTANCE.getConfigManager().getConfig();
            if (!cfg.getBooleanElse("resource-pack.enabled", true)) return;

            UUID id = player.getUniqueId();
            if (!SENT.add(id)) return;
            if (SENT.size() > 2048) SENT.clear();

            String url = resolveUrl(cfg);
            if (url == null || url.isBlank()) return;

            String hash = sha1Hex;
            boolean required = cfg.getBooleanElse("resource-pack.required", false);
            Component prompt = Component.text("\uE100 C-FLARE Maroon Royal Pack (Icons & Sounds)");

            player.user.sendPacket(new WrapperPlayServerResourcePackSend(PACK_UUID, url, hash, required, prompt));
        } catch (Throwable t) {
            LogUtil.warn("C-Flare Pack: could not send pack to " + player.getName() + ": " + t.getMessage());
        }
    }

    private static String resolveUrl(ConfigManager cfg) {
        String external = cfg.getStringElse("resource-pack.external-url", "");
        if (external != null && !external.isBlank()) {
            return external.trim();
        }
        ensureStarted(cfg);
        if (server == null || packBytes == null) return "";
        String host = cfg.getStringElse("resource-pack.public-host", "127.0.0.1");
        int port = Math.max(1024, Math.min(65535, cfg.getIntElse("resource-pack.port", 25580)));
        return "http://" + host.trim() + ":" + port + RESOURCE_PATH;
    }

    private static synchronized void ensureStarted(ConfigManager cfg) {
        if (started) return;
        started = true;
        try {
            try (InputStream in = EmbeddedPackServer.class.getResourceAsStream(RESOURCE_PATH)) {
                if (in == null) {
                    LogUtil.warn("C-Flare Pack: embedded " + RESOURCE_PATH + " not found in JAR.");
                    return;
                }
                packBytes = in.readAllBytes();
            }

            MessageDigest md = MessageDigest.getInstance("SHA-1");
            sha1Hex = HexFormat.of().formatHex(md.digest(packBytes));

            int port = Math.max(1024, Math.min(65535, cfg.getIntElse("resource-pack.port", 25580)));
            HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
            http.createContext(RESOURCE_PATH, exchange -> {
                byte[] data = packBytes;
                exchange.getResponseHeaders().add("Content-Type", "application/zip");
                exchange.sendResponseHeaders(200, data.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(data);
                }
            });
            http.setExecutor(Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "C-Flare-PackHTTP");
                t.setDaemon(true);
                return t;
            }));
            http.start();
            server = http;
            LogUtil.info("C-Flare Pack: serving embedded Maroon Royal Iraq pack on port " + port
                    + " (" + packBytes.length + " bytes, sha1=" + sha1Hex.substring(0, 10) + "...)");
        } catch (Throwable t) {
            LogUtil.warn("C-Flare Pack: built-in HTTP server failed to start: " + t.getMessage());
        }
    }
}
