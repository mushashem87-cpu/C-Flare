package ac.grim.grimac.manager.resourcepack;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerResourcePackSend;
import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * Embedded HTTP server for the C-Flare Maroon Royal Iraq Resource Pack ({@code cflare-pack.zip}).
 * <p>
 * Update 31 improvements:
 * <ul>
 *   <li>Defaults {@code resource-pack.required} to {@code false} so a transient LAN/Wi-Fi pack failure never locks players out.</li>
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
 *   required: false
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
    private static volatile int boundPort = -1;
    private static volatile int lastAttemptedPort = -1;
    private static volatile String cachedDetectedHost = null;
    private static volatile long lastDetectMs = 0L;
    private static final long DETECT_TTL_MS = 5_000L;
    private static volatile ClientPackStatus latestClientStatus;
    private static final Map<UUID, ClientPackStatus> CLIENT_STATUSES = new ConcurrentHashMap<>();
    private static volatile ExecutorService httpExecutor;

    private record ClientPackStatus(String playerName, String status, long timestamp) {
    }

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
        CLIENT_STATUSES.remove(uuid);
    }

    /** Records a status only when it belongs to this plugin's resource-pack request. */
    public static void recordClientStatus(@NotNull GrimPlayer player, @NotNull UUID packId, @NotNull String status) {
        if (!PACK_UUID.equals(packId)) {
            return; // Another plugin's pack; do not misattribute its response to C-Flare.
        }
        UUID playerId = player.getUniqueId();
        String playerName = player.getName() == null ? "unknown" : player.getName();
        ClientPackStatus snapshot = new ClientPackStatus(playerName, status, System.currentTimeMillis());
        CLIENT_STATUSES.put(playerId, snapshot);
        latestClientStatus = snapshot;
        // Keep diagnostics bounded even if disconnect callbacks are missed by a platform.
        if (CLIENT_STATUSES.size() > 512) {
            CLIENT_STATUSES.entrySet().stream()
                    .min(java.util.Comparator.comparingLong(entry -> entry.getValue().timestamp()))
                    .ifPresent(oldest -> CLIENT_STATUSES.remove(oldest.getKey(), oldest.getValue()));
        }
        if ("FAILED_DOWNLOAD".equals(status) || "INVALID_URL".equals(status)
                || "FAILED_RELOAD".equals(status) || "DECLINED".equals(status)) {
            LogUtil.warn("C-Flare Pack: client " + playerName + " reported " + status
                    + " for pack " + packId + " (" + diagnosticSummary() + ").");
            boolean required = false;
            try {
                required = GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("resource-pack.required", false);
            } catch (Throwable ignored) {}
            if (required && player.platformPlayer != null) {
                String hint = "DECLINED".equals(status)
                        ? "Please accept the C-Flare Resource Pack to play."
                        : "Pack download failed (" + status + "). Check resource-pack.public-host/port or set resource-pack.required: false.";
                String kickScreen = ac.grim.grimac.manager.ban.BanScreen.kicked(hint);
                GrimAPI.INSTANCE.getScheduler().getEntityScheduler().execute(
                        player.platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(),
                        () -> player.platformPlayer.kickPlayer(kickScreen), null, 1);
            }
        } else {
            LogUtil.info("C-Flare Pack: client " + playerName + " reported " + status + " for C-Flare pack.");
        }
    }

    /** Compatibility overload for internal callers that already validated the pack identity. */
    public static void recordClientStatus(@NotNull GrimPlayer player, @NotNull String status) {
        recordClientStatus(player, PACK_UUID, status);
    }

    /** Compact summary of the most recent C-Flare client pack response. */
    public static String lastStatusSummary() {
        ClientPackStatus snapshot = latestClientStatus;
        if (snapshot == null) return "Last client status: none yet";
        return "Last client status: " + snapshot.playerName() + " -> " + snapshot.status()
                + " (" + Math.max(0L, (System.currentTimeMillis() - snapshot.timestamp()) / 1000L) + "s ago)";
    }

    /** Per-player status summary for diagnostics and support tooling. */
    public static String statusSummary(@NotNull UUID playerId) {
        ClientPackStatus snapshot = CLIENT_STATUSES.get(playerId);
        if (snapshot == null) return "No C-Flare pack response recorded for this player";
        return snapshot.playerName() + " -> " + snapshot.status();
    }

    /**
     * Eagerly loads the pack and binds the embedded HTTP server at plugin startup
     * when {@code resource-pack.enabled} is true and no {@code external-url} is set.
     */
    public static void startEagerlyIfEnabled() {
        try {
            ConfigManager cfg = GrimAPI.INSTANCE.getConfigManager().getConfig();
            if (!cfg.getBooleanElse("resource-pack.enabled", true)) {
                stopHttpServer();
                LogUtil.info("C-Flare Pack: disabled by configuration.");
                return;
            }
            if (!loadEmbeddedPack()) return;
            String external = cfg.getStringElse("resource-pack.external-url", "");
            if (external != null && !external.isBlank()) {
                stopHttpServer();
                LogUtil.info("C-Flare Pack: using external-url (" + external.trim()
                        + ") with SHA-1 " + sha1Hex.substring(0, 10) + "... (" + packBytes.length + " bytes).");
                return;
            }
            ensureStarted(cfg);
        } catch (Throwable t) {
            LogUtil.warn("C-Flare Pack: eager startup skipped: "
                    + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    public static boolean sendIfEnabled(@NotNull GrimPlayer player) {
        try {
            ConfigManager cfg = GrimAPI.INSTANCE.getConfigManager().getConfig();
            if (!cfg.getBooleanElse("resource-pack.enabled", true)) return true;

            // Resolve/start first: a missing resource or bind failure must remain retryable
            // for this session rather than being recorded as a successful delivery attempt.
            String url = resolveUrl(cfg, player);
            if (url == null || url.isBlank()) return false;
            if (!SENT_SESSIONS.add(player)) return true;

            String hash = sha1Hex;
            boolean required = cfg.getBooleanElse("resource-pack.required", false);
            String promptText = cfg.getStringElse("resource-pack.prompt", DEFAULT_PROMPT);
            if (promptText == null || promptText.isBlank()) {
                promptText = DEFAULT_PROMPT;
            }
            Component prompt = Component.text(promptText);

            player.user.sendPacket(new WrapperPlayServerResourcePackSend(PACK_UUID, url, hash, required, prompt));
            LogUtil.info("C-Flare Pack: sent resource pack request to " + player.getName()
                    + " (url=" + url + ", sha1=" + (hash != null && hash.length() >= 10 ? hash.substring(0, 10) : hash)
                    + "..., required=" + required + ").");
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

    private static String resolveUrl(ConfigManager cfg, GrimPlayer player) {
        // The SHA-1 sent in the play packet must describe the exact embedded bytes even
        // when the HTTP payload is hosted externally.
        if (!loadEmbeddedPack()) return "";
        String external = cfg.getStringElse("resource-pack.external-url", "");
        if (external != null && !external.isBlank()) {
            return external.trim();
        }
        ensureStarted(cfg);
        if (server == null || packBytes == null) return "";

        String host = cfg.getStringElse("resource-pack.public-host", "");
        if (host == null || host.isBlank() || "auto".equalsIgnoreCase(host.trim())
                || "127.0.0.1".equals(host.trim()) || "localhost".equalsIgnoreCase(host.trim())) {
            // 1st priority: read the exact IP/domain this player connected to via virtual host (Paper/Purpur/Spigot).
            String virtualHost = readPlayerVirtualHost(player);
            if (virtualHost != null && !virtualHost.isBlank()) {
                host = virtualHost;
                cachedDetectedHost = virtualHost;
                lastDetectMs = System.currentTimeMillis();
            } else {
                // 2nd priority: live IPv4 network interface detection (refreshes every 5s).
                host = detectReachableIpv4();
            }
        } else {
            host = host.trim();
        }
        int port = Math.max(1024, Math.min(65535, cfg.getIntElse("resource-pack.port", 25580)));
        return "http://" + host + ":" + port + RESOURCE_PATH;
    }

    /**
     * Reads the exact server IP or domain the player connected to using reflection so common/
     * stays platform-independent (works automatically on Paper/Purpur/Spigot without editing config.yml).
     */
    private static String readPlayerVirtualHost(GrimPlayer player) {
        if (player == null || player.platformPlayer == null) return null;
        try {
            Object nativePlayer = player.platformPlayer.getNative();
            if (nativePlayer == null) return null;
            Object result = nativePlayer.getClass().getMethod("getVirtualHost").invoke(nativePlayer);
            if (result instanceof InetSocketAddress isa) {
                String raw = isa.getHostString();
                if (raw == null) return null;
                raw = raw.trim();
                // Strip trailing DNS dot (e.g., "play.example.com.") and reject wildcard/empty/IPv6-with-colons
                while (raw.endsWith(".")) raw = raw.substring(0, raw.length() - 1);
                if (raw.isBlank() || "0.0.0.0".equals(raw) || raw.contains(":")) return null;
                return raw;
            }
        } catch (Throwable ignored) {
            // Platform does not expose getVirtualHost(); fall back to detectReachableIpv4().
        }
        return null;
    }

    private static String detectReachableIpv4() {
        long now = System.currentTimeMillis();
        String cached = cachedDetectedHost;
        if (cached != null && !cached.isBlank() && (now - lastDetectMs) < DETECT_TTL_MS) {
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
                if (!best.equals(cachedDetectedHost)) {
                    LogUtil.info("C-Flare Pack: auto-detected host IPv4 " + best
                            + (cachedDetectedHost != null ? " (updated from " + cachedDetectedHost + ")" : "")
                            + " (set resource-pack.public-host in config.yml to override).");
                }
                cachedDetectedHost = best;
                lastDetectMs = now;
                return best;
            }
        } catch (Throwable ignored) {
            // fall through to loopback warning
        }
        LogUtil.warn("C-Flare Pack: no non-loopback IPv4 detected; falling back to 127.0.0.1. "
                + "Set resource-pack.public-host in config.yml so remote/mobile players can download the pack!");
        cachedDetectedHost = "127.0.0.1";
        lastDetectMs = now;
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

    /** Loads the exact classpath resource once and computes its Minecraft pack hash. */
    private static synchronized boolean loadEmbeddedPack() {
        if (packBytes != null && sha1Hex != null && !sha1Hex.isBlank()) return true;
        try (InputStream in = EmbeddedPackServer.class.getResourceAsStream(RESOURCE_PATH)) {
            if (in == null) {
                LogUtil.warn("C-Flare Pack: missing classpath resource " + RESOURCE_PATH
                        + "; expected it at the JAR root (common/src/main/resources/cflare-pack.zip).");
                return false;
            }
            byte[] bytes = in.readAllBytes();
            if (bytes.length == 0) {
                LogUtil.warn("C-Flare Pack: embedded resource " + RESOURCE_PATH + " is empty.");
                return false;
            }
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
            packBytes = bytes;
            sha1Hex = hash;
            return true;
        } catch (Throwable t) {
            LogUtil.warn("C-Flare Pack: failed to load/hash " + RESOURCE_PATH + ": "
                    + t.getClass().getSimpleName() + ": " + t.getMessage());
            return false;
        }
    }

    /** Safe diagnostic snapshot for the in-game pack status page. */
    public static String diagnosticSummary() {
        loadEmbeddedPack();
        String hash = sha1Hex;
        byte[] bytes = packBytes;
        String external = "";
        try {
            external = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("resource-pack.external-url", "");
        } catch (Throwable ignored) { }
        String configuredHost = "";
        try {
            configuredHost = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("resource-pack.public-host", "");
        } catch (Throwable ignored) { }
        String host = configuredHost == null || configuredHost.isBlank() ? detectReachableIpv4() : configuredHost.trim();
        String url = external != null && !external.isBlank() ? external.trim()
                : (server != null && bytes != null && host != null && !host.isBlank()
                ? "http://" + host + ":" + configuredPort() + RESOURCE_PATH : "not resolved yet");
        return "URL: " + url + " | SHA-1: " + (hash == null || hash.isBlank() ? "unavailable" : hash)
                + " | Size: " + (bytes == null ? 0 : bytes.length) + " bytes | HTTP: "
                + (isHttpServerStarted() ? "online" : (external != null && !external.isBlank() ? "external" : "offline"))
                + " | " + lastStatusSummary();
    }

    /** Stops the embedded HTTP listener and worker pool during plugin shutdown. */
    public static synchronized void stopHttpServer() {
        HttpServer current = server;
        server = null;
        started = false;
        if (current != null) {
            try { current.stop(0); } catch (Throwable ignored) { }
        }
        ExecutorService executor = httpExecutor;
        httpExecutor = null;
        if (executor != null) executor.shutdownNow();
        boundPort = -1;
        lastAttemptedPort = -1;
        nextStartAttemptMs = 0L;
    }

    private static synchronized void ensureStarted(ConfigManager cfg) {
        int port = Math.max(1024, Math.min(65535, cfg.getIntElse("resource-pack.port", 25580)));
        if (started && boundPort == port) return;
        if (started) stopHttpServer(); // Config reload changed the listener port.
        if (lastAttemptedPort != port) nextStartAttemptMs = 0L;
        if (System.currentTimeMillis() < nextStartAttemptMs) return;
        lastAttemptedPort = port;
        nextStartAttemptMs = System.currentTimeMillis() + RETRY_MS;
        try {
            if (!loadEmbeddedPack()) return;

            // Bind explicitly to IPv4 wildcard: the advertised host is an IPv4 address
            // and some hosts configure Java's wildcard socket as IPv6-only.
            HttpServer http = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
            http.createContext(RESOURCE_PATH, exchange -> {
                byte[] data = packBytes;
                exchange.getResponseHeaders().set("Content-Type", "application/zip");
                exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store, must-revalidate");
                exchange.getResponseHeaders().set("Content-Length", Integer.toString(data.length));
                String method = exchange.getRequestMethod();
                if ("HEAD".equalsIgnoreCase(method)) {
                    exchange.sendResponseHeaders(200, -1);
                    exchange.close();
                    return;
                }
                if (!"GET".equalsIgnoreCase(method)) {
                    exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                    exchange.sendResponseHeaders(405, -1);
                    exchange.close();
                    return;
                }
                exchange.sendResponseHeaders(200, data.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(data);
                }
            });
            ExecutorService executor = Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "C-Flare-PackHTTP");
                t.setDaemon(true);
                return t;
            });
            http.setExecutor(executor);
            http.start();
            httpExecutor = executor;
            server = http;
            boundPort = port;
            started = true;
            String advertisedHost = detectReachableIpv4();
            LogUtil.info("C-Flare Pack: serving embedded Maroon Royal Iraq pack on port " + port
                    + " (" + packBytes.length + " bytes, sha1=" + sha1Hex.substring(0, 10) + "...). "
                    + "LAN URL: http://" + advertisedHost + ":" + port + RESOURCE_PATH
                    + ". Ensure this TCP port is reachable from players; configure resource-pack.public-host "
                    + "for remote hosting or resource-pack.external-url for an external HTTPS URL.");
        } catch (Throwable t) {
            LogUtil.warn("C-Flare Pack: built-in HTTP server could not bind/start on port " + port + ": "
                    + t.getClass().getSimpleName() + ": " + t.getMessage()
                    + ". Check whether the port is already in use and allow inbound TCP " + port
                    + " through the host firewall/router. Set resource-pack.port to another free port, "
                    + "or configure resource-pack.external-url. Startup will retry in 60s.");
        }
    }
}
