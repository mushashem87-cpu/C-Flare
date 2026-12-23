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
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.Executors;

/**
 * Embedded HTTP server for the C-Flare Maroon Royal Iraq Resource Pack ({@code cflare-pack.zip}).
 * <p>
 * Update 31 improvements:
 * <ul>
 *   <li>Defaults {@code resource-pack.required} to {@code true} so joining players auto-download the pack.</li>
 *   <li>Tracks delivery per {@link GrimPlayer} session instance via a synchronized {@link WeakHashMap}
 *       so rejoining players ALWAYS re-receive the pack with zero memory leaks (no stale static UUID set).</li>
 *   <li>Auto-detects a non-loopback IPv4 address when {@code public-host} is blank or {@code 127.0.0.1}.</li>
 *   <li>Supports HTTP {@code HEAD} probes cleanly and sends {@code Cache-Control: no-cache}.</li>
 * </ul>
 * <p>
 * Optional {@code config.yml} keys:
 * <pre>
 * resource-pack:
 *   enabled: true
 *   required: true
 *   port: 25580
 *   public-host: ""            # blank = auto-detect LAN/public IPv4; set explicitly for public hosting
 *   external-url: ""           # if set, bypasses built-in HTTP server
 *   prompt: "\uE100 C-FLARE Maroon Royal Pack (Icons & Sounds)"
 *   use-icons: true
 * </pre>
 */
public final class EmbeddedPackServer {
    private static final String RESOURCE_PATH = "/cflare-pack.zip";
    private static final UUID PACK_UUID = UUID.nameUUIDFromBytes("cflare-maroon-iraq-pack-v1".getBytes(StandardCharsets.UTF_8));
    private static final String DEFAULT_PROMPT = "\uE100 C-FLARE Maroon Royal Pack (Icons & Sounds)";

    private static volatile boolean started = false;
    private static long nextStartAttemptMs = 0L;
    private static final long RETRY_MS = 60_000L;
    private static volatile byte[] packBytes = null;
    private static volatile String sha1Hex = "";
    private static volatile HttpServer server = null;
    private static volatile String cachedDetectedHost = null;

    // Keyed by GrimPlayer object identity via WeakHashMap:
    // - each new join creates a new GrimPlayer -> rejoining players ALWAYS receive the pack
    // - garbage-collected automatically after disconnect -> zero memory leak
    private static final Set<GrimPlayer> SENT_SESSIONS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private EmbeddedPackServer() {
    }

    /** True once the embedded HTTP server has successfully bound and started. */
    public static boolean isHttpServerStarted() {
        return started && server != null;
    }

    /** Checks whether the pack resource is present in the built artifact without starting the HTTP server. */
    public static boolean hasEmbeddedPackResource() {
        try (InputStream in = EmbeddedPackServer.class.getResourceAsStream(RESOURCE_PATH)) {
            return in != null;
        } catch (IOException ignored) {
            return false;
        }
    }

    /** Current configured HTTP port, clamped to the same range used by the server. */
    public static int configuredPort() {
        try {
            ConfigManager cfg = GrimAPI.INSTANCE.getConfigManager().getConfig();
            return Math.max(1024, Math.min(65535, cfg.getIntElse("resource-pack.port", 25580)));
        } catch (Throwable ignored) {
            return 25580;
        }
    }

