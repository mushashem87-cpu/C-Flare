package ac.grim.grimac.manager.config.update;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Centralised registry of {@link ConfigUpdater.Spec} instances for every
 * Grim config file. Each yml file owns:
 *
 * <ul>
 *   <li>a {@code config-flavor} marker (V2 / V3) that the updater rejects on
 *       a mismatch — a wrong-flavor file fails fast instead of silently
 *       flat-merging into the wrong key set;</li>
 *   <li>a {@code config-version} integer bumped on every breaking shape
 *       change to the bundled default;</li>
 *   <li>an optional in-version {@link ConfigUpdater.Migration} chain that
 *       lifts values forward across each version step. Multiple steps
 *       stack — v3 → v8 runs each registered v4/v5/v6/v7/v8 migration.</li>
 * </ul>
 *
 * <p>Resource paths name the directory ({@code "/database/"}) — the updater
 * picks the language-appropriate {@code en.yml} / {@code zh.yml} / … from
 * inside it at update time, falling back to {@code en.yml} when the active
 * locale isn't bundled. Same shape Configuralize uses for runtime loading.
 *
 * <p>Migrations write through the {@link MigrationContext} API: typed
 * dotted-path reads from {@code input()}, writes to {@code output()},
 * cross-file pushes via {@code otherFile(name)}. The updater applies
 * recorded write ops via the line-mapped patcher so the bundled default's
 * comments survive the rewrite.
 *
 * <p>{@code punishments.yml} is intentionally absent — open-ended user-
 * defined data (operator-authored punishment groups), no schema versioning.
 */
@UtilityClass
public final class GrimConfigSpecs {

    /**
     * Spec for the main {@code config.yml}.
     *
     * <p>v9 → v10: migrates Grim 2.x's {@code history:} block out of
     * config.yml and into the new {@code database.yml} + the matching
     * {@code databases/<id>.yml}. Pre-V2 operators had all DB settings
     * inline in config.yml; V2 splits the datastore config into its own
     * file. The bundled default at v10 has no {@code history:} block, so
     * the auto-lift naturally drops it from the new file; the migration
     * only needs to ferry the values over.
     *
     * <p>v10 → v11: adds {@code update-permission-ticks} to the bundled
     * config. No explicit migration is needed; the updater's default rewrite
     * adds the key, and auto-lift preserves an existing user value if present.
     *
     * <p>v11 → v12: adds the C-Flare embedded resource-pack delivery and sound
     * settings. The default rewrite adds them while preserving operator values.
     */
    public static @NotNull ConfigUpdater.Spec mainConfig() {
        return ConfigUpdater.Spec.builder("/config/", 12, ConfigUpdater.ConfigFlavor.V2)
                .migration(10, ctx -> {
                    String typeRaw = ctx.input().getString("history.database.type");
                    String type = typeRaw == null ? null : typeRaw.trim().toUpperCase(Locale.ROOT);
                    String backendId = backendIdFor(type);
                    if (type != null) {
                        ctx.otherFile("database.yml").put("database.migration.source", backendId == null ? "none" : backendId);
                    }
                    if (backendId != null) {
                        // Route every relational category to the operator's
                        // chosen backend so the new layout matches the old
                        // single-DB shape. blob is intentionally absent —
                        // none of the SQL backends declare support for it
                        // (would fail capability validation); leave it on
                        // whatever the bundled default routes blob to.
                        for (String cat : new String[]{"violation", "session", "player-identity", "setting"}) {
                            ctx.otherFile("database.yml").put("database.routing." + cat, backendId);
                        }
                    }
                    // Carry the rendering settings over — these moved out of
                    // history: into database.* with the same names.
                    Integer entriesPerPage = ctx.input().getInt("history.entries-per-page");
                    if (entriesPerPage != null) {
                        ctx.otherFile("database.yml").put("database.history.entries-per-page", entriesPerPage);
                    }
                    String serverName = ctx.input().getString("history.server-name");
                    if (serverName != null) {
                        ctx.otherFile("database.yml").put("database.server-name", serverName);
                    }
                    if (backendId != null && !backendId.equals("sqlite")) {
                        // Connection details only matter for networked backends.
                        // SQLite settings (file path) stay at their defaults.
                        String target = backendId + ".yml"; // ConfigUpdater indexes siblings by basename.
                        Object host = ctx.input().get("history.database.host");
                        Object port = ctx.input().get("history.database.port");
                        Object db = ctx.input().get("history.database.database");
                        Object user = ctx.input().get("history.database.username");
                        Object pass = ctx.input().get("history.database.password");
                        if (host != null) ctx.otherFile(target).put(backendId + ".host", host);
                        if (port != null) ctx.otherFile(target).put(backendId + ".port", port);
                        if (db != null) ctx.otherFile(target).put(backendId + ".database", db);
                        if (user != null) ctx.otherFile(target).put(backendId + ".user", user);
                        if (pass != null) ctx.otherFile(target).put(backendId + ".password", pass);
                    }
                })
                .build();
    }

