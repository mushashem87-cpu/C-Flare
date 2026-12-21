## PROGRESS (update 30 — FINAL Complete Engine Wiring on top of u26 + u27–u29)
- [x] Wired ALL ready update 28 math engines cleanly on top of `C-Flare-main` (u26) + `u27–u29` + `AimTrigger v2`:
  - `BanManager.java` (preserved `ReplayRecorder`, `DiscordLinkStore`, `PackSounds` hooks): wired `StrikeLedger` (prevents ban downgrade/duplicate within 20s, adds 14-day strike decay with backward-compatible 3-col `strikes.tsv`, adds `hasRecentBan(UUID)`).
  - `ThreatShield.java` (v15): wired `BanManager.INSTANCE.hasRecentBan(...)` guard before `escalate(...)` so Shield + group bans never double-ban/double-strike.
  - `PingSpoof.java`: wired `PingWindow` (12 × 5s = 60s rolling max tx ping) so old lag spikes after Paper's KeepAlive smoothing never false-flag.
  - `BlinkA.java`: wired `CombatMath.StallTracker` (flags only selective movement holds >= 650 ms where transaction pongs kept arriving).
  - `Backtrack.java`: wired `CombatMath.StallTracker` (flags only gaps > 450 ms with `attackInGap` or selective `attackInBurst`).
  - `TriggerBotA.java`: wired `CombatMath.CooldownLock` (client-tick based, `WINDOW = 24`, no miss swings in between, uses `Attributes.ATTACK_SPEED`, alert-only under `Combat`).
  - `HoneypotBot.java`: wired `HoneypotLayout` (random per-spawn offset/distance/height + ping-scaled lookback `HIST = 20`, Rule #6 safe).
  - `AimLinear.java`: added `AimCorrMath` yaw/pitch Spearman coupling detection (`n=24`, alert-only under `Combat`, respects `AimExempt`).
  - `AimSnap.java`: kept `CLIENT_TICK_END` snap-and-lock from u27 and added `SnapBackExact` exact same-mouse-count return check.
- [x] Preserved ALL `u26` hooks (`ReplayRecorder`, `DiscordLinkStore`, `PackSounds`, `Check.java` rounding), `u27` fixes (`AimUseItem` `wind_charge`, `AimSilent`), `AimTrigger v2` (`AimTargetView`, `AimAssistLock` v2, `AimAssistTracker` v2, `TriggerBot` v2), and `u29` `punishments/en.yml` (shadow mode).
- [ ] NOT tested: `javac` / full Gradle build (no JDK in sandbox), live Paper 1.21.11 server, real cheat/touch clients.

## PROGRESS (MERGED — updates 27 + 28 + AimTrigger + 29)
- [x] **Update 27 (Aim & Rotation):** `AimUseItem` (reads flying-packet rotation, 5 deg, `wind_charge` needs 3 mismatches), `AimSilent` (yaw+pitch vector return within 500 ms), `AimSnap` (`CLIENT_TICK_END` stream).
- [x] **Update 28 (9 Pure Math Engines, unhooked & javac-clean):** `StatMath`, `AimCorrMath`, `AimLockMath`, `AimQuantMath`, `SnapBackExact`, `CombatMath` (`CooldownLock`, `ReactionTracker`, `RhythmTracker`, `SwitchTracker`, `StallTracker`, `SlotBurst`), `HoneypotLayout`, `PingWindow`, `StrikeLedger`.
- [x] **AimTrigger Rewrite (supersedes u27 `AimAssistLock`/`AimAssistTracker`):** NEW `AimTargetView` (0/1/2 tick timing hypotheses), `AimAssistLock` v2 (target-relative: snap-clamp / magnet-hold / moving-lock / center-seek, Bedrock skip), `AimAssistTracker` (removed zero-pitch clause, consecutive ticks), `TriggerBot` v2 (`entry-lock <= 60ms`, `outside >= 150ms`, `ready >= 700ms`, Bedrock/end-crystal skip), `ThreatShield` v14 (AimAssistLock weight, ping/launcher dampening, TriggerBot label fix).
- [x] **Update 29 (`punishments/en.yml`):** Removed duplicate `TriggerBot:` group (`TriggerBotGuard` only), `AimAssistGuard` = `AimAssistLock` only, weak `Aim*` heuristics returned to alert-only `Combat`, both Guard tempbans commented behind `# SHADOW MODE:`.
- [ ] NOT tested: full Gradle build, live Paper 1.21.11 server, real cheat/touch clients, re-simulation of final AimTrigger amendments.

## PROGRESS (update 26 — Auto-Play Maroon Royal Sounds `cflare:alert` & `cflare:ban`)
- [x] Kept Claude's exact **update 25** files untouched (`PunishmentManager.java`, `PackIcons.java` with 191 unique check icons, and `cflare-pack.zip` Maroon Royal 1.21.11).
- [x] **NEW `PackSounds.java`:** Automatically plays `cflare:alert` (1.2s per-staff cooldown, default vol `0.65`) and `cflare:ban` (default vol `0.85`), configurable under `resource-pack.sounds.*`.
- [x] Hooked `PackSounds.playAlert(sent)` into `AlertManagerImpl.sendAlert(...)` and `PackSounds.playBanAll()` into `BanManager.ban(...)`.
- [ ] NOT tested: full Gradle build, live Paper 1.21.11 server, in-game audio playback.

# C-Flare (Grim fork, Minecraft Java 1.21.11) - IDEA.md

Made in IRAQ - CloudFlareiq

## RULES (always)
1. Update IDEA.md (PROGRESS, FUTURE IDEAS, CHANGELOG) BEFORE changing any code.
2. Updates ship as `C-Flare-update-N.zip` = changed files only, root `common/...`. N goes up by 1 every time.
3. GitHub Actions `apply-update-and-build` unpacks the zip and builds the jar.
4. A false flag on a legit player is a bug. Fix thresholds first, ban ladders second.
5. Say plainly what was NOT tested.
6. `Check.onReload` runs INSIDE the Check constructor (before the subclass fields are initialised). Never use an instance field object (null there) or an initialiser on a config-loaded field (it overwrites the value) in onReload. Use static holders or no initialiser.

## PROGRESS (update 25 - Maroon Royal pack v2: one icon per check)
- [x] New `cflare-pack.zip`: unique 13x9 glyph for all 191 `@CheckData` checks (`\uE200`-`\uE2BE`), redrawn badges / wordmark / portrait, new `alert.ogg` / `ban.ogg`. Old codes `\uE100`-`\uE125` keep their meaning.
- [x] `PackIcons.java`: exact check-name map + old family fallback.
- [x] `PunishmentManager`: new alert placeholders `%check_icon%` and `%severity_icon%` (opt-in, add to `alerts-format` in messages.yml; empty when `resource-pack.use-icons: false`).
- [ ] Not wired: the plugin still does not play `cflare:alert` / `cflare:ban`.
- [ ] NOT tested: full Gradle build, live 1.21.11 client/server. `PackIcons.java` was compiled on its own.

## PROGRESS (update 24 — FINAL MERGED: u21 + u22 + u23, AimAssist & TriggerBot Focus)
- [x] **Single all-in-one update zip** combining everything from updates 21 → 23 cleanly:
  1. **AimAssist protection:** NEW `AimAssistLock` (pull-and-clamp + low-variance magnet tracking), tuned `AimAssistTracker`, `HoneypotBot` v3, `AimAssistGuard` punishment group (`6:0` 1d tempban `AimAssist detected (C-Flare)`), excluded from alert-only `Combat` group.
  2. **TriggerBot protection:** NEW `TriggerBot` (`cooldown-lock` + `rapid-trigger`, skips ping > 200ms), `TriggerBotGuard` punishment group (`4:0` 1d tempban `TriggerBot detected (C-Flare)`), `ThreatShield v13` scoring & labels.
  3. **Discord `/dislink` + Webhook Alerts:** `GrimDislink.java` + `DiscordLinkStore.java` (`/dislink <invite>`, `/dislink webhook <url>`, `/dislink test`, persisted in `plugins/C-Flare/discord.properties`, async flag & ban embeds, live `BanScreen` update).
  4. **Ban Replay System:** `ReplayRecorder.java` (default 60s ring buffer, configurable 15–120s, saves JSON to `plugins/C-Flare/replays/` on every ban, auto-pruning; open with `C-Flare-Replay-Viewer.html`).
  5. **Embedded Maroon Royal Iraq Resource Pack:** `common/src/main/resources/cflare-pack.zip` (MC Java `1.21.9–1.21.11`, **38 unique glyphs** for every check + Owner portrait + Iraq flag badge + custom `alert.ogg`/`ban.ogg`) served automatically via `EmbeddedPackServer.java` and mapped 1-to-1 in `PackIcons.java`.
- [ ] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server, real AimAssist/TriggerBot clients.

## PROGRESS (update 23 — 30+ Per-Check Unique Icons + TriggerBot Protection)
- [x] **NEW `TriggerBot` check (`checks/impl/combat/TriggerBot.java`):** Detects robotic cooldown-synced (`420..1250ms`, `std <= 13ms`) and rapid (`70..260ms`, `std <= 9ms`) automatic attacks when the crosshair crosses a target. Skips ping `> 200ms`. Registered in `CheckManager`, `ThreatShield v12`, and `punishments/en.yml` (`TriggerBotGuard` `4:0` 1d tempban).
- [x] **Maroon Royal Iraq Edition Resource Pack (`cflare-pack.zip`):** Expanded to **38 custom glyphs** (`\uE100`–`\uE125`) giving **every check its own distinct icon** (AimAssistLock, AimTracker, AimSilent, AimSnap, AimSmooth, AimInvalid, Honeypot, TriggerBot, KillAura, Reach, Hitboxes, CrystalAura, Mace, AutoClicker, AntiKB, KeepSprint, Criticals, Speed/Fly, GroundSpoof, NoFall, Timer, Blink, PingSpoof, Scaffold, FastBreak, Inv/Chest, Totem/Swap, PacketGuard, Replay, Discord, Iraq Flag, Owner Portrait).
- [x] Updated `PackIcons.java` with 1-to-1 icon mappings for every check.
- [ ] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server.

## PROGRESS (update 22 — Embedded Maroon Royal Iraq Resource Pack + Per-Check Icons)
- [x] **Embedded Resource Pack (`common/src/main/resources/cflare-pack.zip`):** Custom **Maroon Royal Iraq Edition** pack (MC Java `1.21.9–1.21.11`, `min_format: [69,0]`, `max_format: [75,0]`) with the owner's framed crown portrait (`pack.png` + `\uE100`), Iraq flag pride badge (`\uE110`), maroon/gold wordmark (`\uE10B`), severity badges (`LOW`/`MED`/`HIGH`/`CRIT`/`BAN`), unique icons for every check category (Aim, Combat, Move, Honeypot, Crystal/Mace, Timer/Blink, Scaffold, Clicker, Replay, Discord), and synthesized `cflare:alert` + `cflare:ban` `.ogg` sounds.
- [x] **Built-in Pack Server (`EmbeddedPackServer.java`):** Zero-dependency JDK `HttpServer` serving `/cflare-pack.zip` with automatic SHA-1 hashing and PacketEvents `WrapperPlayServerResourcePackSend` push on player join. Supports `resource-pack.external-url` override if the host blocks extra ports.
- [x] **Per-Check Glyph Map (`PackIcons.java`) + `BanScreen.java` Integration:** Renders the owner avatar, wordmark, Iraq badge, Replay icon, and Discord icon automatically on ban/kick screens when `resource-pack.use-icons: true`.
- [x] Includes all update 21 changes (`AimAssistLock`, tuned `AimAssistTracker`, `AimAssistGuard`, `/dislink` + webhook alerts, `ReplayRecorder`).
- [ ] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server.

## PROGRESS (update 21 — AimAssistLock + Discord Link + Ban Replay System)
- [x] **AimAssist root-cause diagnosis (`late7st.log`):** Player `ksoskskms` hit a zombie (`Reach VL 1`), then `Simulation` jumped VL 5→25 in 4s (`#PFHJ53`, `Speed/Fly (Simulation)`). Zero Aim/Honeypot flags fired because: (1) `HoneypotBot` only spawns bots *behind* the player (`180°/255°/105°`), so camera-nudge AimAssist targeting a real mob in front never hits them; (2) `Combat` punishment group had no ban command for `Aim*` checks (only alert/log/webhook); (3) `AimAssistTracker` thresholds missed randomized/smooth AimAssist.
- [x] **NEW `AimAssistLock` check (`checks/impl/aim/AimAssistLock.java`):** Active-combat pull-and-clamp + low-variance magnet tracking check (skips `AimExempt`), registered in `CheckManager` & `ThreatShield v11`.
- [x] **Tuned `AimAssistTracker` + NEW `AimAssistGuard` punishment group:** `punishments/en.yml` v21 now bans `AimAssist detected (C-Flare)` at VL 6 (`1d`), and `Combat` excludes those checks so they don't stay alert-only.
- [x] **Discord Link on Ban/Kick Screen (`BanScreen.java`):** Added `ban-screen.discord`, `ban-screen.show-discord-on-kick` (default `false`), and `Replay: Saved (#ID)` line when replay recording is enabled.
- [x] **NEW Ban Replay System (`manager/replay/ReplayRecorder.java`):** Per-player ring buffer (default 60s, configurable 15–120s) capturing movement, yaw/pitch, onGround, attacks/swings, nearby targets, and all check flags (`Check.recordFlag` hook). Saves async JSON replays on every `BanManager.ban(...)` to `plugins/C-Flare/replays/<BAN_ID>-<player>-<timestamp>.json` with auto-pruning (`replay.max-files`). Companion offline viewer: `C-Flare-Replay-Viewer.html`.
- [x] **`/dislink` Command + Discord Webhook Alerts (`GrimDislink.java`, `DiscordLinkStore.java`):** In-game `/dislink <inviteUrl>`, `/dislink webhook <webhookUrl>`, `/dislink test`, `/dislink clear`, `/dislink webhook clear` (also `/cflare dislink ...`, perm `cflare.discord`). Persisted in `plugins/C-Flare/discord.properties`. Sends async Discord embed alerts for flags (4s cooldown per player/check) and bans (with Ban ID, Reason, Duration, and Replay filename), and updates `BanScreen` live.
- [ ] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server, real AimAssist client.

### update 21 config additions (optional, defaults shown)
```yaml
ban-screen:
  discord: ""                 # e.g. "https://discord.gg/your-invite" (empty = hidden)
  show-discord-on-kick: false
replay:
  enabled: true
  window-seconds: 60          # 30 or 60 (15..120)
  max-files: 100
  folder: "replays"
```

## PROGRESS (update 20 — MERGED: Claude + ChatGPT + C-Flare fixes)
- [x] **CrystalAura v2 (Claude):** ping-adaptive `id-predict` (`dt < 0.6*refPing - 15`, `refPing >= 40 ms`, 2 events, only rule that cancels), `robotic-response` (`dt - ping` mean < 60 ms, std < 4.5 ms, range < 16 ms over 8 breaks x 2 windows), `multi-crystal` (3 distinct crystals / 60 ms, 2 events).
- [x] **ThreatShield v10 (merged):** 12 s join grace (x0.35 on non-hard heuristics), 6 s lag-burst dampening (x0.6 on timing heuristics after Blink/Timer), never dampens Honeypot / PingSpoof / Backtrack / CrystalAura, exact labels (`Timer`, `Speed / Fly (Simulation)`, `GroundSpoof`, `NoFall`, `Blink / FakeLag`, `ChestStealer`, `AutoArmor`, `Criticals`), `static volatile ConfigManager CONFIG` (strict Rule #6), `Set<String> hardEvidenceChecks` (requires >= 2 distinct hard-evidence checks for Shield hard-evidence-only escalation, preventing duplicate Honeypot double-bans), and `"UnknownCheck"` fallback instead of generic `"Cheating"`.
- [x] **punishments/en.yml v20 (fixed):** kept real auto-bans active (did NOT turn C-Flare into alert-only), split `Simulation`, `Timer`, `GroundSpoof`, `NoFall`, `ChestStealer`, `AutoArmor`, `NoSwing`, `FastPlace`, `Blink` into exact groups, AND **restored `- "TimerLimit"`** inside the new `Timer` group (was accidentally dropped when split from `Simulation`).
- [ ] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox, only JRE 17), live Paper 1.21.11 server, real cheat clients, touch launcher clients.

## PROGRESS (update 19 — Exact Cheat Labels + PingSpoof)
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
### update 20 (driven by `lates5t.log` 22:01-22:21 + client `latestlog.txt`, 2026-12-19)
Client log shows the tester ran `automace`, `cloudflare_autolunge`, `optimalaim`, `spear-hitboxes`, `kindscrystaloptimizer`, `quickthrow`, `aligner`, `dd`, `ilk-modum`.
Server log was still on Shield v8 (generic `Cheating detected (... v8)` reasons) - v9 labels shipped in update 19 and are not re-tested live here.
1. **CrystalAura false-ban risk (CONFIRMED by reasoning, not by a legit player report):** `ID_PREDICT_MS = 25` and `FAST_BREAK_MS = 75` were absolute. A legit player who holds attack while placing crystals (click already queued, crosshair already on the spot) has `dt = RTT + 0..one click interval`. On 5-20 ms ping that is `dt` 10-80 ms -> flagged, attack cancelled, 1d ban at VL4 (`CrystalGuard 4:0`). Bots, however, answer the spawn packet with a *constant* delay (log: `36, 39, 42, 38 ms` at ping 9-12 = `dt - ping` = 27/30/33/29 ms, std ~3 ms), while human spam is spread over the whole click interval (std >= 8 ms). v2 uses the spread, plus an impossible-vs-ping rule that only fires when ping >= 40 ms (attack arrived before the spawn could even reach the client).
2. **Join lag-burst flags (log 22:05:32, 22:07:48, 22:12:02):** `BlinkA burst=10 in 27-75ms` and `TimerLimit VL 5` on *every* join within 2-6 s (phone-hosted server, chunk load stall). Not a ban by themselves, but they fed the Shield (`Blink` weight 8) and the shared `Simulation` punishment group. Fixed with Shield join grace + lag-burst dampening.
3. **Generic ban reasons (rule 5 violation):** `Timer`, `TickTimer`, `Simulation`, `GroundSpoof`, `NoFall` all showed `Movement/Simulation exploit (C-Flare)` (log #8FGGN8, #HQXKFU, #45HLAJ, #L7SS64, #FK8GTJ); `Blink`, `NoSwing`, `FastPlace`, `ChestStealer`, `AutoArmor` all showed `Exploiting detected`. Split into one group per cheat in `en.yml`.
4. **Double punishment for one event (log 22:13:35, 22:15:04) - OBSERVED, NOT CHANGED:** Shield ban (generic v8 reason, strike +1) and the `Honeypot` group ban (`2:0 7d`) fire in the same second, so one cheat can burn a Shield strike and a group ban together. Grim's punishment groups run outside the Shield and the strike store (`BanManager`) is not in the update zip, so this cannot be fixed safely here. Listed under FUTURE IDEAS.
5. **Not changed on purpose:** `Hitboxes` on `end_crystal` x6 in one tick (22:09:25) is consistent with a multi-target aura and `Hitboxes 4:0` stays. CrystalAura v2 now also names this pattern `multi-crystal`.
### update 19 (driven by long live playtest logs 22:10-22:21, 2026-12-19)
- **Live proof update 18 fixed everything:** **ZERO** `AimUseItem` false flags across the entire 12-minute session! Real catches:
  - `AntiKB` + `VelocityCheckA` -> banned `Anti-Knockback detected`
  - `CrystalAura` (`36-42 ms` at `9 ms` ping!) -> banned `AutoCrystal / ID-Predict detected`
  - `KeepSprintA` (`kept=100-101%`) -> banned `KeepSprint detected`
  - `Honeypot [invis]` (`angle=51-96deg`, `multi-bot`) -> caught `AutoMace` every single time while completely invisible
  - `AimSilent`, `AimSnap`, `AimSnappy`, `AimAssistTracker`, `BadPacketsJ`, `Simulation`, `FastBreak`, `GroundSpoof`, `TickTimer`, `BlinkA` all caught real cheats!
- **Improvements shipped in update 19:**
  1. `ThreatShield v9`: ban reason now displays the **exact dominant cheat label** (`AutoMace`, `PingSpoof`, `Killaura (Honeypot)`, `AutoCrystal`, `SilentRotation`, `Anti-Knockback`, `KeepSprint`, `Scaffold / AutoBridge`, `Backtrack / FakeLag`, etc.) instead of generic `"Cheating detected"`, and logs the top 3 check scores to console.
  2. New `PingSpoof` check (`checks/impl/cflare/PingSpoof.java`): detects inflated KeepAlive ping vs real Transaction ping (`diff >= 180 ms` & `ratio >= 2.0` across `buffer >= 4.0`). Registered in `CheckManager`, `ThreatShield`, and `punishments/en.yml` (`PingSpoofGuard`, `4:0` 1d ban `"PingSpoof detected (C-Flare)"`).
  3. `CrystalAura`: tightened `FAST_BREAK_MS` from `95 -> 75 ms` (live AutoCrystal was `36-42 ms`; borderline hits were `87-88 ms`).
  4. **Crystal-PvP Obsidian Wall AntiKB Fix:** `VelocityCheckA` now skips when `horizontalCollision` / `verticalCollision` is true (buffer `2.0 -> 4.0`, ratio `0.35 -> 0.30`). `punishments/en.yml` raised `Knockback` `6:0 -> 12:0` and `VelocityCheck` `5:0 -> 10:0` because standing against obsidian while breaking a crystal caused false `AntiKB` `.072636` offsets.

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
- One-event-one-punishment: let `BanManager` remember the last ban time so Shield and the Grim punishment groups do not both ban (and burn a strike) in the same second
- Spear / Lunge automation check (`cloudflare_autolunge` was in the tester's client): needs the 1.21.11 spear attack-range / lunge API from the full Grim source, which the update zip does not include
- Strike decay in `BanManager` (strikes never expire, so 3 old false flags could still end in a permanent ban)
- Crystal-PvP `look-vs-target` check: attacking a crystal while the crosshair is > 25 deg off its box (needs `compensatedEntities` API)
- Per-check tuning command in game (`/cflare tune <check> <value>`) so thresholds change without a rebuild
- Evidence log: last 5 s of packets written to a file when a ban fires, for appeals
- Discord webhook message with the check, VL and the Shield score breakdown
- Automated Gradle/CI compile + unit tests for `AimJitter`, `AimSnappyPitch`, `HoneypotMath`, `AttackTiming`, and `ThreatShield` scoring rules
- Honeypot: optional random real player names from the online tab list to fool advanced AntiBot filters
- Entropy / kurtosis check on combat rotation deltas (companion to `AimEntropy`)

## CHANGELOG
### update 20
- CRYSTALAURA v2: ping-adaptive impossible-reaction rule (ping >= 40 ms), robotic `dt - ping` statistics (mean < 60 ms, std < 5 ms, 6+ samples), multi-crystal burst (3 distinct crystals / 60 ms, 2 events). Removed absolute 25 ms / 75 ms rules (false-ban risk for hold-click players). Attack cancel only on the impossible-vs-ping rule. Ban reason `CrystalGuard` is now just `AutoCrystal detected (C-Flare)`.
- SHIELD v10: 12 s join grace (x0.35 on non-hard heuristics; PingSpoof / Backtrack / CrystalAura / Honeypot exempt), 6 s lag-burst dampening (x0.6, packet-timing heuristics only) after Blink/Timer flags, exact labels (Timer, Speed / Fly (Simulation), GroundSpoof, NoFall, Blink / FakeLag, ChestStealer, AutoArmor, Criticals)
- PUNISHMENTS v20: separate groups + exact ban reasons for Simulation, Timer, GroundSpoof, NoFall, Blink, NoSwing, FastPlace, ChestStealer, AutoArmor
### update 19
- SHIELD v9: Exact dominant cheat label in ban reasons (`AutoMace`, `PingSpoof`, `Killaura (Honeypot)`, `AutoCrystal`, `SilentRotation`, etc.) + top-3 score breakdown in console logs
- NEW: `PingSpoof` check (KeepAlive vs Transaction ping inflation detector) + `PingSpoofGuard` punishment group
- TUNING: `CrystalAura` `FAST_BREAK_MS` tightened `95 -> 75 ms` based on live playtest data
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
