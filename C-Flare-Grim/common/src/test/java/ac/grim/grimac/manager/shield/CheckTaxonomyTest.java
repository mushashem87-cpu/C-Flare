package ac.grim.grimac.manager.shield;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CheckTaxonomyTest {
    // Snapshot of all flag-producing @CheckData names in this source tree. Add new signal checks here
    // when adding their corresponding family mapping. CombatMute is excluded because it never flags.
    private static final String[] SIGNAL_CHECK_NAMES = {
        "AimAssistLock", "AimAssistTracker", "AimAssistZeroLag", "AimConsistency", "AimDuplicateLook", "AimEntropy",
        "AimFactor", "AimGCD", "AimInvalid", "AimJitter", "AimLinear", "AimModulo360",
        "AimQuantization", "AimRepeat", "AimRounding", "AimSilent", "AimSmooth", "AimSnap",
        "AimSnappy", "AimSnappyPitch", "AimUseItem", "AutoClickerA", "AutoClickerB", "ClickEntropy",
        "BadPacketsA", "BadPacketsB", "BadPacketsC", "BadPacketsD", "BadPacketsE", "BadPacketsF",
        "BadPacketsG", "BadPacketsH", "BadPacketsI", "BadPacketsJ", "BadPacketsK", "BadPacketsL",
        "BadPacketsM", "BadPacketsN", "BadPacketsO", "BadPacketsP", "BadPacketsQ", "BadPacketsR",
        "BadPacketsS", "BadPacketsT", "BadPacketsU", "BadPacketsV", "BadPacketsW", "BadPacketsX",
        "BadPacketsY", "BadPacketsZ", "Baritone", "AirLiquidBreak", "FarBreak", "FastBreak",
        "InvalidBreak", "MultiBreak", "NoSwingBreak", "PositionBreakA", "PositionBreakB", "RotationBreak",
        "WrongBreak", "ActionSpam", "AttackBurst", "AttackRate", "BlockBurst", "ClickFlood",
        "CloseFlood", "CreativeFlood", "DigBurst", "HotbarSpam", "InvalidPosition", "MessageFlood",
        "PacketFlood", "PingSpoof", "SlotInvalid", "SwingFlood", "UseItemBurst", "ChatA",
        "ChatB", "ChatC", "ChatD", "AttackTiming", "AuraSwitch", "Backtrack",
        "CriticalA", "CrystalAura", "FastStab", "Hitboxes", "Honeypot", "InvalidInteractCursor",
        "InvalidInteractTarget", "KeepSprintA", "MultiInteractA", "MultiInteractB", "NoSwingA", "Reach",
        "SelfInteract", "SwingOrder", "TriggerBot", "TriggerBotA", "VelocityCheckA", "CrashA",
        "CrashB", "CrashC", "CrashD", "CrashE", "CrashF", "CrashG",
        "CrashH", "CrashI", "ElytraA", "ElytraB", "ElytraC", "ElytraD",
        "ElytraE", "ElytraF", "ElytraG", "ElytraH", "ElytraI", "ExploitA",
        "ExploitB", "NoFall", "AutoArmorA", "AutoTotemA", "ChestStealerA", "InventoryMoveA",
        "InventoryMoveB", "SilentSwap", "MaceA", "MaceB", "MaceC", "MaceD",
        "Post", "TransactionOrder", "BlinkA", "NoSlow", "MultiActionsA", "MultiActionsB",
        "MultiActionsC", "MultiActionsD", "MultiActionsE", "MultiActionsF", "MultiActionsG", "PacketOrderA",
        "PacketOrderB", "PacketOrderC", "PacketOrderD", "PacketOrderE", "PacketOrderF", "PacketOrderG",
        "PacketOrderH", "PacketOrderI", "PacketOrderJ", "PacketOrderK", "PacketOrderL", "PacketOrderM",
        "PacketOrderN", "PacketOrderO", "PacketOrderP", "GroundSpoof", "Simulation", "Phase",
        "AirLiquidPlace", "DuplicateRotPlace", "FabricatedPlace", "FarPlace", "FastPlaceA", "InvalidPlaceCursor",
        "InvalidPlaceFace", "MultiPlace", "PositionPlace", "RotationPlace", "ScaffoldRhythm", "ScaffoldSnap",
        "SprintA", "SprintB", "SprintC", "SprintD", "SprintE", "SprintF",
        "SprintG", "NegativeTimer", "TickTimer", "Timer", "TimerLimit", "VehicleTimer",
        "VehicleA", "VehicleB", "VehicleC", "VehicleD", "VehicleE", "VehicleF",
        "AntiExplosion", "AntiKB"
    };

    @Test
    void everyCurrentFlagProducingCheckHasAnExplicitFamily() {
        for (String checkName : SIGNAL_CHECK_NAMES) {
            assertNotEquals(CheckTaxonomy.Family.UNKNOWN, CheckTaxonomy.classify(checkName), checkName);
        }
        assertEquals(CheckTaxonomy.Family.UNKNOWN, CheckTaxonomy.classify("CombatMute"));
    }

    @Test
    void previouslyUnmappedProtocolChecksHaveAnExplicitFamily() {
        assertFamily(CheckTaxonomy.Family.EXPLOIT,
                "CrashA", "CrashI", "ExploitA", "ChatA", "ChatB", "ChatD",
                "InvalidInteractCursor", "InvalidInteractTarget", "SelfInteract");
    }

    @Test
    void placementAndBreakingChecksShareOneWorldInteractionFamily() {
        assertFamily(CheckTaxonomy.Family.WORLD_INTERACTION,
                "MultiPlace", "PositionPlace", "InvalidPlaceFace", "RotationPlace",
                "DuplicateRotPlace", "FabricatedPlace", "InvalidPlaceCursor", "AirLiquidPlace",
                "FarPlace", "FastPlaceA", "ScaffoldRhythm", "ScaffoldSnap", "FastBreak",
                "RotationBreak", "NoSwingBreak", "PositionBreakA", "PositionBreakB",
                "InvalidBreak", "MultiBreak", "FarBreak", "WrongBreak", "AirLiquidBreak");
    }

    @Test
    void packetSequenceChecksCannotManufactureMultipleFamilies() {
        assertFamily(CheckTaxonomy.Family.PACKET_ORDER,
                "PacketOrderA", "PacketOrderP", "TransactionOrder", "Post",
                "MultiActionsA", "MultiActionsG");
    }

    @Test
    void vehiclesAreSeparateFromPlayerMovement() {
        assertFamily(CheckTaxonomy.Family.VEHICLE,
                "VehicleA", "VehicleF", "VehicleTimer");
        assertFamily(CheckTaxonomy.Family.MOVEMENT,
                "ElytraA", "Phase", "NoSlow", "Baritone", "SprintA", "ChatC", "Timer");
    }

    @Test
    void combatAndTimingChecksKeepTheirExistingFamilies() {
        assertFamily(CheckTaxonomy.Family.COMBAT_BEHAVIOR,
                "AntiExplosion", "FastStab", "MultiInteractA", "AntiKB", "CrystalAura");
        assertFamily(CheckTaxonomy.Family.PACKET_TIMING,
                "PacketFlood", "ClickFlood", "HotbarSpam", "SwingFlood", "UseItemBurst");
        assertFamily(CheckTaxonomy.Family.AIM, "AimEntropy");
        assertEquals(CheckTaxonomy.Family.EXPLOIT, CheckTaxonomy.classify("AimInvalid"));
        assertFamily(CheckTaxonomy.Family.TRIGGER, "TriggerBot", "AutoClickerA", "AttackTiming");
        assertFamily(CheckTaxonomy.Family.REACH_HITBOX, "Reach", "Hitboxes", "Backtrack");
    }

    @Test
    void unknownAndSpamNeverCorroborateAndDoNotBecomeHardEvidence() {
        // CombatMute has CheckData metadata but never emits a detection flag; it is intentionally unclassified.
        assertEquals(CheckTaxonomy.Family.UNKNOWN, CheckTaxonomy.classify("CombatMute"));
        assertEquals(CheckTaxonomy.Family.UNKNOWN, CheckTaxonomy.classify("FutureUnmappedCheck"));
        assertEquals(CheckTaxonomy.Family.UNKNOWN, CheckTaxonomy.classify(" "));
        assertEquals(CheckTaxonomy.Family.UNKNOWN, CheckTaxonomy.classify(null));
        assertFalse(CheckTaxonomy.isCorroborating(CheckTaxonomy.Family.UNKNOWN));
        assertFalse(CheckTaxonomy.isCorroborating(CheckTaxonomy.Family.SPAM));
        assertTrue(CheckTaxonomy.isCorroborating(CheckTaxonomy.Family.WORLD_INTERACTION));
        assertFalse(CheckTaxonomy.isHardEvidence("CrashA"));
        assertFalse(CheckTaxonomy.isHardEvidence("InvalidInteractTarget"));
        assertTrue(CheckTaxonomy.isHardEvidence("Honeypot"));
    }

    private static void assertFamily(CheckTaxonomy.Family expected, String... checks) {
        for (String check : checks) {
            assertEquals(expected, CheckTaxonomy.classify(check), check);
        }
    }
}