    private static @Nullable String backendIdFor(@Nullable String legacyType) {
        if (legacyType == null) return null;
        return switch (legacyType) {
            case "SQLITE" -> "sqlite";
            case "MYSQL" -> "mysql";
            case "POSTGRESQL", "POSTGRES" -> "postgres";
            default -> null;
        };
    }

    public static @NotNull ConfigUpdater.Spec discord() {
        return ConfigUpdater.Spec.builder("/discord/", 1, ConfigUpdater.ConfigFlavor.V2)
                .build();
    }

    /**
     * v2 -> v3 (C-Flare): the maroon alert format and the C-Flare prefix reach existing servers automatically.
     * v3 -> v4 (C-Flare): the legendary prefix, {@code /cflare} commands and the maroon colour theme.
     * A value is only replaced while it is still the untouched previous default, so custom edits are kept
     * (the old file is also saved as a .bak by the updater).
     */
    public static @NotNull ConfigUpdater.Spec messages() {
        return ConfigUpdater.Spec.builder("/messages/", 4, ConfigUpdater.ConfigFlavor.V2)
                .migration(3, GrimConfigSpecs::upgradeCFlareMessages)
                .migration(4, GrimConfigSpecs::upgradeCFlareMessagesV4)
                .build();
    }

    /** The v3 C-Flare prefix (before the legendary prefix). */
    private static final String V3_PREFIX = "&#800000&lC-Flare &8\u00BB";

