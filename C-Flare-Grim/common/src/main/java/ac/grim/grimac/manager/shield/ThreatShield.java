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
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * ThreatShield v10 (merged: Claude + ChatGPT + C-Flare): pro-grade risk scoring that hits hard cheats decisively while protecting legit players,
 * high-ping players, and touch/launcher shortcut users from unfair bans.
 * <p>
 * Key improvements in v8:
 * 1) Fixed onReload field-initialiser overwrite bug so shield.* config values always take effect on join.
 * 2) Hard evidence (Honeypot, AimInvalid, InvalidPosition, SlotInvalid) counts at full weight regardless of ping.
 * 3) Heuristic / timing checks (Mace, SilentSwap, AimJitter, AimSnappy, HotbarSpam, FastPlace, Blink) are dampened
 *    smoothly on high ping and for known mobile/touch launcher brands so innocent shortcuts don't cause false bans.
 * 4) Chat / UI floods (MessageFlood, CloseFlood, CreativeFlood, ActionSpam) live in a dedicated SPAM family so they
 *    never corroborate with combat checks to tempban a player as a cheater.
 * 5) CombatMute only triggers on hard/confirmed combat cheats or repeated high-weight flags.
 * <p>
 * v10 (update 20): join grace (first 12 s heuristics x0.35, the world-load lag spike that trips Blink / TimerLimit on
 * every join), lag-burst dampening (6 s after a Blink / Timer flag, packet-timing heuristics x0.6), and exact cheat
 * labels for movement checks (Timer, Speed/Fly, GroundSpoof, NoFall, Blink). Hard evidence, PingSpoof, Backtrack and
 * CrystalAura are never dampened.
 * <p>
 * v15 (update 30): Added StrikeLedger duplicate-ban guard (skips escalation if BanManager already issued a recent ban).
 * v14 (update 25): AimAssistLock (target-relative v2) weighs like AimAssistTracker, AimAssist* / TriggerBot get the
 * same ping + launcher dampening as the other input-sensitive heuristics, TriggerBot has its own ban label.
 */
public class ThreatShield extends GrimProcessor {
    private static final List<String> DEFAULT_LADDER = List.of("tempban 1d", "tempban 7d", "ban");
    private static final double DEFAULT_THRESHOLD = 45.0;
    private static final double DEFAULT_WINDOW_SECONDS = 300.0;
    private static final double DEFAULT_SINGLE_CAP = 0.6;
    private static final int DEFAULT_MIN_FAMILIES = 2;
    private static final double DEFAULT_LAUNCHER_SCALE = 0.75;

    private static final double CORROBORATION_MULTIPLIER = 1.4;
    /** Extra multiplier when a player is flagged by 3 or more different cheat families at once. */
    private static final double MULTI_FAMILY_MULTIPLIER = 1.25;
    /** Fraction of the threshold that one hard-evidence flag is worth (two of them escalate). */
    private static final double HARD_EVIDENCE_FRACTION = 0.55;
    /** Right after joining the client stalls while chunks load and then bursts packets: heuristics count less. */
    private static final long JOIN_GRACE_MS = 12_000L;
    private static final double JOIN_GRACE_FACTOR = 0.35;
    /** After a Blink / Timer style flag the connection is unstable: timing heuristics count less for a moment. */
    private static final long LAG_BURST_MS = 6_000L;
    private static final double LAG_BURST_FACTOR = 0.6;

    // No initialisers on config-loaded fields: onReload runs inside GrimProcessor/Check constructor.
    private boolean configLoaded;
    private boolean enabled;
    private boolean combatMute;
    private double threshold;
    private double windowSeconds;
    private double singleCap;
    private int minFamiliesForBan;
    private double launcherShortcutScale;
    private List<String> ladder;
    private static volatile ConfigManager CONFIG;

