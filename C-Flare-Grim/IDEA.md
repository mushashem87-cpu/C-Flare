# C-Flare (Grim fork, Minecraft Java 1.21.11) - IDEA.md

Made in IRAQ - CloudFlareiq

## RULES (always)
1. Update IDEA.md (PROGRESS, FUTURE IDEAS, CHANGELOG) BEFORE changing any code.
2. Updates ship as `C-Flare-update-N.zip` = changed files only, root `common/...`. N goes up by 1 every time.
3. GitHub Actions `apply-update-and-build` unpacks the zip and builds the jar.
4. A false flag on a legit player is a bug. Fix thresholds first, ban ladders second.
5. Say plainly what was NOT tested.
6. `Check.onReload` runs INSIDE the Check constructor (before the subclass fields are initialised). Never use an instance field object (null there) or an initialiser on a config-loaded field (it overwrites the value) in onReload. Use static holders or no initialiser.

## PROGRESS (update 18 — Live Log Verified Fix)
- [x] Build fix: AimInvalid no longer uses `RotationUpdate#getTo()` (does not exist in this Grim version)
- [x] 15 packet guards in `checks/impl/cflare` (flood / burst / invalid packets)
- [x] Includes update 16 fix (`ExemptList` static) so this single zip applies cleanly directly on top of update 15
- [x] Fixed `onReload` field-initialiser overwrite bug in `ThreatShield` and `HoneypotBot` (`shield.threshold: 80` and `honeypot.*` were previously overwritten back to hardcoded defaults inside the constructor!)
- [x] Honeypot v3: **completely invisible** (`EntityData` index 0 = `0x20` Invisible, index 4 = Silent, index 5 = NoGravity, `listed = false`, `onGround = false`, realistic random ping `25..115 ms`)
- [x] **NEW — Polar / Karhu / Intave inspired checks (zero name collisions with built-in Grim checks):**
  - `AttackTiming`: inter-attack variance / coefficient-of-variation check (catches cooldown-locked 1.21.x KillAura, TriggerBot & smart AutoClickers that stay under CPS limits; skips ping `> 180 ms`)
  - `AimConsistency`: yaw-vs-pitch decoupling check (catches smooth AimAssist / KillAura that locks yaw onto moving targets with zero vertical drift during combat; skips mobile/touch launchers)
  - `ScaffoldRhythm`: inter-block-place variance check (catches automated Scaffold / AutoBridge with robotic placement timing; skips ping `> 180 ms`)
  - `ClickEntropy`: statistical kurtosis + duplicate-delay autoclicker check on `ARM_ANIMATION` (catches flat-randomized & equal-delay humanized autoclickers; skips ping `> 180 ms`)
  - `SwingOrder`: per-tick attack-to-swing pairing check (catches silent/delayed-swing KillAura variants; buffer `>= 4.0`)
  - `ScaffoldSnap`: sharp snap-and-return rotation check on block placement (catches silent scaffold modules; skips mobile/launcher brands & ping `> 200 ms`)
  - `CrystalAura`: End Crystal ID-prediction (`< 25 ms` spawn-to-hit) and fast place-break loop (`<= 95 ms`) check for 1.21.11 Crystal PvP (skips fast-break on ping `> 200 ms`)
  - `Backtrack`: detects FakeLag / Backtrack suppressing movement packets (`> 450 ms` gap) while attacking (skips ping `> 220 ms` and warmup ticks)
- [x] `MaceB` / `MaceD` timing variance: calculates inter-repeat interval standard deviation (`std=...ms`) and tags robotic spacing as `auto-rhythm` to separate AutoMace from human touch-launcher shortcut taps
- [x] `SilentSwap`: ping-aware 1-tick tolerance (`+2` repeats when ping `> 250 ms`) and ping diagnostics
- [x] `ThreatShield v8`: hard-evidence separation (`Honeypot`, `AimInvalid`, `InvalidPosition`, `SlotInvalid`), ping dampening on heuristic checks, dedicated `SPAM` family (chat/UI floods never ban), safer `CombatMute`, touch/launcher brand dampening, weights/families for `AttackTiming`, `AimConsistency`, `ScaffoldRhythm`
- [x] Punishments v17: `Honeypot` 2 VL -> 7d ban, `PacketGuard` floods kick instead of 1d ban, `InvalidSlot` hard-exploit group (`2:0` 3d ban), new `TimingGuard` group (`4:0` 1d ban), safer thresholds on `Mace`, `SilentSwap`, `BurstGuard`, `DoomsDayExtra`
- [ ] NOT tested: full Gradle build, Java compilation in sandbox (only JRE 17 available, no `javac`), a live server, real cheat clients, touch launcher clients

