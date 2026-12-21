package ac.grim.grimac.manager.resourcepack;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Glyphs of {@code cflare-pack.zip} (Maroon Royal). One unique icon per check. */
public final class PackIcons {
    public static final String OWNER          = "\uE100";
    public static final String LOW            = "\uE101";
    public static final String MED            = "\uE102";
    public static final String HIGH           = "\uE103";
    public static final String CRIT           = "\uE104";
    public static final String BAN            = "\uE105";
    public static final String AIM_LOCK       = "\uE106";
    public static final String AIM_TRACK      = "\uE107";
    public static final String AIM_SILENT     = "\uE108";
    public static final String AIM_SNAP       = "\uE109";
    public static final String AIM_SMOOTH     = "\uE10A";
    public static final String WORDMARK       = "\uE10B";
    public static final String HONEYPOT       = "\uE10C";
    public static final String CRYSTAL        = "\uE10D";
    public static final String MACE           = "\uE10E";
    public static final String TRIGGERBOT     = "\uE10F";
    public static final String IRAQ           = "\uE110";
    public static final String CLICKER        = "\uE111";
    public static final String REACH          = "\uE112";
    public static final String HITBOXES       = "\uE113";
    public static final String KILLAURA       = "\uE114";
    public static final String VELOCITY       = "\uE115";
    public static final String KEEPSPRINT     = "\uE116";
    public static final String CRITICALS      = "\uE117";
    public static final String MOVE           = "\uE118";
    public static final String GROUNDSPOOF    = "\uE119";
    public static final String NOFALL         = "\uE11A";
    public static final String TIMER          = "\uE11B";
    public static final String BLINK          = "\uE11C";
    public static final String PINGSPOOF      = "\uE11D";
    public static final String SCAFFOLD       = "\uE11E";
    public static final String INV            = "\uE11F";
    public static final String SWAP           = "\uE120";
    public static final String REPLAY         = "\uE121";
    public static final String DISCORD        = "\uE122";
    public static final String PACKET         = "\uE123";
    public static final String DIG            = "\uE124";
    public static final String AIM_BAD        = "\uE125";
    public static final String WORDMARK_SMALL = "\uE126";
    public static final String CREST          = "\uE127";
    public static final String THREATSHIELD   = "\uE128";
    public static final String KICK           = "\uE129";
    public static final String MUTE           = "\uE12A";
    public static final String WEBHOOK        = "\uE12B";
    public static final String MADE_IN_IRAQ   = "\uE12C";
    public static final String DIVIDER        = "\uE12D";

    private static final Map<String, String> BY_CHECK = new HashMap<>();