    private static java.util.Map<?, ?> loadBundledEnglishMessages() {
        try (java.io.InputStream in = GrimConfigSpecs.class.getResourceAsStream("/messages/en.yml")) {
            if (in == null) return null;
            Object loaded = new org.yaml.snakeyaml.Yaml().load(in);
            return loaded instanceof java.util.Map<?, ?> map ? map : null;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /**
     * v3 -> v4. Brings the legendary prefix, the /cflare commands and the maroon theme to existing servers:
     * <ul>
     *   <li>prefix / alerts-format / alerts-format-proxy: replaced while still an untouched upstream or v3 default</li>
     *   <li>every other text: "/grim " becomes "/cflare " (also inside custom texts), and an untouched English v3 default
     *       gets the new colours</li>
     * </ul>
     */
    private static void upgradeCFlareMessagesV4(MigrationContext ctx) {
        java.util.Map<?, ?> bundled = loadBundledEnglishMessages();
        if (bundled == null) return;

        for (java.util.Map.Entry<?, ?> entry : bundled.entrySet()) {
            if (!(entry.getKey() instanceof String key) || !(entry.getValue() instanceof String fresh)) continue;
            if (key.equals("config-version")) continue;
            String current = ctx.input().getString(key);
            if (current == null) continue;
            String trimmed = current.trim();

            if (key.equals("prefix")) {
                if (trimmed.equals(OLD_PREFIX) || trimmed.equals(V3_PREFIX)) ctx.output().put(key, fresh);
                continue;
            }
            if (key.equals("alerts-format") || key.equals("alerts-format-proxy")) {
                String v3 = fresh.replace("/cflare ", "/grim ");
                boolean untouched = trimmed.equals(v3)
                        || trimmed.equals(key.equals("alerts-format") ? OLD_ALERTS_FORMAT : OLD_ALERTS_FORMAT_PROXY);
                if (untouched) ctx.output().put(key, fresh);
                else if (current.contains("/grim ")) ctx.output().put(key, current.replace("/grim ", "/cflare "));
                continue;
            }

            String v3Default = fresh.replace("&#A02030", "&b").replace("/cflare ", "/grim ").replace("C-Flare:", "Grim:");
            if (trimmed.equals(v3Default.trim())) {
                ctx.output().put(key, fresh);
            } else if (current.contains("/grim ")) {
                ctx.output().put(key, current.replace("/grim ", "/cflare "));
            }
        }
    }

    private static final String OLD_PREFIX = "&bGrim &8\u00BB";
    private static final String OLD_ALERTS_FORMAT = "%prefix% &f%player% &bfailed <hover:show_text:\"&b%check_name%%experimental%\n&8Description: &f%description%\">&f%check_name%%experimental%</hover> &f(x&c%vl%&f) &7%verbose%";
    private static final String OLD_ALERTS_FORMAT_PROXY = "%prefix% &f[&cproxy&f] &f%player% &bfailed &f%check_name%%experimental% &f(x&c%vl%&f) &7%verbose%";

    private static void upgradeCFlareMessages(MigrationContext ctx) {
        java.util.Map<String, String> oldDefaults = new java.util.LinkedHashMap<>();
        oldDefaults.put("prefix", OLD_PREFIX);
        oldDefaults.put("alerts-format", OLD_ALERTS_FORMAT);
        oldDefaults.put("alerts-format-proxy", OLD_ALERTS_FORMAT_PROXY);

        java.util.Map<?, ?> bundled;
        try (java.io.InputStream in = GrimConfigSpecs.class.getResourceAsStream("/messages/en.yml")) {
            if (in == null) return;
            Object loaded = new org.yaml.snakeyaml.Yaml().load(in);
            if (!(loaded instanceof java.util.Map<?, ?> map)) return;
            bundled = map;
        } catch (java.io.IOException e) {
            return;
        }

        for (java.util.Map.Entry<String, String> entry : oldDefaults.entrySet()) {
            String current = ctx.input().getString(entry.getKey());
            Object replacement = bundled.get(entry.getKey());
            if (replacement == null) continue;
            // missing or still the untouched upstream default -> take the new C-Flare value
            if (current == null || current.trim().equals(entry.getValue())) {
                ctx.output().put(entry.getKey(), replacement);
            }
        }
    }

    /**
     * The datastore router config (top-level {@code database:} wrapper).
     * Legacy history settings are lifted by {@link #mainConfig}.
     */
    public static @NotNull ConfigUpdater.Spec database() {
        return ConfigUpdater.Spec.builder("/database/", 2, ConfigUpdater.ConfigFlavor.V2)
                .migration(2, GrimConfigSpecs::upgradeStorage)
                .build();
    }

    private static void upgradeStorage(MigrationContext ctx) {
        // Configuralize defaults an absent map, but only reads the listed categories in a
        // partial map. Rebuilding the file from the template must not add routes or deletes.
        YamlMap input = ctx.input();
        if (input.getMap("database.routing") != null) {
            for (String category : List.of("session", "violation", "player-identity", "setting")) {
                String route = "database.routing." + category;
                if (!input.has(route)) ctx.output().put(route, "none");
            }
        }
        if (input.getMap("database.retention") != null) {
            for (String category : List.of("session", "violation")) {
                String rule = "database.retention." + category;
                if (input.getMap(rule) == null) ctx.output().put(rule + ".enabled", false);
            }
        }
        // Older templates enabled an inert rule. Activating deletion requires a fresh opt-in.
        ctx.output().put("database.retention.blob.enabled", false);
    }

    /**
     * Per-backend file at {@code databases/<id>/en.yml}. Each backend's
     * settings live under a top-level {@code <id>:} wrapper so all
     * per-backend files load through the shared ConfigManager without
     * key collisions across backends.
     */
    public static @NotNull ConfigUpdater.Spec backend(@NotNull String backendId) {
        ConfigUpdater.Spec.Builder builder = ConfigUpdater.Spec.builder(
                "/databases/" + backendId + "/",
                backendVersion(backendId),
                ConfigUpdater.ConfigFlavor.V2);
        if (backendSupportsHikariPoolSettings(backendId)) {
            builder.migration(2, ctx -> preservePoolSettingOverrides(ctx, backendId));
        }
        return builder.build();
    }

    private static int backendVersion(@NotNull String backendId) {
        return backendSupportsHikariPoolSettings(backendId) ? 3 : 1;
    }

    private static boolean backendSupportsHikariPoolSettings(@NotNull String backendId) {
        return backendId.equals("mysql") || backendId.equals("postgres");
    }

    private static void preservePoolSettingOverrides(
            @NotNull MigrationContext ctx,
            @NotNull String backendId) {
        // v1 did not ship these keys, but preserve values if an operator
        // already added them by hand before the bundled defaults caught up.
        String prefix = backendId + ".pool-settings.";
        for (String key : new String[]{
                "maximum-pool-size",
                "minimum-idle",
                "maximum-lifetime-ms",
                "keepalive-time-ms",
                "connection-timeout-ms"}) {
            Object value = ctx.input().get(prefix + key);
            if (value != null) {
                ctx.output().put(prefix + key, value);
            }
        }
    }
}