## BUGS found & fixed
### update 18 (PROVEN by live server logs 21:44-21:48, 2026-12-19)
- **Live proof update 17 built & worked:** ZERO NullPointerExceptions, and invisible Honeypot v3 caught `AutoMace` at `21:45:03` (`angle=65deg, bot#1=2.7b, invis`) and `21:45:09` (`angle=85deg, bot#1=2.7b, invis`), banning `#U8NBRD`!
- **ROOT CAUSE of false bans without cheats (`#DT5NKF`, `#G4F3K5`, `#JMVBKU`, `#62E2PZ`):**
  `AimUseItem` ran a broken pre-tick `instant-spoof` check comparing `USE_ITEM` rotation against the *previous* tick's `player.yaw/player.pitch`. In vanilla 1.21+, `USE_ITEM` arrives *before* the end-of-tick flying packet, so flicking the camera to throw a `wind_charge` (`diff=17..60°`) or eating `rotten_flesh` (`diff=15.6°`) caused instant false flags, cancelled throws, and 1d bans even with cheats **disabled** (`21:46:26 AutoMace disabled`).
- **Fix in update 18:** Removed `instant-spoof`, raised `SEVERE_ANGLE_DEG` from `6.0` -> `12.0`, added `buffer >= 2.0`, always compares against BOTH `player.yaw/pitch` and `player.lastYaw/lastPitch` on the tick packet, lowered `AimUseItem` Shield weight (`15 -> 10`), and bumped `SilentRotation` punishment (`3:0 -> 5:0`).

### update 16 / 17 (latest.log 20:35, 2026-12-19)
`NullPointerException: Cannot invoke ExemptList.reload(...) because "this.exempt" is null` in `SilentSwap.onReload`
-> thrown from `Check.<init>` -> `CheckManager.<init>` -> `PlayerDataManager.addUser`.
Effect: the player's whole CheckManager failed to build, so every player joined with NO checks at all (commands still worked).
Fix: `ExemptList` is now static (included in update 17 zip too, since `C-Flare-full.zip` was still at update 15).

### update 17 (found by auditing all `onReload` overrides)
1. `ThreatShield` and `HoneypotBot` had field initialisers (`private double threshold = 25.0;`, `private boolean enabled = true;`, etc.) on config-loaded fields. Because `onReload` runs inside `super(player)`, those initialisers silently **overwrote** `config.yml` values back to defaults on every join (e.g., `shield.threshold: 80` was ignored!). Fixed by removing initialisers and guarding defaults.
2. `HoneypotPackets` never sent `WrapperPlayServerEntityMetadata` with the `0x20` invisible flag, so the bots spawned as **visible** player models behind the player. Fixed in v3.
3. `CombatMute` muted attacks on the very first `MaceB`/`SilentSwap` flag (`weight >= 6.0`), hurting legit touch-launcher players. Now only mutes on hard/confirmed combat cheats or repeated high-weight flags.
4. `punishments/en.yml` tempbanned for 1 day on `PacketGuard` floods (chat/close/hotbar spam) and on 1 single `Honeypot` hit. Rebalanced so floods kick, hard exploits ban fast, and heuristic checks require repeated evidence.

## KNOWN ISSUE (touch launchers & shortcut macros)
Touch launchers (Pojav / Zalith / FoldCraft / Amethyst / FCL / etc.) can have shortcut buttons that bundle "select slot + attack (+ select back)" in one press.
Fixes built into update 17:
1. Default `mace.swap-hits: 5`, `mace.swap-hit-swaps: 3`, `mace.auto-combos: 3`, `mace.cancel-after: 3`, `silentswap.zero-tick: 2`, `silentswap.one-tick: 3`.
2. `ThreatShield` dampens `Mace`/`SilentSwap`/`HotbarSpam` heuristic weight by `shield.launcher-shortcut-scale` (`0.75` default) for known mobile/launcher brands and by ping when `> 180 ms` / `> 300 ms`.
3. `AimConsistency` skips mobile/touch launcher brands (horizontal-only thumb drags are normal).
4. `AttackTiming` and `ScaffoldRhythm` skip high-ping players (`> 180 ms`).
5. `MaceB` / `MaceD` print `std=...ms` and `auto-rhythm` so staff can immediately distinguish robotic AutoMace from human shortcut taps.
6. `CombatMute` does not silence a player on a single borderline swap flag.
7. `PacketGuard` kicks instead of tempbanning 1d for hotbar/close/message floods.
8. Put trusted players (UUID preferred) in `cflare-exempt.players`.