    static {
        BY_CHECK.put("aimassistlock", "\uE200"); // AimAssistLock (aim)
        BY_CHECK.put("aimassisttracker", "\uE201"); // AimAssistTracker (aim)
        BY_CHECK.put("aimconsistency", "\uE202"); // AimConsistency (aim)
        BY_CHECK.put("aimduplicatelook", "\uE203"); // AimDuplicateLook (aim)
        BY_CHECK.put("aimentropy", "\uE204"); // AimEntropy (aim)
        BY_CHECK.put("aimgcd", "\uE205"); // AimGCD (aim)
        BY_CHECK.put("aiminvalid", "\uE206"); // AimInvalid (aim)
        BY_CHECK.put("aimjitter", "\uE207"); // AimJitter (aim)
        BY_CHECK.put("aimlinear", "\uE208"); // AimLinear (aim)
        BY_CHECK.put("aimmodulo360", "\uE209"); // AimModulo360 (aim)
        BY_CHECK.put("aimrepeat", "\uE20A"); // AimRepeat (aim)
        BY_CHECK.put("aimsilent", "\uE20B"); // AimSilent (aim)
        BY_CHECK.put("aimsmooth", "\uE20C"); // AimSmooth (aim)
        BY_CHECK.put("aimsnap", "\uE20D"); // AimSnap (aim)
        BY_CHECK.put("aimsnappy", "\uE20E"); // AimSnappy (aim)
        BY_CHECK.put("aimsnappypitch", "\uE20F"); // AimSnappyPitch (aim)
        BY_CHECK.put("aimuseitem", "\uE210"); // AimUseItem (aim)
        BY_CHECK.put("autoclickera", "\uE211"); // AutoClickerA (autoclicker)
        BY_CHECK.put("autoclickerb", "\uE212"); // AutoClickerB (autoclicker)
        BY_CHECK.put("clickentropy", "\uE213"); // ClickEntropy (autoclicker)
        BY_CHECK.put("badpacketsa", "\uE214"); // BadPacketsA (badpackets)
        BY_CHECK.put("badpacketsb", "\uE215"); // BadPacketsB (badpackets)
        BY_CHECK.put("badpacketsc", "\uE216"); // BadPacketsC (badpackets)
        BY_CHECK.put("badpacketsd", "\uE217"); // BadPacketsD (badpackets)
        BY_CHECK.put("badpacketse", "\uE218"); // BadPacketsE (badpackets)
        BY_CHECK.put("badpacketsf", "\uE219"); // BadPacketsF (badpackets)
        BY_CHECK.put("badpacketsg", "\uE21A"); // BadPacketsG (badpackets)
        BY_CHECK.put("badpacketsh", "\uE21B"); // BadPacketsH (badpackets)
        BY_CHECK.put("badpacketsi", "\uE21C"); // BadPacketsI (badpackets)
        BY_CHECK.put("badpacketsj", "\uE21D"); // BadPacketsJ (badpackets)
        BY_CHECK.put("badpacketsk", "\uE21E"); // BadPacketsK (badpackets)
        BY_CHECK.put("badpacketsl", "\uE21F"); // BadPacketsL (badpackets)
        BY_CHECK.put("badpacketsm", "\uE220"); // BadPacketsM (badpackets)
        BY_CHECK.put("badpacketsn", "\uE221"); // BadPacketsN (badpackets)
        BY_CHECK.put("badpacketso", "\uE222"); // BadPacketsO (badpackets)
        BY_CHECK.put("badpacketsp", "\uE223"); // BadPacketsP (badpackets)
        BY_CHECK.put("badpacketsq", "\uE224"); // BadPacketsQ (badpackets)
        BY_CHECK.put("badpacketsr", "\uE225"); // BadPacketsR (badpackets)
        BY_CHECK.put("badpacketss", "\uE226"); // BadPacketsS (badpackets)
        BY_CHECK.put("badpacketst", "\uE227"); // BadPacketsT (badpackets)
        BY_CHECK.put("badpacketsu", "\uE228"); // BadPacketsU (badpackets)
        BY_CHECK.put("badpacketsv", "\uE229"); // BadPacketsV (badpackets)
        BY_CHECK.put("badpacketsw", "\uE22A"); // BadPacketsW (badpackets)
        BY_CHECK.put("badpacketsx", "\uE22B"); // BadPacketsX (badpackets)
        BY_CHECK.put("badpacketsy", "\uE22C"); // BadPacketsY (badpackets)
        BY_CHECK.put("badpacketsz", "\uE22D"); // BadPacketsZ (badpackets)
        BY_CHECK.put("baritone", "\uE22E"); // Baritone (baritone)
        BY_CHECK.put("airliquidbreak", "\uE22F"); // AirLiquidBreak (breaking)
        BY_CHECK.put("farbreak", "\uE230"); // FarBreak (breaking)
        BY_CHECK.put("fastbreak", "\uE231"); // FastBreak (breaking)
        BY_CHECK.put("invalidbreak", "\uE232"); // InvalidBreak (breaking)
        BY_CHECK.put("multibreak", "\uE233"); // MultiBreak (breaking)
        BY_CHECK.put("noswingbreak", "\uE234"); // NoSwingBreak (breaking)
        BY_CHECK.put("positionbreaka", "\uE235"); // PositionBreakA (breaking)
        BY_CHECK.put("positionbreakb", "\uE236"); // PositionBreakB (breaking)
        BY_CHECK.put("rotationbreak", "\uE237"); // RotationBreak (breaking)
        BY_CHECK.put("wrongbreak", "\uE238"); // WrongBreak (breaking)
        BY_CHECK.put("actionspam", "\uE239"); // ActionSpam (cflare)
        BY_CHECK.put("attackburst", "\uE23A"); // AttackBurst (cflare)
        BY_CHECK.put("attackrate", "\uE23B"); // AttackRate (cflare)
        BY_CHECK.put("blockburst", "\uE23C"); // BlockBurst (cflare)
        BY_CHECK.put("clickflood", "\uE23D"); // ClickFlood (cflare)
        BY_CHECK.put("closeflood", "\uE23E"); // CloseFlood (cflare)
        BY_CHECK.put("combatmute", "\uE23F"); // CombatMute (cflare)
        BY_CHECK.put("creativeflood", "\uE240"); // CreativeFlood (cflare)
        BY_CHECK.put("digburst", "\uE241"); // DigBurst (cflare)
        BY_CHECK.put("hotbarspam", "\uE242"); // HotbarSpam (cflare)
        BY_CHECK.put("invalidposition", "\uE243"); // InvalidPosition (cflare)
        BY_CHECK.put("messageflood", "\uE244"); // MessageFlood (cflare)
        BY_CHECK.put("packetflood", "\uE245"); // PacketFlood (cflare)
        BY_CHECK.put("pingspoof", "\uE246"); // PingSpoof (cflare)
        BY_CHECK.put("slotinvalid", "\uE247"); // SlotInvalid (cflare)
        BY_CHECK.put("swingflood", "\uE248"); // SwingFlood (cflare)
        BY_CHECK.put("useitemburst", "\uE249"); // UseItemBurst (cflare)
        BY_CHECK.put("chata", "\uE24A"); // ChatA (chat)
        BY_CHECK.put("chatb", "\uE24B"); // ChatB (chat)
        BY_CHECK.put("chatc", "\uE24C"); // ChatC (chat)
        BY_CHECK.put("chatd", "\uE24D"); // ChatD (chat)
        BY_CHECK.put("attacktiming", "\uE24E"); // AttackTiming (combat)
        BY_CHECK.put("auraswitch", "\uE24F"); // AuraSwitch (combat)
        BY_CHECK.put("backtrack", "\uE250"); // Backtrack (combat)
        BY_CHECK.put("criticala", "\uE251"); // CriticalA (combat)
        BY_CHECK.put("crystalaura", "\uE252"); // CrystalAura (combat)
        BY_CHECK.put("faststab", "\uE253"); // FastStab (combat)
        BY_CHECK.put("hitboxes", "\uE254"); // Hitboxes (combat)
        BY_CHECK.put("honeypot", "\uE255"); // Honeypot (combat)
        BY_CHECK.put("invalidinteractcursor", "\uE256"); // InvalidInteractCursor (combat)
        BY_CHECK.put("invalidinteracttarget", "\uE257"); // InvalidInteractTarget (combat)
        BY_CHECK.put("keepsprinta", "\uE258"); // KeepSprintA (combat)
        BY_CHECK.put("multiinteracta", "\uE259"); // MultiInteractA (combat)
        BY_CHECK.put("multiinteractb", "\uE25A"); // MultiInteractB (combat)
        BY_CHECK.put("noswinga", "\uE25B"); // NoSwingA (combat)
        BY_CHECK.put("reach", "\uE25C"); // Reach (combat)
        BY_CHECK.put("selfinteract", "\uE25D"); // SelfInteract (combat)
        BY_CHECK.put("swingorder", "\uE25E"); // SwingOrder (combat)
        BY_CHECK.put("triggerbot", "\uE25F"); // TriggerBot (combat)
        BY_CHECK.put("triggerbota", "\uE260"); // TriggerBotA (combat)
        BY_CHECK.put("velocitychecka", "\uE261"); // VelocityCheckA (combat)
        BY_CHECK.put("crasha", "\uE262"); // CrashA (crash)
        BY_CHECK.put("crashb", "\uE263"); // CrashB (crash)
        BY_CHECK.put("crashc", "\uE264"); // CrashC (crash)
        BY_CHECK.put("crashd", "\uE265"); // CrashD (crash)
        BY_CHECK.put("crashe", "\uE266"); // CrashE (crash)
        BY_CHECK.put("crashf", "\uE267"); // CrashF (crash)
        BY_CHECK.put("crashg", "\uE268"); // CrashG (crash)
        BY_CHECK.put("crashh", "\uE269"); // CrashH (crash)
        BY_CHECK.put("crashi", "\uE26A"); // CrashI (crash)
        BY_CHECK.put("elytraa", "\uE26B"); // ElytraA (elytra)
        BY_CHECK.put("elytrab", "\uE26C"); // ElytraB (elytra)
        BY_CHECK.put("elytrac", "\uE26D"); // ElytraC (elytra)
        BY_CHECK.put("elytrad", "\uE26E"); // ElytraD (elytra)
        BY_CHECK.put("elytrae", "\uE26F"); // ElytraE (elytra)
        BY_CHECK.put("elytraf", "\uE270"); // ElytraF (elytra)
        BY_CHECK.put("elytrag", "\uE271"); // ElytraG (elytra)
        BY_CHECK.put("elytrah", "\uE272"); // ElytraH (elytra)
        BY_CHECK.put("elytrai", "\uE273"); // ElytraI (elytra)
        BY_CHECK.put("exploita", "\uE274"); // ExploitA (exploit)
        BY_CHECK.put("exploitb", "\uE275"); // ExploitB (exploit)
        BY_CHECK.put("nofall", "\uE276"); // NoFall (groundspoof)
        BY_CHECK.put("autoarmora", "\uE277"); // AutoArmorA (inventory)
        BY_CHECK.put("autototema", "\uE278"); // AutoTotemA (inventory)
        BY_CHECK.put("cheststealera", "\uE279"); // ChestStealerA (inventory)
        BY_CHECK.put("inventorymovea", "\uE27A"); // InventoryMoveA (inventory)
        BY_CHECK.put("inventorymoveb", "\uE27B"); // InventoryMoveB (inventory)
        BY_CHECK.put("silentswap", "\uE27C"); // SilentSwap (inventory)
        BY_CHECK.put("macea", "\uE27D"); // MaceA (mace)
        BY_CHECK.put("maceb", "\uE27E"); // MaceB (mace)
        BY_CHECK.put("macec", "\uE27F"); // MaceC (mace)
        BY_CHECK.put("maced", "\uE280"); // MaceD (mace)
        BY_CHECK.put("post", "\uE281"); // Post (misc)
        BY_CHECK.put("transactionorder", "\uE282"); // TransactionOrder (misc)
        BY_CHECK.put("blinka", "\uE283"); // BlinkA (movement)
        BY_CHECK.put("noslow", "\uE284"); // NoSlow (movement)
        BY_CHECK.put("multiactionsa", "\uE285"); // MultiActionsA (multiactions)
        BY_CHECK.put("multiactionsb", "\uE286"); // MultiActionsB (multiactions)
        BY_CHECK.put("multiactionsc", "\uE287"); // MultiActionsC (multiactions)
        BY_CHECK.put("multiactionsd", "\uE288"); // MultiActionsD (multiactions)
        BY_CHECK.put("multiactionse", "\uE289"); // MultiActionsE (multiactions)
        BY_CHECK.put("multiactionsf", "\uE28A"); // MultiActionsF (multiactions)
        BY_CHECK.put("multiactionsg", "\uE28B"); // MultiActionsG (multiactions)
        BY_CHECK.put("packetordera", "\uE28C"); // PacketOrderA (packetorder)
        BY_CHECK.put("packetorderb", "\uE28D"); // PacketOrderB (packetorder)
        BY_CHECK.put("packetorderc", "\uE28E"); // PacketOrderC (packetorder)
        BY_CHECK.put("packetorderd", "\uE28F"); // PacketOrderD (packetorder)
        BY_CHECK.put("packetordere", "\uE290"); // PacketOrderE (packetorder)
        BY_CHECK.put("packetorderf", "\uE291"); // PacketOrderF (packetorder)
        BY_CHECK.put("packetorderg", "\uE292"); // PacketOrderG (packetorder)
        BY_CHECK.put("packetorderh", "\uE293"); // PacketOrderH (packetorder)
        BY_CHECK.put("packetorderi", "\uE294"); // PacketOrderI (packetorder)
        BY_CHECK.put("packetorderj", "\uE295"); // PacketOrderJ (packetorder)
        BY_CHECK.put("packetorderk", "\uE296"); // PacketOrderK (packetorder)
        BY_CHECK.put("packetorderl", "\uE297"); // PacketOrderL (packetorder)
        BY_CHECK.put("packetorderm", "\uE298"); // PacketOrderM (packetorder)
        BY_CHECK.put("packetordern", "\uE299"); // PacketOrderN (packetorder)
        BY_CHECK.put("packetordero", "\uE29A"); // PacketOrderO (packetorder)
        BY_CHECK.put("packetorderp", "\uE29B"); // PacketOrderP (packetorder)
        BY_CHECK.put("groundspoof", "\uE29C"); // GroundSpoof (prediction)
        BY_CHECK.put("phase", "\uE29D"); // Phase (prediction)
        BY_CHECK.put("simulation", "\uE29E"); // Simulation (prediction)
        BY_CHECK.put("airliquidplace", "\uE29F"); // AirLiquidPlace (scaffolding)
        BY_CHECK.put("duplicaterotplace", "\uE2A0"); // DuplicateRotPlace (scaffolding)
        BY_CHECK.put("fabricatedplace", "\uE2A1"); // FabricatedPlace (scaffolding)
        BY_CHECK.put("farplace", "\uE2A2"); // FarPlace (scaffolding)
        BY_CHECK.put("fastplacea", "\uE2A3"); // FastPlaceA (scaffolding)
        BY_CHECK.put("invalidplacecursor", "\uE2A4"); // InvalidPlaceCursor (scaffolding)
        BY_CHECK.put("invalidplaceface", "\uE2A5"); // InvalidPlaceFace (scaffolding)
        BY_CHECK.put("multiplace", "\uE2A6"); // MultiPlace (scaffolding)
        BY_CHECK.put("positionplace", "\uE2A7"); // PositionPlace (scaffolding)
        BY_CHECK.put("rotationplace", "\uE2A8"); // RotationPlace (scaffolding)
        BY_CHECK.put("scaffoldrhythm", "\uE2A9"); // ScaffoldRhythm (scaffolding)
        BY_CHECK.put("scaffoldsnap", "\uE2AA"); // ScaffoldSnap (scaffolding)
        BY_CHECK.put("sprinta", "\uE2AB"); // SprintA (sprint)
        BY_CHECK.put("sprintb", "\uE2AC"); // SprintB (sprint)
        BY_CHECK.put("sprintc", "\uE2AD"); // SprintC (sprint)
        BY_CHECK.put("sprintd", "\uE2AE"); // SprintD (sprint)
        BY_CHECK.put("sprinte", "\uE2AF"); // SprintE (sprint)
        BY_CHECK.put("sprintf", "\uE2B0"); // SprintF (sprint)
        BY_CHECK.put("sprintg", "\uE2B1"); // SprintG (sprint)
        BY_CHECK.put("negativetimer", "\uE2B2"); // NegativeTimer (timer)
        BY_CHECK.put("ticktimer", "\uE2B3"); // TickTimer (timer)
        BY_CHECK.put("timer", "\uE2B4"); // Timer (timer)
        BY_CHECK.put("timerlimit", "\uE2B5"); // TimerLimit (timer)
        BY_CHECK.put("vehicletimer", "\uE2B6"); // VehicleTimer (timer)
        BY_CHECK.put("vehiclea", "\uE2B7"); // VehicleA (vehicle)
        BY_CHECK.put("vehicleb", "\uE2B8"); // VehicleB (vehicle)
        BY_CHECK.put("vehiclec", "\uE2B9"); // VehicleC (vehicle)
        BY_CHECK.put("vehicled", "\uE2BA"); // VehicleD (vehicle)
        BY_CHECK.put("vehiclee", "\uE2BB"); // VehicleE (vehicle)
        BY_CHECK.put("vehiclef", "\uE2BC"); // VehicleF (vehicle)
        BY_CHECK.put("antiexplosion", "\uE2BD"); // AntiExplosion (velocity)
        BY_CHECK.put("antikb", "\uE2BE"); // AntiKB (velocity)
    }

