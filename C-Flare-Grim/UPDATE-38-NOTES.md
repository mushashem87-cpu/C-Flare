# C-Flare Update 38 (built on u36; the u37 ZIP was not supplied)

## Fixes
- Shadow Mode was bypassed: ThreatShield could temp-ban on AimAssist + TriggerBot flags. Checks starting with
  `shield.shadow-checks` (default AimAssist, TriggerBot) are now forensic only (no score, mute or ban).
- Shield report is published on normal flags, not only at escalation. New `/cflare shield <player>` (cflare.shield).
- AimAssistLock: magnet evidence windows no longer overlap; a sustained lock counts again if the bearing swept 8+ deg.
- TriggerBot: missed swings counted per client tick (CLIENT_TICK_END); cooldown spread 70->50 ms, std 22->15 ms.
  u37 loosened thresholds were not applied (simulation: 100% false flags at 35 ms click jitter).
- ReplayRecorder: pack is sent even with replay off; standing players' attack frames kept; adds brand, ping, hits.
- EmbeddedPackServer: 4 HTTP threads, LAN address preferred over docker/VPN, failed start retried after 60 s.

## Checked
- javac -Xlint:all against hand-written stubs, no warnings (CloudCommandService NOT compiled: one added line).
- AimAssistLock old vs new on synthetic packets: slow sustained lock 0 -> 4 flags; straight chase 0 -> 0.
- Cadence rule: Monte Carlo of the window logic (Gaussian jitter), not real players.

## NOT checked
Gradle build against real dependencies, live server, real false-positive rates, /cflare shield, pack download,
whether cflare-pack.zip is inside your JAR (it is not in the Slim ZIP).

ReplayRecorder and CloudCommandService are based on Slim-v26; any later edits to them would be overwritten.