    public static boolean useIcons() {
        try {
            return GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("resource-pack.use-icons", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Optional explicit cleanup hook for callers that want immediate removal on disconnect. */
    public static void onQuit(@NotNull UUID uuid) {
        synchronized (SENT_SESSIONS) {
            SENT_SESSIONS.removeIf(p -> p == null || uuid.equals(p.getUniqueId()));
        }
    }

    public static boolean sendIfEnabled(@NotNull GrimPlayer player) {
        try {
            ConfigManager cfg = GrimAPI.INSTANCE.getConfigManager().getConfig();
            if (!cfg.getBooleanElse("resource-pack.enabled", true)) return true;

            // Resolve/start first: a missing resource or bind failure must remain retryable
            // for this session rather than being recorded as a successful delivery attempt.
            String url = resolveUrl(cfg);
            if (url == null || url.isBlank()) return false;
            if (!SENT_SESSIONS.add(player)) return true;

            String hash = sha1Hex;
            boolean required = cfg.getBooleanElse("resource-pack.required", true);
            String promptText = cfg.getStringElse("resource-pack.prompt", DEFAULT_PROMPT);
            if (promptText == null || promptText.isBlank()) {
                promptText = DEFAULT_PROMPT;
            }
            Component prompt = Component.text(promptText);

            player.user.sendPacket(new WrapperPlayServerResourcePackSend(PACK_UUID, url, hash, required, prompt));
            return true;
        } catch (Throwable t) {
            synchronized (SENT_SESSIONS) {
                SENT_SESSIONS.remove(player);
            }
            LogUtil.warn("C-Flare Pack: could not send pack to " + player.getName()
                    + ": " + t.getMessage() + ". Delivery will be retried.");
            return false;
        }
    }

    private static String resolveUrl(ConfigManager cfg) {
        String external = cfg.getStringElse("resource-pack.external-url", "");
        if (external != null && !external.isBlank()) {
            return external.trim();
        }
        ensureStarted(cfg);
        if (server == null || packBytes == null) return "";

        String host = cfg.getStringElse("resource-pack.public-host", "");
        if (host == null || host.isBlank() || "127.0.0.1".equals(host.trim()) || "localhost".equalsIgnoreCase(host.trim())) {
            host = detectReachableIpv4();
        } else {
            host = host.trim();
        }
        int port = Math.max(1024, Math.min(65535, cfg.getIntElse("resource-pack.port", 25580)));
        return "http://" + host + ":" + port + RESOURCE_PATH;
    }

    private static String detectReachableIpv4() {
        String cached = cachedDetectedHost;
        if (cached != null && !cached.isBlank()) {
            return cached;
        }
        try {
            String best = null;
            int bestRank = -1;
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        int rank = rank(ni.getName(), addr.getHostAddress());
                        if (rank > bestRank) {
                            bestRank = rank;
                            best = addr.getHostAddress();
                        }
                    }
                }
            }
            if (best != null) {
                cachedDetectedHost = best;
                LogUtil.info("C-Flare Pack: auto-detected host IPv4 " + best
                        + " (set resource-pack.public-host in config.yml to override).");
                return best;
            }
        } catch (Throwable ignored) {
            // fall through to loopback warning
        }
        LogUtil.warn("C-Flare Pack: no non-loopback IPv4 detected; falling back to 127.0.0.1. "
                + "Set resource-pack.public-host in config.yml so remote/mobile players can download the pack!");
        cachedDetectedHost = "127.0.0.1";
        return "127.0.0.1";
    }

    /** Higher is better: container / VPN adapters last, home LAN addresses first. */
    static int rank(String iface, String ip) {
        String n = iface == null ? "" : iface.toLowerCase(java.util.Locale.ROOT);
        if (n.startsWith("docker") || n.startsWith("br-") || n.startsWith("veth") || n.startsWith("virbr")
                || n.startsWith("tun") || n.startsWith("tap") || n.startsWith("wg")) return 0;
        if (ip.startsWith("192.168.")) return 3;
        return n.startsWith("wlan") || n.startsWith("eth") || n.startsWith("en") ? 2 : 1;
    }

    private static synchronized void ensureStarted(ConfigManager cfg) {
        if (started || System.currentTimeMillis() < nextStartAttemptMs) return;
        nextStartAttemptMs = System.currentTimeMillis() + RETRY_MS;
        try {
            try (InputStream in = EmbeddedPackServer.class.getResourceAsStream(RESOURCE_PATH)) {
                if (in == null) {
                    LogUtil.warn("C-Flare Pack: embedded " + RESOURCE_PATH + " not found in JAR. "
                            + "Add the pack at common/src/main/resources" + RESOURCE_PATH
                            + " so it is packaged at the JAR root, or configure resource-pack.external-url. "
                            + "Until then, automatic pack delivery is unavailable; startup will retry in 60s.");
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
                exchange.getResponseHeaders().set("Content-Type", "application/zip");
                exchange.getResponseHeaders().set("Cache-Control", "no-cache");
                if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(200, -1);
                    exchange.close();
                    return;
                }
                exchange.sendResponseHeaders(200, data.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(data);
                }
            });
            http.setExecutor(Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "C-Flare-PackHTTP");
                t.setDaemon(true);
                return t;
            }));
            http.start();
            server = http;
            started = true;
            String advertisedHost = detectReachableIpv4();
            LogUtil.info("C-Flare Pack: serving embedded Maroon Royal Iraq pack on port " + port
                    + " (" + packBytes.length + " bytes, sha1=" + sha1Hex.substring(0, 10) + "...). "
                    + "LAN URL: http://" + advertisedHost + ":" + port + RESOURCE_PATH
                    + ". Ensure this TCP port is reachable from players; configure resource-pack.public-host "
                    + "for remote hosting or resource-pack.external-url for an external HTTPS URL.");
        } catch (Throwable t) {
            int port = Math.max(1024, Math.min(65535, cfg.getIntElse("resource-pack.port", 25580)));
            LogUtil.warn("C-Flare Pack: built-in HTTP server could not bind/start on port " + port + ": "
                    + t.getClass().getSimpleName() + ": " + t.getMessage()
                    + ". Check whether the port is already in use and allow inbound TCP " + port
                    + " through the host firewall/router. Set resource-pack.port to another free port, "
                    + "or configure resource-pack.external-url. Startup will retry in 60s.");
        }
    }
}
