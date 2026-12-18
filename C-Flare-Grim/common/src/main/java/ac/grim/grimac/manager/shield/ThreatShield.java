package ac.grim.grimac.manager.shield;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.manager.ban.BanManager;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Threat shield v2: one risk score per player built from ALL checks, with cheat-family corroboration and an escalation ladder.
 * <p>
 * - every flag adds points (weight of its check); points drain away linearly over {@code shield.window-seconds}
 * - one single check can only ever contribute {@code shield.single-check-cap} (default 50%) of the threshold, so a
 *   noisy check (lag, bad connection) can NEVER trigger the shield alone: at least two different checks must agree
 * - corroboration bonus: when 2+ distinct checks in the same cheat family (SILENT_ROT, INVMOVE, AUTO_MACE, COMBAT_AIM)
 *   fire inside the active window, the added weight is multiplied by 1.35x for faster punishment of real cheats
 * - when the score reaches the threshold the player gets a strike and the next rung of the ladder is applied:
 *   default kick -> tempban 1d -> tempban 7d -> ban. Strikes are stored in strikes.tsv.
 */
public class ThreatShield extends GrimProcessor {
    private static final List<String> DEFAULT_LADDER = List.of("kick", "tempban 1d", "tempban 7d", "ban");
    private static final double CORROBORATION_MULTIPLIER = 1.35;

    private boolean enabled = true;
    private double threshold = 60.0;
    private double windowSeconds = 300.0;
    private double singleCap = 0.5;
    private List<String> ladder = DEFAULT_LADDER;
    private ConfigManager config;

    private double score = 0.0;
    private long lastUpdate = System.currentTimeMillis();
    private final Map<String, Double> perCheck = new HashMap<>();
    private final Map<String, Set<String>> familyChecks = new HashMap<>();
    private long lastActionMs = 0L;

    public ThreatShield(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        this.config = config;
        enabled = config.getBooleanElse("shield.enabled", true);
        threshold = Math.max(10.0, config.getDoubleElse("shield.threshold", 60.0));
        windowSeconds = Math.max(30.0, config.getDoubleElse("shield.window-seconds", 300.0));
        singleCap = Math.max(0.1, Math.min(1.0, config.getDoubleElse("shield.single-check-cap", 0.5)));
        List<String> configured = config.getStringListElse("shield.ladder", new ArrayList<>());
        ladder = configured.isEmpty() ? DEFAULT_LADDER : configured;
    }

    /** Called by Check for every recorded flag. */
    public void onFlag(Check check) {
        if (!enabled || player.disableGrim || player.hasPermission("cflare.shield.bypass")) return;

        long now = System.currentTimeMillis();
        decay(now);

        String name = check.getCheckName();
        double weight = weightOf(name);

        // Family corroboration bonus (only triggers when 2+ DISTINCT checks in the same family fire)
        String family = familyOf(name);
        if (family != null) {
            Set<String> seen = familyChecks.computeIfAbsent(family, k -> new HashSet<>());
            seen.add(name);
            if (seen.size() >= 2) {
                weight *= CORROBORATION_MULTIPLIER;
            }
        }

        double room = threshold * singleCap - perCheck.getOrDefault(name, 0.0);
        double add = Math.min(weight, Math.max(0.0, room));
        if (add <= 0.0) return;

        perCheck.merge(name, add, Double::sum);
        score += add;

        if (score >= threshold && now - lastActionMs > 10_000L) {
            lastActionMs = now;
            score = 0.0;
            perCheck.clear();
            familyChecks.clear();
            escalate();
        }
    }

    private void decay(long now) {
        double drain = (now - lastUpdate) / 1000.0 * (threshold / windowSeconds);
        lastUpdate = now;
        if (drain <= 0.0) return;
        score = Math.max(0.0, score - drain);
        perCheck.replaceAll((k, v) -> Math.max(0.0, v - drain * singleCap));
        perCheck.entrySet().removeIf(e -> {
            if (e.getValue() <= 0.0) {
                String fam = familyOf(e.getKey());
                if (fam != null) {
                    Set<String> s = familyChecks.get(fam);
                    if (s != null) {
                        s.remove(e.getKey());
                        if (s.isEmpty()) familyChecks.remove(fam);
                    }
                }
                return true;
            }
            return false;
        });
    }

    private static String familyOf(String name) {
        if (name.equals("BadPacketsJ") || name.startsWith("AimUseItem") || name.startsWith("AimSilent")) {
            return "SILENT_ROT";
        }
        if (name.startsWith("InventoryMove") || name.startsWith("MultiActionsC") || name.startsWith("MultiActionsD")) {
            return "INVMOVE";
        }
        if (name.startsWith("Mace") || name.startsWith("SilentSwap")) {
            return "AUTO_MACE";
        }
        if (name.startsWith("Aim") || name.startsWith("Honeypot") || name.startsWith("AuraSwitch")) {
            return "COMBAT_AIM";
        }
        return null;
    }

    private double weightOf(String name) {
        double def;
        if (name.startsWith("Honeypot")) def = 25.0;
        else if (name.equals("BadPacketsJ") || name.startsWith("AimUseItem")) def = 12.0;
        else if (name.startsWith("AimSilent") || name.startsWith("SilentSwap") || name.startsWith("MaceA") || name.startsWith("MaceD")) def = 10.0;
        else if (name.startsWith("MaceB") || name.startsWith("AuraSwitch")) def = 8.0;
        else if (name.startsWith("Reach") || name.startsWith("Hitboxes")) def = 6.0;
        else if (name.startsWith("InventoryMove") || name.startsWith("MultiActionsC") || name.startsWith("MultiActionsD")) def = 5.0;
        else if (name.startsWith("AutoClickerA")) def = 5.0;
        else if (name.startsWith("AimEntropy") || name.startsWith("Aim")) def = 3.0;
        else if (name.startsWith("AutoClickerB") || name.startsWith("MaceC")) def = 2.0;
        else def = 0.5;
        return config == null ? def : config.getDoubleElse("shield.weights." + name, def);
    }

    private void escalate() {
        String playerName = player.getName();
        int strike = BanManager.INSTANCE.addStrike(player.getUniqueId());
        String step = ladder.get(Math.min(strike - 1, ladder.size() - 1)).trim();
        String reason = "Cheating detected (C-Flare Shield, strike " + strike + ")";

        String command;
        if (step.equalsIgnoreCase("kick")) {
            command = "cflare kick " + playerName + " &c" + reason;
        } else if (step.equalsIgnoreCase("ban")) {
            command = "cflare ban " + playerName + " " + reason;
        } else if (step.toLowerCase().startsWith("tempban ")) {
            command = "cflare tempban " + playerName + " " + step.substring(8).trim() + " " + reason;
        } else {
            LogUtil.warn("C-Flare Shield: unknown ladder step '" + step + "' (use kick, tempban <time>, ban)");
            return;
        }

        LogUtil.info("C-Flare Shield: " + playerName + " reached the threat threshold -> " + command);
        final String finalCommand = command;
        GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), () ->
                GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(
                        GrimAPI.INSTANCE.getPlatformServer().getConsoleSender(), finalCommand));
    }
}
