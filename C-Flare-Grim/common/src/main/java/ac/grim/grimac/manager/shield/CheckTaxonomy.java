package ac.grim.grimac.manager.shield;

/**
 * Single authoritative check-family taxonomy shared across C-Flare Shield components (update 35).
 * <p>
 * Resolves the Update 34 audit finding where {@code ThreatShield.familyOf()} and
 * {@code ConfidenceEngine.classifyFamily()} maintained separate diverging mappings.
 * Pure Java, zero external dependencies, thread-safe (stateless).
 */
public final class CheckTaxonomy {

    /** Independent cheat families; SPAM and UNKNOWN never corroborate cheat escalations. */
    public enum Family {
        AIM,
        TRIGGER,
        REACH_HITBOX,
        COMBAT_BEHAVIOR,
        MOVEMENT,
        PACKET_TIMING,
        EXPLOIT,
        SPAM,
        UNKNOWN
    }

    private CheckTaxonomy() {
    }

    /** Returns {@code true} if the family may participate in multi-family corroboration. */
    public static boolean isCorroborating(Family family) {
        return family != null && family != Family.SPAM && family != Family.UNKNOWN;
    }

    /**
     * Classifies a C-Flare or Grim check name into a single canonical family.
     * Unrecognized or blank check names return {@link Family#UNKNOWN} so they never
     * accidentally trigger false cross-family corroboration.
     */
    public static Family classify(String name) {
        if (name == null || name.isBlank()) {
            return Family.UNKNOWN;
        }
        if (name.startsWith("MessageFlood") || name.startsWith("CloseFlood")
                || name.startsWith("CreativeFlood") || name.startsWith("ActionSpam")) {
            return Family.SPAM;
        }
        if (name.startsWith("Honeypot") || name.startsWith("AimInvalid")
                || name.startsWith("SlotInvalid") || name.startsWith("InvalidPosition")
                || name.startsWith("PingSpoof") || name.startsWith("BadPackets")) {
            return Family.EXPLOIT;
        }
        if (name.startsWith("Aim")) {
            return Family.AIM;
        }
        if (name.startsWith("TriggerBot") || name.startsWith("AutoClicker")
                || name.startsWith("AttackTiming") || name.startsWith("ClickEntropy")
                || name.startsWith("AttackBurst") || name.startsWith("AttackRate")
                || name.startsWith("SwingOrder") || name.startsWith("NoSwing")) {
            return Family.TRIGGER;
        }
        if (name.startsWith("Reach") || name.startsWith("Hitboxes") || name.startsWith("Backtrack")) {
            return Family.REACH_HITBOX;
        }
        if (name.startsWith("Mace") || name.startsWith("SilentSwap") || name.startsWith("CrystalAura")
                || name.startsWith("AuraSwitch") || name.startsWith("Critical")
                || name.startsWith("KeepSprint") || name.startsWith("AntiKB")
                || name.startsWith("Velocity") || name.startsWith("Knockback")
                || name.startsWith("ChestStealer") || name.startsWith("AutoArmor")
                || name.startsWith("AutoTotem")) {
            return Family.COMBAT_BEHAVIOR;
        }
        if (name.startsWith("Simulation") || name.startsWith("GroundSpoof") || name.startsWith("NoFall")
                || name.startsWith("Blink") || name.startsWith("Scaffold") || name.startsWith("FastPlace")
                || name.startsWith("BlockBurst") || name.startsWith("DigBurst")
                || name.startsWith("InventoryMove") || name.startsWith("MultiActions")
                || name.contains("Timer")) {
            return Family.MOVEMENT;
        }
        if (name.startsWith("PacketFlood") || name.startsWith("ClickFlood")
                || name.startsWith("HotbarSpam") || name.startsWith("SwingFlood")
                || name.startsWith("UseItemBurst")) {
            return Family.PACKET_TIMING;
        }
        return Family.UNKNOWN;
    }

    /** Returns {@code true} for physically impossible / trap-confirmed hard-evidence detectors. */
    public static boolean isHardEvidence(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        return name.startsWith("Honeypot")
                || name.startsWith("AimInvalid")
                || name.startsWith("InvalidPosition")
                || name.startsWith("SlotInvalid");
    }

    /** Human-readable canonical label for alerts, logs, and escalation reasons. */
    public static String friendlyLabel(String name) {
        if (name == null || name.isBlank()) return "UnknownCheck";
        if (name.startsWith("PingSpoof")) return "PingSpoof";
        if (name.startsWith("Backtrack")) return "Backtrack / FakeLag";
        if (name.startsWith("Honeypot")) return "Killaura (Honeypot)";
        if (name.startsWith("Mace")) return "AutoMace";
        if (name.startsWith("SilentSwap")) return "SilentSwap";
        if (name.startsWith("CrystalAura")) return "AutoCrystal";
        if (name.equals("BadPacketsJ") || name.startsWith("AimSilent") || name.startsWith("AimUseItem")) {
            return "SilentRotation";
        }
        if (name.startsWith("AntiKB") || name.startsWith("VelocityCheck") || name.startsWith("Knockback")) {
            return "Anti-Knockback";
        }
        if (name.startsWith("KeepSprint")) return "KeepSprint";
        if (name.startsWith("TriggerBot")) return "TriggerBot";
        if (name.startsWith("AttackTiming") || name.startsWith("ClickEntropy") || name.startsWith("AutoClicker")) {
            return "AutoClicker / TriggerBot";
        }
        if (name.startsWith("SwingOrder") || name.startsWith("NoSwing")) return "Killaura (NoSwing)";
        if (name.startsWith("Hitboxes")) return "Hitboxes";
        if (name.startsWith("Reach")) return "Reach";
        if (name.startsWith("AimAssistLock") || name.startsWith("AimAssistTracker")) return "AimAssist";
        if (name.startsWith("Aim")) return "AimAssist / Killaura";
        if (name.startsWith("Scaffold") || name.startsWith("FastPlace") || name.startsWith("BlockBurst")) {
            return "Scaffold / AutoBridge";
        }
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
}
