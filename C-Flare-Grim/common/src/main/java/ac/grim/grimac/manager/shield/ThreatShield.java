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
 * ThreatShield v18 (C-Flare): weighted risk scoring that requires corroboration while protecting
 * legitimate players, high-ping connections, and touch/launcher shortcut users from unfair bans.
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
 * v18 (update 36): Added unified CheckTaxonomy (resolving u34 duplicate-mapping critique) and
 * BehavioralMitigator (Vulcan-style fractional buffer/decay, Polar-style advisory mitigation tiers,
 * Grim-style lag-burst freeze, and inter-flag cadence CV profiling). Strictly diagnostic/advisory.
 * v16 (update 33): Adds ConfidenceEngine as a diagnostic forensic layer. It does not independently
 * authorize bans; the established Shield threshold and family gates remain authoritative.
 * v15 (update 30): Added StrikeLedger duplicate-ban guard (skips escalation if BanManager already issued a recent ban).
 * v14 (update 25): AimAssistLock (target-relative v2) weighs like AimAssistTracker, AimAssist* / TriggerBot get the
 * same ping + launcher dampening as the other input-sensitive heuristics, TriggerBot has its own ban label.
 */
public class ThreatShield extends GrimProcessor {
    private static final List<String> DEFAULT_LADDER = List.of("tempban 1d", "tempban 7d", "ban");
    private static final double DEFAULT_THRESHOLD = 45.0;
    private static final double DEFAULT_WINDOW_SECONDS = 300.0;
    private static final double DEFAULT_SINGLE_CAP = 0.6;
    private static final int DEFAULT_MIN_FAMILIES = 3;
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
    private List<String> shadowChecks;
    private long lastReportMs;
    // QA HOLD: these checks remain visible to staff but cannot contribute to Shield bans
    // until the Mineflayer/Paper 1.21.11 false-positive cases are reproduced and resolved.
    // Explicit shield.shadow-checks in a server config still overrides this fallback.
    private static final List<String> DEFAULT_SHADOW = List.of(
            "AimAssist", "TriggerBot", "Post", "AntiKB", "AimModulo360"
    );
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
    /** Not config-loaded and never read inside onReload, so an initialiser is safe here (Rule #6). */
    private final ConfidenceEngine confidence = new ConfidenceEngine();
    /** Not config-loaded and never read inside onReload, so an initialiser is safe here (Rule #6). */
    private final BehavioralMitigator mitigator = new BehavioralMitigator();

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
        shadowChecks = config.getStringListElse("shield.shadow-checks", DEFAULT_SHADOW);
        configLoaded = true;
    }

    /** Called by Check for every recorded flag. Runs even on OP/Creative unless explicitly bypassed. */
    public void onFlag(Check check) {
        // Defensive boundary: a malformed caller must not poison per-player Shield state.
        if (check == null) return;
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
        if (name == null || name.isBlank()) return;

        // These detectors are deliberately non-punitive in punishments/en.yml.
        // Do not let Shield's independent weighted-score escalation silently turn either
        // one into a ban source; retain their forensic evidence for staff review instead.
        if (name.startsWith("Simulation") || name.equalsIgnoreCase("TimerLimit") || name.startsWith("KeepSprint")) {
            int ping = safePing();
            double bw = weightOf(name);
            confidence.recordFlag(name, bw, false, ping, now);
            mitigator.recordFlag(name, 0.0, false, ping, now);
            LiveTrustRegistry.record(player.getUniqueId(), name,
                    LiveTrustRegistry.estimatePercent(score, effThreshold, bw, false, true), false, now);
            publishReport(now);
            return;
        }

        boolean hard = isHardEvidence(name);
        // Server stall (measured by the tick clock): packets queue up and arrive in one burst, so
        // timing/aim/hitbox heuristics are unreliable. Keep the evidence, add no score, no ban.
        long monotonicMs = System.nanoTime() / 1_000_000L;
        boolean serverStalled = ServerStallGuard.stalledRecently(monotonicMs)
                || GrimAPI.INSTANCE.getServerStall().hasStalledSince(System.nanoTime() - 8_000_000_000L);
        if (!hard && serverStalled) {
            int ping = safePing();
            double bw = weightOf(name);
            confidence.recordFlag(name, bw, false, ping, now);
            mitigator.recordFlag(name, 0.0, false, ping, now);
            publishReport(now);
            return;
        }
        double baseWeight = weightOf(name);
        double weight = baseWeight;

        // A Blink / Timer style flag marks an unstable connection (never counts as dampening for itself)
        if (isLagBurstFlag(name)) {
            lastLagBurstMs = now;
            mitigator.markLagBurst(now);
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

        // Shadow checks are evidence for staff only: no score, no combat mute, no ban.
        if (isShadow(name)) {
            int ping = safePing();
            confidence.recordFlag(name, baseWeight, false, ping, now);
            mitigator.recordFlag(name, weight, false, ping, now);
            LiveTrustRegistry.record(player.getUniqueId(), name,
                    LiveTrustRegistry.estimatePercent(score, effThreshold, baseWeight, false, true), false, now);
            publishReport(now);
            return;
        }

        // Only mute attacks on hard/confirmed combat cheats or repeated high-weight flags
        if (effMute) {
            long muteMs = muteMillis(name, weight, hard, perCheck.getOrDefault(name, 0.0));
            if (muteMs > 0L) {
                CombatMute.mute(player.getUniqueId(), muteMs);
            }
        }

        String family = familyOf(name);
        if (family != null && CheckTaxonomy.isCorroborating(CheckTaxonomy.Family.valueOf(family))) {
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

        // Keep forensic evidence aligned with events accepted by the live Shield score.
        // ConfidenceEngine applies its own diagnostic network trust to the raw base weight.
        int pingNow = safePing();
        confidence.recordFlag(name, baseWeight, hard, pingNow, now);
        mitigator.recordFlag(name, add, hard, pingNow, now);
        perCheck.merge(name, add, Double::sum);
        score += add;
        LiveTrustRegistry.record(player.getUniqueId(), name,
                LiveTrustRegistry.estimatePercent(score, effThreshold, baseWeight, hard, false), hard, now);
        publishReport(now);

        // Escalate when score hits threshold AND either hard evidence was seen OR enough cheat families agree
        boolean enoughEvidence = hardEvidenceChecks.size() >= 2 || cheatFamilies >= effMinFamilies;
        if (score >= effThreshold && enoughEvidence && now - lastActionMs > 10_000L) {
            lastActionMs = now;
            String detectedLabel = dominantCheatLabel();
            String breakdown = topBreakdown();
            String confTag = confidence.compactTag(now);
            String mitTag = mitigator.compactTag(now);
            String fullReport = confidence.formatReport(player.getName(), now) + "\nMitigation: " + mitTag;
            ConfidenceEngine.putShadowReport(player.getUniqueId(), fullReport);
            lastReportMs = now + 60_000L; // keep the escalation report readable for a minute
            score = 0.0;
            perCheck.clear();
            familyChecks.clear();
            hardEvidenceChecks.clear();
            confidence.reset();
            mitigator.reset();
            String enrichedBreakdown = breakdown + " | " + confTag + " | " + mitTag;
            if (BanManager.INSTANCE.hasRecentBan(player.getUniqueId())) {
                LogUtil.info("C-Flare Shield v18 [" + enrichedBreakdown + "]: skipped duplicate escalation for " + player.getName());
                return;
            }
            escalate(detectedLabel, enrichedBreakdown);
        }
    }

    private boolean isShadow(String name) {
        if (name == null || name.isBlank()) return false;
        List<String> list = shadowChecks != null ? shadowChecks : DEFAULT_SHADOW;
        for (String prefix : list) {
            if (prefix != null && !prefix.isBlank() && name.startsWith(prefix)) return true;
        }
        return false;
    }

    private void publishReport(long now) {
        if (now - lastReportMs < 1_000L) return;
        lastReportMs = now;
        ConfidenceEngine.putShadowReport(player.getUniqueId(),
                confidence.formatReport(player.getName(), now) + "\nMitigation: " + mitigator.compactTag(now));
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
            try {
                if (CheckTaxonomy.isCorroborating(CheckTaxonomy.Family.valueOf(fam))) count++;
            } catch (IllegalArgumentException ignored) {
                // Unknown legacy/config family labels must never count as independent evidence.
            }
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

    /** Canonical family key shared with ConfidenceEngine and BehavioralMitigator. */
    private static String familyOf(String name) {
        CheckTaxonomy.Family family = CheckTaxonomy.classify(name);
        return family == CheckTaxonomy.Family.UNKNOWN ? null : family.name();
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
            if (CheckTaxonomy.Family.COMBAT_BEHAVIOR.name().equals(family)
                    || CheckTaxonomy.Family.TRIGGER.name().equals(family)) {
                return Math.min(6_000L, (long) (weight * 250.0));
            }
        }
        return 0L;
    }

    private static boolean isHardEvidence(String name) {
        return CheckTaxonomy.isHardEvidence(name);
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
        return CheckTaxonomy.friendlyLabel(name);
    }

    private void escalate(String detectedLabel, String breakdown) {
        List<String> effLadder = (ladder == null || ladder.isEmpty()) ? DEFAULT_LADDER : ladder;
        String playerName = player.getName();
        int strike = BanManager.INSTANCE.addStrike(player.getUniqueId());
        String step = effLadder.get(Math.min(strike - 1, effLadder.size() - 1)).trim();
        String reason = detectedLabel + " detected (C-Flare Shield v18, strike " + strike + ")";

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

        LogUtil.info("C-Flare Shield v18 [" + breakdown + "]: " + playerName + " reached threshold -> " + command);
        final String finalCommand = command;
        GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), () ->
                GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(
                        GrimAPI.INSTANCE.getPlatformServer().getConsoleSender(), finalCommand));
    }
}