    private double score = 0.0;
    private long lastUpdate = System.currentTimeMillis();
    private final Map<String, Double> perCheck = new HashMap<>();
    private final Map<String, Set<String>> familyChecks = new HashMap<>();
    // Repeated flags from one detector are not independent proof (stops duplicate Honeypot double-bans).
    private final Set<String> hardEvidenceChecks = new HashSet<>();
    private long lastActionMs = 0L;
    private long lastLagBurstMs = 0L;
    /** Not config-loaded and never read inside onReload, so an initialiser is safe here (Rule #6). */
    private final long createdMs = System.currentTimeMillis();

    public ThreatShield(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        CONFIG = config;
        enabled = config.getBooleanElse("shield.enabled", true);
        combatMute = config.getBooleanElse("shield.combat-mute", true);
        ExemptList.reload(config);
        threshold = Math.max(10.0, config.getDoubleElse("shield.threshold", DEFAULT_THRESHOLD));
        windowSeconds = Math.max(30.0, config.getDoubleElse("shield.window-seconds", DEFAULT_WINDOW_SECONDS));
        singleCap = Math.max(0.1, Math.min(1.0, config.getDoubleElse("shield.single-check-cap", DEFAULT_SINGLE_CAP)));
        minFamiliesForBan = (int) Math.max(1.0, Math.min(5.0, config.getDoubleElse("shield.min-families-for-ban", DEFAULT_MIN_FAMILIES)));
        launcherShortcutScale = Math.max(0.25, Math.min(1.0, config.getDoubleElse("shield.launcher-shortcut-scale", DEFAULT_LAUNCHER_SCALE)));
        List<String> configured = config.getStringListElse("shield.ladder", new ArrayList<>());
        ladder = (configured == null || configured.isEmpty()) ? DEFAULT_LADDER : configured;
        configLoaded = true;
    }

    /** Called by Check for every recorded flag. Runs even on OP/Creative unless explicitly bypassed. */
    public void onFlag(Check check) {
        boolean isOn = configLoaded ? enabled : true;
        if (!isOn || player.disableGrim || player.hasPermission("cflare.shield.bypass") || ExemptList.contains(player)) {
            return;
        }

        double effThreshold = threshold > 0.0 ? threshold : DEFAULT_THRESHOLD;
        double effCap = singleCap > 0.0 ? singleCap : DEFAULT_SINGLE_CAP;
        int effMinFamilies = minFamiliesForBan > 0 ? minFamiliesForBan : DEFAULT_MIN_FAMILIES;
        boolean effMute = configLoaded ? combatMute : true;

        long now = System.currentTimeMillis();
        decay(now, effThreshold, effCap);

        String name = check.getCheckName();
        boolean hard = isHardEvidence(name);
        double weight = weightOf(name);

        // A Blink / Timer style flag marks an unstable connection (never counts as dampening for itself)
        if (isLagBurstFlag(name)) {
            lastLagBurstMs = now;
        }

        // Dampen timing/heuristic checks on high ping or known touch/launcher brands (never dampen hard evidence)
        if (!hard) {
            weight *= graceFactor(name, now);
            weight *= pingFactor(name);
            if ((isShortcutSensitive(name) || isInputSensitive(name)) && isMobileOrLauncherBrand()) {
                double scale = launcherShortcutScale > 0.0 ? launcherShortcutScale : DEFAULT_LAUNCHER_SCALE;
                weight *= scale;
            }
        }

        // Only mute attacks on hard/confirmed combat cheats or repeated high-weight flags
        if (effMute) {
            long muteMs = muteMillis(name, weight, hard, perCheck.getOrDefault(name, 0.0));
            if (muteMs > 0L) {
                CombatMute.mute(player.getUniqueId(), muteMs);
            }
        }

        String family = familyOf(name);
        if (family != null && !"SPAM".equals(family)) {
            Set<String> seen = familyChecks.computeIfAbsent(family, k -> new HashSet<>());
            seen.add(name);
            if (seen.size() >= 2) {
                weight *= CORROBORATION_MULTIPLIER;
            }
        }

        int cheatFamilies = countNonSpamFamilies();
        if (cheatFamilies >= 3) {
            weight *= MULTI_FAMILY_MULTIPLIER;
        }

        double add;
        if (hard) {
            hardEvidenceChecks.add(name);
            // Impossible packets & invisible Honeypot hits bypass single-check cap
            add = effThreshold * HARD_EVIDENCE_FRACTION;
        } else if ("SPAM".equals(family)) {
            // Pure chat/UI spam never contributes enough to ban a player for cheating
            add = Math.min(weight * 0.25, Math.max(0.0, effThreshold * 0.15 - perCheck.getOrDefault(name, 0.0)));
        } else {
            double room = effThreshold * effCap - perCheck.getOrDefault(name, 0.0);
            add = Math.min(weight, Math.max(0.0, room));
        }
        if (add <= 0.0) return;

        perCheck.merge(name, add, Double::sum);
        score += add;

        // Escalate when score hits threshold AND either hard evidence was seen OR enough cheat families agree
        boolean enoughEvidence = hardEvidenceChecks.size() >= 2 || cheatFamilies >= effMinFamilies;
        if (score >= effThreshold && enoughEvidence && now - lastActionMs > 10_000L) {
            lastActionMs = now;
            String detectedLabel = dominantCheatLabel();
            String breakdown = topBreakdown();
            score = 0.0;
            perCheck.clear();
            familyChecks.clear();
            hardEvidenceChecks.clear();
            if (BanManager.INSTANCE.hasRecentBan(player.getUniqueId())) {
                LogUtil.info("C-Flare Shield v15 [" + breakdown + "]: skipped duplicate escalation for " + player.getName());
                return;
            }
            escalate(detectedLabel, breakdown);
        }
    }

