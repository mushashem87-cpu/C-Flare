# C-Flare (Grim fork, Minecraft Java 1.21.11) - IDEA.md

Made in IRAQ - CloudFlareiq

## RULES (always)
1. Update IDEA.md (PROGRESS, FUTURE IDEAS, CHANGELOG) BEFORE changing any code.
2. Updates ship as `C-Flare-update-N.zip` = changed files only, root `common/...`. N goes up by 1 every time.
3. GitHub Actions `apply-update-and-build` unpacks the zip and builds the jar.
4. A false flag on a legit player is a bug. Fix thresholds first, ban ladders second.
5. Say plainly what was NOT tested.

## PROGRESS (update 15)
- [x] Build fix: AimInvalid no longer uses `RotationUpdate#getTo()` (does not exist in this Grim version)
- [x] 15 packet guards in `checks/impl/cflare` (flood / burst / invalid packets)
- [x] ThreatShield v7: hard-evidence weight, BUILD + PACKET families, x1.25 for 3+ families
- [x] CombatMute: attack packets dropped for a few seconds after a combat-cheat flag
- [x] Honeypot v2: up to 3 hidden bots behind the player, multi-bot flag
- [x] AimSnappyPitch, AimJitter
- [x] MaceB / MaceD / SilentSwap: thresholds in config, hits cancelled only after repeats, player exempt list
- [ ] NOT tested: full Gradle build, a live server, real cheat clients (only compiled against stubs of the API)

## KNOWN ISSUE (found in update 14, fixed in 15)
Touch launchers can have shortcut buttons that do "select slot + attack (+ select back)" in one press.
The server sees the packets inside ONE client tick, exactly like an AutoMace module, so MaceB flagged
`swap-hit x2 in 90s` on a legit player (video, 2026-12-19). The server cannot tell the two apart.
Fixes, strongest first:
1. In the launcher macro, wait at least 2 ticks (100 ms) between the slot switch and the attack. Then the packets are never in the same tick and no check fires.
2. Keep the defaults of update 15 (5 swap-hits, 3 swap-hit-swaps, cancel from the 3rd repeat) so a few macro hits do not flag or get dropped.
3. Put trusted players (UUID preferred) in `cflare-exempt.players`.

## CONFIG (all optional, defaults shown)
```yaml
honeypot:
  enabled: true
  bots: 3            # 1..3
  distance: 3.2
  min-angle: 50
  combat-seconds: 6
shield:
  enabled: true
  combat-mute: true  # drop attacks for weight*0.3 s (max 10 s) after a combat flag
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
- Detect touch/mobile clients (client brand / input pattern) and loosen the same-tick rules only for them
- Per-check tuning command in game (`/cflare tune <check> <value>`) so thresholds change without a rebuild
- Evidence log: last 5 s of packets written to a file when a ban fires, for appeals
- Discord webhook message with the check, VL and the Shield score breakdown
- Movement / reach prediction checks (needs the full Grim source, not only the update zip)
- Unit tests for the statistics (AimJitter, AimSnappyPitch, flood windows) with recorded rotation data
- Honeypot: random bot skins and names taken from the real tab list

## CHANGELOG
### update 15
- MaceB / MaceD / SilentSwap read thresholds from config; defaults are more tolerant than update 14 (MaceB 2/1 -> 5/3, MaceD 1 -> 3, SilentSwap 1/2 -> 2/3)
- Attack cancel in MaceB / MaceD only from the 3rd repeat inside 90 s (`mace.cancel-after`)
- `cflare-exempt.players` (new `ExemptList` helper), also honoured by ThreatShield
### update 14
- Honeypot v2 (3 bots), AimSnappyPitch, AimJitter, CombatMute, CreativeFlood, CloseFlood
### update 13
- AttackRate, MessageFlood, SlotInvalid, UseItemBurst, DigBurst; ThreatShield weights / families
### update 12
- Fix AimInvalid build error; PacketFlood, ClickFlood, InvalidPosition, AttackBurst, BlockBurst, SwingFlood, ActionSpam, HotbarSpam; punishment groups InvalidRotation, InvalidPosition, PacketGuard, BurstGuard