    private PackIcons() {}

    public static String forCheck(@Nullable String checkName) {
        if (checkName == null) return OWNER;
        String n = checkName.toLowerCase(Locale.ROOT);
        String exact = BY_CHECK.get(n);
        if (exact != null) return exact;
        // not a registered check name (punishment labels etc.): fall back to the family icon
        if (n.contains("threatshield")) return THREATSHIELD;
        if (n.contains("triggerbot")) return TRIGGERBOT;
        if (n.contains("honeypot")) return HONEYPOT;
        if (n.contains("aimassistlock")) return AIM_LOCK;
        if (n.contains("aimassisttracker") || n.contains("aimconsistency")) return AIM_TRACK;
        if (n.contains("aimsilent") || n.contains("aimuseitem")) return AIM_SILENT;
        if (n.contains("aimsnap")) return AIM_SNAP;
        if (n.contains("aimsmooth") || n.contains("aimlinear") || n.contains("aimrepeat") || n.contains("aimgcd")) return AIM_SMOOTH;
        if (n.contains("aiminvalid") || n.contains("aimjitter") || n.contains("aimentropy")) return AIM_BAD;
        if (n.contains("crystal")) return CRYSTAL;
        if (n.contains("mace")) return MACE;
        if (n.contains("reach")) return REACH;
        if (n.contains("hitbox")) return HITBOXES;
        if (n.contains("velocity") || n.contains("antikb") || n.contains("knockback")) return VELOCITY;
        if (n.contains("keepsprint")) return KEEPSPRINT;
        if (n.contains("critical")) return CRITICALS;
        if (n.contains("groundspoof")) return GROUNDSPOOF;
        if (n.contains("nofall")) return NOFALL;
        if (n.contains("pingspoof")) return PINGSPOOF;
        if (n.contains("blink") || n.contains("backtrack") || n.contains("fakelag")) return BLINK;
        if (n.contains("timer")) return TIMER;
        if (n.contains("scaffold") || n.contains("fastplace") || n.contains("blockburst")) return SCAFFOLD;
        if (n.contains("fastbreak") || n.contains("digburst")) return DIG;
        if (n.contains("click") || n.contains("autoclick")) return CLICKER;
        if (n.contains("inventory") || n.contains("cheststealer") || n.contains("autoarmor") || n.contains("multiactions")) return INV;
        if (n.contains("totem") || n.contains("silentswap") || n.contains("hotbar")) return SWAP;
        if (n.contains("simulation") || n.contains("speed") || n.contains("fly")) return MOVE;
        if (n.contains("killaura") || n.contains("attack")) return KILLAURA;
        if (n.contains("packet") || n.contains("slotinvalid") || n.contains("invalidposition")) return PACKET;
        return OWNER;
    }

    public static String forVl(int vl) {
        if (vl >= 15) return CRIT;
        if (vl >= 10) return HIGH;
        if (vl >= 5) return MED;
        return LOW;
    }
}