## CONFIG (all optional, defaults shown)
```yaml
honeypot:
  enabled: true
  invisible: true    # sends EntityData 0x20 (Invisible) + Silent + NoGravity
  bots: 3            # 1..3
  distance: 3.2
  min-angle: 50
  combat-seconds: 6
shield:
  enabled: true
  combat-mute: true  # only mutes on hard/confirmed combat cheats or repeats
  threshold: 45
  window-seconds: 300
  single-check-cap: 0.6
  min-families-for-ban: 2
  launcher-shortcut-scale: 0.75
  ladder:
    - "tempban 1d"
    - "tempban 7d"
    - "ban"
mace:
  swap-hits: 5
  swap-hit-swaps: 3
  auto-combos: 3
  cancel-after: 3    # hits are only dropped from the Nth repeat on
silentswap:
  zero-tick: 2
  one-tick: 3
cflare-exempt:
  players: []        # names or UUIDs: skipped by MaceB, MaceD, SilentSwap and ThreatShield
```

## FUTURE IDEAS
- Per-check tuning command in game (`/cflare tune <check> <value>`) so thresholds change without a rebuild
- Evidence log: last 5 s of packets written to a file when a ban fires, for appeals
- Discord webhook message with the check, VL and the Shield score breakdown
- Automated Gradle/CI compile + unit tests for `AimJitter`, `AimSnappyPitch`, `HoneypotMath`, `AttackTiming`, and `ThreatShield` scoring rules
- Honeypot: optional random real player names from the online tab list to fool advanced AntiBot filters
- Entropy / kurtosis check on combat rotation deltas (companion to `AimEntropy`)

## CHANGELOG
### update 18
- FIX: Removed broken `AimUseItem` pre-tick `instant-spoof` check that falsely banned legit `wind_charge` / eating / camera flicks (#DT5NKF, #G4F3K5, #JMVBKU)
- TUNING: `AimUseItem` threshold `6 -> 12 deg` with `buffer >= 2.0`, always compares both current & previous tick rotation; `AimUseItem` weight `15 -> 10` in ThreatShield; `SilentRotation` `3:0 -> 5:0` in punishments/en.yml
### update 17
- FIX: Removed field initialisers on config-loaded fields in `ThreatShield` and `HoneypotBot` so `shield.threshold` and `honeypot.*` config values actually apply on join
- FIX: Includes update 16 static `ExemptList` fix (safe directly on top of update 15)
- HONEYPOT v3: Completely invisible bots (`EntityData` 0x20 Invisible, Silent, NoGravity, `listed=false`, `onGround=false`, realistic random ping `25..115 ms`), configurable `honeypot.invisible: true`
- NEW CHECKS (Polar/Karhu/Intave style): `AttackTiming` (cooldown-locked Aura/TriggerBot timing variance), `AimConsistency` (yaw-vs-pitch decoupling), `ScaffoldRhythm` (automated bridge/scaffold timing variance)
- MACE/SILENTSWAP: Inter-repeat timing variance (`std=...ms` / `auto-rhythm`) in `MaceB` & `MaceD`; ping-aware 1-tick tolerance in `SilentSwap`
- SHIELD v8: Higher safer default threshold (`25 -> 45`), hard-evidence separation (`Honeypot`, `AimInvalid`, `InvalidPosition`, `SlotInvalid`), ping dampening on heuristic checks, dedicated `SPAM` family, safer `CombatMute`, touch/launcher brand dampening
- PUNISHMENTS v17: `Honeypot` 2 VL -> 7d ban, `PacketGuard` floods kick instead of 1d ban, `InvalidSlot` split from `PacketGuard`, `TimingGuard` added, safer thresholds on `Mace`, `SilentSwap`, `BurstGuard`, `DoomsDayExtra`
### update 16
- FIX: NullPointerException in update 15 that disabled all checks (ExemptList static, no initialisers on config-loaded fields)
### update 15
- MaceB / MaceD / SilentSwap read thresholds from config; defaults are more tolerant than update 14
- Attack cancel in MaceB / MaceD only from the 3rd repeat inside 90 s (`mace.cancel-after`)
- `cflare-exempt.players` (new `ExemptList` helper), also honoured by ThreatShield
### update 14
- Honeypot v2 (3 bots), AimSnappyPitch, AimJitter, CombatMute, CreativeFlood, CloseFlood
### update 13
- AttackRate, MessageFlood, SlotInvalid, UseItemBurst, DigBurst; ThreatShield weights / families
### update 12
- Fix AimInvalid build error; PacketFlood, ClickFlood, InvalidPosition, AttackBurst, BlockBurst, SwingFlood, ActionSpam, HotbarSpam; punishment groups InvalidRotation, InvalidPosition, PacketGuard, BurstGuard
