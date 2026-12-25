package ac.grim.grimac.manager.shield;

/**
 * Single authoritative check-family taxonomy shared across C-Flare Shield components.
 *
 * <p>Families describe independent classes of evidence, not individual checks. Checks that
 * observe the same underlying action stream deliberately share a family so they cannot inflate
 * cross-family corroboration merely by producing several flags for one event.</p>
 *
 * <p>Unknown names fail closed: they may remain visible in ordinary check logs, but they do not
 * participate in family corroboration until explicitly classified here.</p>
 */
public final class CheckTaxonomy {

    /** Independent evidence families; SPAM and UNKNOWN never corroborate cheat escalations. */
    public enum Family {
        AIM,
        TRIGGER,
        REACH_HITBOX,
        COMBAT_BEHAVIOR,
        MOVEMENT,
        WORLD_INTERACTION,
        PACKET_ORDER,
        VEHICLE,
        PACKET_TIMING,
        EXPLOIT,
        SPAM,
        UNKNOWN
    }

    // Shared immutable prefix tables avoid allocating varargs arrays on the flag-processing path.
    private static final String[] EXPLOIT_PREFIXES = {
            "Honeypot", "AimInvalid", "SlotInvalid", "InvalidPosition", "PingSpoof",
            "BadPackets", "Crash", "Exploit", "InvalidInteract", "SelfInteract",
            "ChatA", "ChatB", "ChatD"
    };
    private static final String[] SPAM_PREFIXES = {
            "MessageFlood", "CloseFlood", "CreativeFlood", "ActionSpam"
    };
    private static final String[] PACKET_ORDER_PREFIXES = {
            "PacketOrder", "TransactionOrder", "Post", "MultiActions"
    };
    private static final String[] WORLD_INTERACTION_PREFIXES = {
            "Scaffold", "FastPlace", "MultiPlace", "PositionPlace", "InvalidPlace",
            "RotationPlace", "DuplicateRotPlace", "FabricatedPlace", "AirLiquidPlace", "FarPlace",
            "FastBreak", "RotationBreak", "NoSwingBreak", "PositionBreak", "InvalidBreak",
            "MultiBreak", "FarBreak", "WrongBreak", "AirLiquidBreak"
    };
    private static final String[] TRIGGER_PREFIXES = {
            "TriggerBot", "AutoClicker", "AttackTiming", "ClickEntropy", "AttackBurst",
            "AttackRate", "SwingOrder", "NoSwing"
    };
    private static final String[] REACH_PREFIXES = {"Reach", "Hitboxes", "Backtrack"};
    private static final String[] COMBAT_PREFIXES = {
            "Mace", "SilentSwap", "CrystalAura", "AuraSwitch", "Critical", "KeepSprint",
            "AntiKB", "Velocity", "Knockback", "ChestStealer", "AutoArmor", "AutoTotem",
            "AntiExplosion", "FastStab", "MultiInteract"
    };
    private static final String[] MOVEMENT_PREFIXES = {
            "Simulation", "GroundSpoof", "NoFall", "Blink", "Elytra", "Phase", "NoSlow",
            "Baritone", "Sprint", "ChatC", "InventoryMove", "BlockBurst", "DigBurst"
    };
    private static final String[] PACKET_TIMING_PREFIXES = {
            "PacketFlood", "ClickFlood", "HotbarSpam", "SwingFlood", "UseItemBurst"
    };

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

        // Checks in this group protect protocol/server boundaries. They are not hard evidence
        // by themselves unless isHardEvidence() explicitly says so.
        if (startsWithAny(name, EXPLOIT_PREFIXES)) {
            return Family.EXPLOIT;
        }

        if (startsWithAny(name, SPAM_PREFIXES)) {
            return Family.SPAM;
        }

        // Packet ordering / conflicting action sequences are one evidence source even when
        // separate checks describe inventory, swing, transaction, or movement packet order.
        if (startsWithAny(name, PACKET_ORDER_PREFIXES)) {
            return Family.PACKET_ORDER;
        }

        // Placement, scaffolding, and breaking checks all observe world-interaction behavior.
        // Keeping them together avoids treating several checks on one block action as independent.
        if (startsWithAny(name, WORLD_INTERACTION_PREFIXES)) {
            return Family.WORLD_INTERACTION;
        }

        if (name.startsWith("Vehicle")) {
            return Family.VEHICLE;
        }

        if (name.startsWith("Aim")) {
            return Family.AIM;
        }

        if (startsWithAny(name, TRIGGER_PREFIXES)) {
            return Family.TRIGGER;
        }

        if (startsWithAny(name, REACH_PREFIXES)) {
            return Family.REACH_HITBOX;
        }

        if (startsWithAny(name, COMBAT_PREFIXES)) {
            return Family.COMBAT_BEHAVIOR;
        }

        if (startsWithAny(name, MOVEMENT_PREFIXES) || name.contains("Timer")) {
            return Family.MOVEMENT;
        }

        if (startsWithAny(name, PACKET_TIMING_PREFIXES)) {
            return Family.PACKET_TIMING;
        }

        return Family.UNKNOWN;
    }

    private static boolean startsWithAny(String name, String[] prefixes) {
        for (String prefix : prefixes) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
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
        if (name.startsWith("NoSwingBreak")) return "NoSwing (World Interaction)";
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
        if (name.startsWith("Vehicle")) return "Vehicle Protocol";
        if (name.startsWith("PacketOrder") || name.startsWith("TransactionOrder") || name.startsWith("Post")) {
            return "Packet Order";
        }
        if (name.startsWith("Crash") || name.startsWith("Exploit") || name.startsWith("InvalidInteract")) {
            return "Protocol Exploit";
        }
        if (name.startsWith("FastBreak") || name.endsWith("Break") || name.endsWith("Place")) {
            return "World Interaction";
        }
        return name;
    }
}
