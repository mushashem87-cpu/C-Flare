package ac.grim.grimac.manager.shield;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.checks.impl.cflare.CombatMute;
import ac.grim.grimac.checks.impl.cflare.ExemptList;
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
 * Threat shield v3: aggressive risk score + auto-ban ladder that enforces even on OP / Creative players
 * unless explicitly granted {@code cflare.shield.bypass} (default FALSE) or exempted with {@code /cflare exempt}.
 */
public class ThreatShield extends GrimProcessor {
    private static final List<String> DEFAULT_LADDER = List.of("tempban 1d", "tempban 7d", "ban");
    private static final double CORROBORATION_MULTIPLIER = 1.5;
    /** Extra multiplier when a player is flagged by 3 or more different cheat families at once. */
    private static final double MULTI_FAMILY_MULTIPLIER = 1.25;
    /** Fraction of the threshold that one "impossible packet" flag is worth (two of them escalate). */
    private static final double HARD_EVIDENCE_FRACTION = 0.55;

    private boolean enabled = true;
    private boolean combatMute = true;
    private double threshold = 25.0;
    private double windowSeconds = 300.0;
    private double singleCap = 0.6;
    private List<String> ladder = DEFAULT_LADDER;
    private ConfigManager config;
    private final ExemptList exempt = new ExemptList();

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
        combatMute = config.getBooleanElse("shield.combat-mute", true);
        exempt.reload(config);
        threshold = Math.max(10.0, config.getDoubleElse("shield.threshold", 25.0));
        windowSeconds = Math.max(30.0, config.getDoubleElse("shield.window-seconds", 300.0));
        singleCap = Math.max(0.1, Math.min(1.0, config.getDoubleElse("shield.single-check-cap", 0.6)));
        List<String> configured = config.getStringListElse("shield.ladder", new ArrayList<>());
        ladder = configured.isEmpty() ? DEFAULT_LADDER : configured;
    }

    /** Called by Check for every recorded flag. Runs even on OP/Creative unless explicitly bypassed. */
    public void onFlag(Check check) {
        if (!enabled || player.disableGrim || player.hasPermission("cflare.shield.bypass") || exempt.contains(player)) return;

        long now = System.currentTimeMillis();
        decay(now);

        String name = check.getCheckName();
        double weight = weightOf(name);

        if (combatMute) {
            long muteMs = muteMillis(name, weight);
            if (muteMs > 0L) {
                CombatMute.mute(player.getUniqueId(), muteMs);
            }
        }

        String family = familyOf(name);
        if (family != null) {
            Set<String> seen = familyChecks.computeIfAbsent(family, k -> new HashSet<>());
            seen.add(name);
            if (seen.size() >= 2) {
                weight *= CORROBORATION_MULTIPLIER;
            }
        }

        if (familyChecks.size() >= 3) {
            weight *= MULTI_FAMILY_MULTIPLIER;
        }

        double add;
        if (isHardEvidence(name)) {
            // impossible packets (NaN / out-of-range rotation, position, slot): not limited by the per-check cap
            add = threshold * HARD_EVIDENCE_FRACTION;
        } else {
            double room = threshold * singleCap - perCheck.getOrDefault(name, 0.0);
            add = Math.min(weight, Math.max(0.0, room));
        }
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
        if (name.startsWith("AttackBurst") || name.startsWith("AttackRate")) {
            return "COMBAT";
        }
        if (name.startsWith("BlockBurst") || name.startsWith("DigBurst") || name.startsWith("FastPlace")) {
            return "BUILD";
        }
        if (name.startsWith("PacketFlood") || name.startsWith("ClickFlood") || name.startsWith("MessageFlood")
                || name.startsWith("ActionSpam") || name.startsWith("HotbarSpam") || name.startsWith("SwingFlood")
                || name.startsWith("UseItemBurst") || name.startsWith("SlotInvalid") || name.startsWith("InvalidPosition")
                || name.startsWith("CreativeFlood") || name.startsWith("CloseFlood")) {
            return "PACKET";
        }
        if (name.startsWith("Hitboxes") || name.startsWith("Reach") || name.startsWith("Aim") || name.startsWith("Honeypot") || name.startsWith("AuraSwitch")) {
            return "COMBAT";
        }
        return null;
    }

    /**
     * How long (ms) the player's attacks are dropped after this flag. Only combat-cheat families are muted, and only
     * checks that carry real weight; Reach / Hitboxes are excluded because Grim already mitigates them itself and
     * they are the ones most exposed to lag. Capped at 10 seconds.
     */
    private static long muteMillis(String name, double weight) {
        if (name.startsWith("Reach") || name.startsWith("Hitboxes") || weight < 6.0) return 0L;
        String family = familyOf(name);
        if (!"COMBAT".equals(family) && !"SILENT_ROT".equals(family) && !"AUTO_MACE".equals(family)) return 0L;
        return Math.min(10_000L, (long) (weight * 300.0));
    }

    private static boolean isHardEvidence(String name) {
        return name.startsWith("AimInvalid") || name.startsWith("InvalidPosition") || name.startsWith("SlotInvalid");
    }

    private double weightOf(String name) {
        double def;
        if (name.startsWith("Honeypot")) def = 30.0;
        else if (name.equals("BadPacketsJ") || name.startsWith("AimUseItem")) def = 15.0;
        else if (name.startsWith("Hitboxes") || name.startsWith("AimSilent") || name.startsWith("SilentSwap")
                || name.startsWith("MaceA") || name.startsWith("MaceB") || name.startsWith("MaceD")) def = 12.0;
        else if (name.startsWith("Reach") || name.startsWith("AuraSwitch") || name.startsWith("AimAssistTracker") || name.startsWith("AimInvalid") || name.startsWith("AimSnappy") || name.startsWith("TriggerBot") || name.startsWith("AutoTotem")) def = 10.0;
        else if (name.startsWith("VelocityCheck") || name.startsWith("KeepSprint") || name.startsWith("Critical") || name.startsWith("ChestStealer") || name.startsWith("AutoArmor") || name.startsWith("NoSwing") || name.startsWith("FastPlace") || name.startsWith("Blink")) def = 8.0;
        else if (name.startsWith("InventoryMove") || name.startsWith("MultiActionsC") || name.startsWith("MultiActionsD")) def = 8.0;
        else if (name.startsWith("AutoClickerA")) def = 6.0;
        else if (name.startsWith("AimEntropy") || name.startsWith("Aim")) def = 4.0;
        else if (name.startsWith("AutoClickerB") || name.startsWith("MaceC")) def = 3.0;
        else if (name.startsWith("AttackBurst")) def = 10.0;
        else if (name.startsWith("AimJitter")) def = 8.0;
        else if (name.startsWith("UseItemBurst") || name.startsWith("BlockBurst") || name.startsWith("AttackRate")) def = 8.0;
        else if (name.startsWith("PacketFlood") || name.startsWith("ClickFlood") || name.startsWith("HotbarSpam")
                || name.startsWith("DigBurst")) def = 6.0;
        else if (name.startsWith("SwingFlood") || name.startsWith("CreativeFlood")) def = 5.0;
        else if (name.startsWith("ActionSpam")) def = 4.0;
        else if (name.startsWith("MessageFlood") || name.startsWith("CloseFlood")) def = 3.0;
        else def = 1.0;
        return config == null ? def : config.getDoubleElse("shield.weights." + name, def);
    }

    private void escalate() {
        String playerName = player.getName();
        int strike = BanManager.INSTANCE.addStrike(player.getUniqueId());
        String step = ladder.get(Math.min(strike - 1, ladder.size() - 1)).trim();
        String reason = "Cheating detected (C-Flare Shield v7, strike " + strike + ")";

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
