# C-Flare Update 31 — Live-Test Fixes & Resource Pack Overhaul

Grounded in `late6st.log` / `latestlog.txt` (`C-Flare 2.3.75-cde516a`, Paper `1.21.11`, packetevents `v2.15.2`).

## Changes Applied
1. **`PackSounds.java`** (fixes Paper async command spam on every alert):
   - Wrapped `dispatchCommand` in `GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), ...)` in both `playAlert` and `playBanAll`.
   - Eliminates `Command Dispatched Async: execute at <player> run playsound cflare:alert ...`.

2. **`EmbeddedPackServer.java`** (forced auto-download + rejoin fix + IP auto-detect):
   - Changed default `resource-pack.required` from `false` to `true` so joining players are forced to download `cflare-pack.zip`.
   - Replaced the stale static `Set<UUID> SENT` with a synchronized `WeakHashMap`-backed `Set<GrimPlayer>` so every rejoin re-receives the pack automatically with zero memory leaks (plus `onQuit(UUID)` helper).
   - Auto-detects a non-loopback IPv4 address when `resource-pack.public-host` is blank or `127.0.0.1`.
   - Added HTTP `HEAD` probe support and `Cache-Control: no-cache` header.

3. **`TriggerBot.java`, `CombatMath.java`, `AimTargetView.java`** (moving-combat fix):
   - `TriggerBot.READY_AT_ENTRY_MS`: `700L` -> `500L` (fixes silent discard of continuous ~550ms sword hits).
   - `TriggerBot.ENTRY_RING` / `ENTRY_NEED` / `entryBuf`: `8/6/2.0` -> `6/5/1.5`.
   - `TriggerBot.CADENCE_BREAK_MS`: `120L` -> `180L`.
   - `AimTargetView.HALF_WIDTH`: `0.45` -> `0.35`, `MAX_GAP_MS`: `140L` -> `200L`.
   - `CombatMath.CooldownLock`: `WINDOW` `24` -> `16`, `lastShare >= 0.90`, soft step-back (`count - 2`) on brief moving target gaps with 0 miss swings instead of wiping the entire window.

4. **`AimAssistLock.java` & `AimAssistTracker.java`** (0 flags in live test -> reachable detection):
   - Kept `MAX_PING_MS = 200` and Geyser/Bedrock brand exemption unchanged (fair to high-ping & Bedrock players).
   - Relaxed `magnet-hold` (`28t`, `23` held, `0.7 deg`, `buf 1.5`), `moving-lock` (`20t`, `18` held, `1.6 deg`, `buf 1.5`), `center-seek` (`36t`, `28` toward, `buf 1.2`), and halved `BUF_DECAY` (`0.0008`).
   - `AimAssistTracker`: `WINDOW` `12`, `MIN_YAW` `1.0f`, `ATTACK_WINDOW_MS` `1200L`, `MAX_SAMPLE_GAP_MS` `120L`, `buffer >= 1.5`.

5. **Preserved**:
   - `AimSnap.java` keeps the `rotationUpdate.newYaw()` / `rotationUpdate.newPitch()` compile fix from u30.
   - `punishments/en.yml` keeps `TriggerBotGuard` and `AimAssistGuard` in **Shadow Mode** (tempban lines commented) until live false-positive verification is complete.

## Server Setup Reminder
Open TCP port **`25580`** on your host firewall / panel (or set `resource-pack.public-host` / `external-url` in `config.yml`).

## Verification Status
- Verified: exact string replacements, `GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(...)` signature against `ThreatShield.java`, and ZIP integrity.
- NOT executed in this sandbox: full Gradle/Paper compile and live Minecraft gameplay test (run your GitHub Actions build and re-test TriggerBot while strafing, AimAssist, and pack auto-download on rejoin).