    private void decay(long now, double effThreshold, double effCap) {
        double effWindow = windowSeconds > 0.0 ? windowSeconds : DEFAULT_WINDOW_SECONDS;
        double drain = (now - lastUpdate) / 1000.0 * (effThreshold / effWindow);
        lastUpdate = now;
        if (drain <= 0.0) return;
        score = Math.max(0.0, score - drain);
        if (score <= 0.0) {
            hardEvidenceChecks.clear();
        }
        perCheck.replaceAll((k, v) -> Math.max(0.0, v - drain * effCap));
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

    private int countNonSpamFamilies() {
        int count = 0;
        for (String fam : familyChecks.keySet()) {
            if (!"SPAM".equals(fam)) count++;
        }
        return count;
    }

    private static boolean isLagBurstFlag(String name) {
        return name.startsWith("Blink") || name.contains("Timer");
    }

    /** Checks whose evidence is hard physical proof or a deliberate anti-lag-switch check: never dampened. */
    private static boolean isGraceImmune(String name) {
        return name.startsWith("PingSpoof") || name.startsWith("Backtrack") || name.startsWith("CrystalAura")
                || name.startsWith("Honeypot");
    }

    /** Checks that read packet arrival timing and therefore look "robotic" after a lag burst. */
    private static boolean isTimingHeuristic(String name) {
        return isShortcutSensitive(name) || name.startsWith("AimJitter") || name.startsWith("AimSnappy")
                || name.startsWith("FastPlace") || name.startsWith("ScaffoldRhythm") || name.startsWith("ScaffoldSnap")
                || name.startsWith("AimConsistency") || name.startsWith("ClickEntropy") || name.startsWith("AttackTiming")
                || name.startsWith("AttackBurst") || name.startsWith("AttackRate") || name.startsWith("SwingOrder")
                || name.startsWith("BlockBurst") || name.startsWith("DigBurst") || name.startsWith("UseItemBurst")
                || name.startsWith("PacketFlood") || name.startsWith("ClickFlood") || name.startsWith("SwingFlood")
                || name.startsWith("TriggerBot");
    }

    private double graceFactor(String name, long now) {
        if (isGraceImmune(name)) return 1.0;
        double factor = 1.0;
        if (now - createdMs < JOIN_GRACE_MS) {
            factor *= JOIN_GRACE_FACTOR;
        }
        if (!isLagBurstFlag(name) && lastLagBurstMs > 0L && now - lastLagBurstMs < LAG_BURST_MS && isTimingHeuristic(name)) {
            factor *= LAG_BURST_FACTOR;
        }
        return factor;
    }

    private double pingFactor(String name) {
        int ping = safePing();
        if (isShortcutSensitive(name) || name.startsWith("AimJitter") || name.startsWith("AimSnappy")
                || name.startsWith("FastPlace") || name.startsWith("Blink") || name.startsWith("ScaffoldRhythm") || name.startsWith("ScaffoldSnap") || name.startsWith("AimConsistency") || name.startsWith("ClickEntropy")
                || isInputSensitive(name)) {
            if (ping >= 300) return 0.45;
            if (ping >= 180) return 0.65;
        }
        if (ping >= 350) return 0.7;
        return 1.0;
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private boolean isMobileOrLauncherBrand() {
        try {
            String brand = player.getBrand();
            if (brand == null) return false;
            String b = brand.toLowerCase(Locale.ROOT);
            return b.contains("geyser") || b.contains("bedrock") || b.contains("pojav")
                    || b.contains("zalith") || b.contains("foldcraft") || b.contains("amethyst")
                    || b.contains("fcl") || b.contains("mcinabox");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isShortcutSensitive(String name) {
        return name.startsWith("MaceB") || name.startsWith("MaceD")
                || name.startsWith("SilentSwap") || name.startsWith("HotbarSpam");
    }

    /** Aim / trigger evidence depends on the input device (touch drags, low FPS, macros), so it is dampened like shortcuts. */
    private static boolean isInputSensitive(String name) {
        return name.startsWith("AimAssist") || name.startsWith("TriggerBot");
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
        if (name.startsWith("BlockBurst") || name.startsWith("DigBurst") || name.startsWith("FastPlace") || name.startsWith("ScaffoldRhythm") || name.startsWith("ScaffoldSnap")) {
            return "BUILD";
        }
        if (name.startsWith("MessageFlood") || name.startsWith("CloseFlood")
                || name.startsWith("CreativeFlood") || name.startsWith("ActionSpam")) {
            return "SPAM";
        }
        if (name.startsWith("PingSpoof") || name.startsWith("PacketFlood") || name.startsWith("ClickFlood")
                || name.startsWith("HotbarSpam") || name.startsWith("SwingFlood")
                || name.startsWith("UseItemBurst") || name.startsWith("SlotInvalid") || name.startsWith("InvalidPosition")) {
            return "PACKET";
        }
        if (name.startsWith("Hitboxes") || name.startsWith("Reach") || name.startsWith("Aim")
                || name.startsWith("Honeypot") || name.startsWith("AuraSwitch")
                || name.startsWith("AttackBurst") || name.startsWith("AttackRate") || name.startsWith("AttackTiming") || name.startsWith("SwingOrder") || name.startsWith("ClickEntropy") || name.startsWith("CrystalAura") || name.startsWith("Backtrack") || name.startsWith("TriggerBot")) {
            return "COMBAT";
        }
        return null;
    }

    /**
     * How long (ms) the player's attacks are dropped after this flag.
     * In v8, we only mute on hard/confirmed combat cheats or repeated high-weight flags so a single borderline
     * shortcut/lag flag never leaves a legit player unable to hit.
     */
    private static long muteMillis(String name, double weight, boolean hard, double alreadyRecorded) {
        if (name.startsWith("Reach") || name.startsWith("Hitboxes")) return 0L;
        if (hard && (name.startsWith("Honeypot") || name.startsWith("AimInvalid"))) {
            return 8_000L;
        }
        if (name.equals("BadPacketsJ") || name.startsWith("AimUseItem") || name.startsWith("AimSilent")) {
            return Math.min(8_000L, (long) (weight * 300.0));
        }
        // For behavioral checks (Mace/SilentSwap/TriggerBot), require a repeat before muting attacks
        if (weight >= 10.0 && alreadyRecorded >= 8.0) {
            String family = familyOf(name);
            if ("COMBAT".equals(family) || "AUTO_MACE".equals(family)) {
                return Math.min(6_000L, (long) (weight * 250.0));
            }
        }
        return 0L;
    }

    private static boolean isHardEvidence(String name) {
        return name.startsWith("Honeypot") || name.startsWith("AimInvalid")
                || name.startsWith("InvalidPosition") || name.startsWith("SlotInvalid");
    }

    private double weightOf(String name) {
        double def;
        if (name.startsWith("Honeypot")) def = 30.0;
        else if (name.equals("BadPacketsJ")) def = 15.0;
        else if (name.startsWith("AimUseItem")) def = 10.0;
        else if (name.startsWith("Hitboxes") || name.startsWith("AimSilent")) def = 12.0;
        else if (name.startsWith("SilentSwap") || name.startsWith("MaceA") || name.startsWith("MaceB") || name.startsWith("MaceD")) def = 10.0;
        else if (name.startsWith("Reach") || name.startsWith("AuraSwitch") || name.startsWith("AimAssistTracker") || name.startsWith("AimAssistLock")
                || name.startsWith("AimInvalid") || name.startsWith("AimSnappy") || name.startsWith("TriggerBot")
                || name.startsWith("AutoTotem")) def = 10.0;
        else if (name.startsWith("VelocityCheck") || name.startsWith("KeepSprint") || name.startsWith("Critical")
                || name.startsWith("ChestStealer") || name.startsWith("AutoArmor") || name.startsWith("NoSwing")
                || name.startsWith("FastPlace") || name.startsWith("Blink")) def = 8.0;
        else if (name.startsWith("InventoryMove") || name.startsWith("MultiActionsC") || name.startsWith("MultiActionsD")) def = 8.0;
        else if (name.startsWith("AutoClickerA")) def = 6.0;
        else if (name.startsWith("AimEntropy") || name.startsWith("Aim")) def = 4.0;
        else if (name.startsWith("AutoClickerB") || name.startsWith("MaceC")) def = 3.0;
        else if (name.startsWith("CrystalAura")) def = 12.0;
        else if (name.startsWith("PingSpoof")) def = 10.0;
        else if (name.startsWith("Backtrack")) def = 10.0;
        else if (name.startsWith("AttackTiming")) def = 10.0;
        else if (name.startsWith("ClickEntropy")) def = 9.0;
        else if (name.startsWith("ScaffoldSnap")) def = 9.0;
        else if (name.startsWith("SwingOrder")) def = 8.0;
        else if (name.startsWith("ScaffoldRhythm")) def = 9.0;
        else if (name.startsWith("AimConsistency")) def = 7.0;
        else if (name.startsWith("AttackBurst")) def = 9.0;
        else if (name.startsWith("AimJitter")) def = 7.0;
        else if (name.startsWith("UseItemBurst") || name.startsWith("BlockBurst") || name.startsWith("AttackRate")) def = 7.0;
        else if (name.startsWith("PacketFlood") || name.startsWith("ClickFlood") || name.startsWith("HotbarSpam")
                || name.startsWith("DigBurst")) def = 5.0;
        else if (name.startsWith("SwingFlood") || name.startsWith("CreativeFlood")) def = 4.0;
        else if (name.startsWith("ActionSpam")) def = 3.0;
        else if (name.startsWith("MessageFlood") || name.startsWith("CloseFlood")) def = 2.0;
        else def = 1.0;
        ConfigManager current = CONFIG;
        return current == null ? def : current.getDoubleElse("shield.weights." + name, def);
    }

    private String dominantCheatLabel() {
        String bestName = null;
        double bestVal = -1.0;
        for (Map.Entry<String, Double> e : perCheck.entrySet()) {
            if (e.getValue() > bestVal) {
                bestVal = e.getValue();
                bestName = e.getKey();
            }
        }
        return labelForCheck(bestName);
    }

    private String topBreakdown() {
        List<Map.Entry<String, Double>> list = new ArrayList<>(perCheck.entrySet());
        list.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(3, list.size());
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(", ");
            sb.append(list.get(i).getKey()).append(":").append(Math.round(list.get(i).getValue() * 10.0) / 10.0);
        }
        return sb.toString();
    }

    private static String labelForCheck(String name) {
        if (name == null) return "UnknownCheck";
        if (name.startsWith("PingSpoof")) return "PingSpoof";
        if (name.startsWith("Backtrack")) return "Backtrack / FakeLag";
        if (name.startsWith("Honeypot")) return "Killaura (Honeypot)";
        if (name.startsWith("Mace")) return "AutoMace";
        if (name.startsWith("SilentSwap")) return "SilentSwap";
        if (name.startsWith("CrystalAura")) return "AutoCrystal";
        if (name.equals("BadPacketsJ") || name.startsWith("AimSilent") || name.startsWith("AimUseItem")) return "SilentRotation";
        if (name.startsWith("AntiKB") || name.startsWith("VelocityCheck") || name.startsWith("Knockback")) return "Anti-Knockback";
        if (name.startsWith("KeepSprint")) return "KeepSprint";
        if (name.startsWith("TriggerBot")) return "TriggerBot";
        if (name.startsWith("AttackTiming") || name.startsWith("ClickEntropy") || name.startsWith("AutoClicker")) return "AutoClicker / TriggerBot";
        if (name.startsWith("SwingOrder") || name.startsWith("NoSwing")) return "Killaura (NoSwing)";
        if (name.startsWith("Hitboxes")) return "Hitboxes";
        if (name.startsWith("Reach")) return "Reach";
        if (name.startsWith("AimAssistLock") || name.startsWith("AimAssistTracker")) return "AimAssist";
        if (name.startsWith("Aim")) return "AimAssist / Killaura";
        if (name.startsWith("Scaffold") || name.startsWith("FastPlace") || name.startsWith("BlockBurst")) return "Scaffold / AutoBridge";
        if (name.contains("Timer")) return "Timer";
        if (name.startsWith("Simulation")) return "Speed / Fly (Simulation)";
        if (name.startsWith("GroundSpoof")) return "GroundSpoof";
        if (name.startsWith("NoFall")) return "NoFall";
        if (name.startsWith("Blink")) return "Blink / FakeLag";
        if (name.startsWith("ChestStealer")) return "ChestStealer";
        if (name.startsWith("AutoArmor")) return "AutoArmor";
        if (name.startsWith("Critical")) return "Criticals";
        if (name.startsWith("InventoryMove") || name.startsWith("MultiActions")) return "InventoryMove";
        if (name.startsWith("AutoTotem")) return "AutoTotem";
        if (name.startsWith("SlotInvalid") || name.startsWith("InvalidPosition")) return "Invalid Packets";
        return name;
    }

    private void escalate(String detectedLabel, String breakdown) {
        List<String> effLadder = (ladder == null || ladder.isEmpty()) ? DEFAULT_LADDER : ladder;
        String playerName = player.getName();
        int strike = BanManager.INSTANCE.addStrike(player.getUniqueId());
        String step = effLadder.get(Math.min(strike - 1, effLadder.size() - 1)).trim();
        String reason = detectedLabel + " detected (C-Flare Shield v15, strike " + strike + ")";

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

        LogUtil.info("C-Flare Shield v15 [" + breakdown + "]: " + playerName + " reached threshold -> " + command);
        final String finalCommand = command;
        GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), () ->
                GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(
                        GrimAPI.INSTANCE.getPlatformServer().getConsoleSender(), finalCommand));
    }
}
