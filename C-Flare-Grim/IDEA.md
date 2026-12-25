# C-Flare — IDEA / Update 125 FULL
**Target:** Paper 1.21.11, Java 21 runtime.  
**Source base:** `C-Flare-main (6).zip`, canonical root `C-Flare-main/C-Flare-Grim/`.  
**Merged input:** `C-Flare-update-124-FULL.zip`.  
**Delivery:** flat-root overlay ZIP, apply at repository root.

## Objective
Merge Update 124 into the actual canonical source, correct integration hazards, and respond to supplied QA evidence. The objective is stronger detection with fewer unjustified punishments—not more bans.

## Included systems
1. **LagWindow:** monotonic time; detects a 300 ms tick gap or 200 ms sampled ping rise; up to 20 catch-up credits per event, 100 per minute, and 10 seconds of grace per minute; rejects stale/backwards samples.
2. **Timer / TimerLimit:** both use bounded catch-up credits. TimerLimit remains setback/alert-only by default.
3. **Simulation / AntiKB:** heuristic scoring is suppressed during a measured player lag window. Large offsets may still be set back; this is not general movement immunity.
4. **Dual stall protection:** `GrimAPI.getServerStall()` detects whole-process/GC pauses; `ServerStallGuard` independently detects Bukkit/Paper tick-thread stalls while Netty remains active. Timer, TimerLimit, and ThreatShield consult both. Heuristic evidence is retained but adds no Shield score during the eight-second recovery window. KeepSprint is non-punitive. Default heuristic escalation requires three independent check families.
5. **KeepSprintA:** charged-hit gate uses monotonic nanoseconds; automatic punishment removed pending real-client validation.
6. **Anti-ESP:** Paper pre-tracking visibility checks, per-viewer hidden-container masking, four-block close visibility, 160-block player check range, player-count-scaled per-viewer scan budgets, correct hidden-state cleanup on disable/world change/quit, non-occluding transparent-block visibility handling, and online-player-scaled work budgets.
7. **Tests:** deterministic LagWindow and ServerStallGuard tests for cadence, freeze catch-up, ping spikes, server stalls, minute caps, time rollback, and negative monotonic clock origins.

## QA evidence reviewed
The supplied server log and QA bundle show a legitimate `duel_sword` bot banned while the server recorded a maximum server gap around 6.4 seconds; the analyzer correctly calls it `INCONCLUSIVE_SERVER_LAG`. The real owner was banned by KeepSprintA; this update gates it to charged hits and removes auto-punishment. The supplied `inventory_swap`, `world_scaffold`, `combat_reach`, `aim_snap`, `aim_aura`, and `autoclick` profiles are marked as cheat profiles, so their bans are not assumed to be false positives. Several non-banned profiles have lag-related inconclusive results; no-ban alone is not proof of detection quality.

## Validation status
- Canonical root identified; stale nested duplicate excluded.
- Update 124 compared against canonical source and was not already merged.
- `LagWindow` and `ServerStallGuard` compiled and smoke-tested separately with Java 21.
- YAML syntax and overlay paths are checked by the packaging step where available.
- Full Gradle build is **not verified**: wrapper needs Gradle 9.8.2, but `services.gradle.org` was not resolvable in this environment. CI uses the configured JDK 25 toolchain. No successful full build or live Paper test is claimed.
- No claim of superiority over Polar is made without controlled same-hardware, same-ping, same-client comparative testing.

## Required live validation
1. Build with repository GitHub Actions / JDK 25 and verify the resulting JAR loads on Paper 1.21.11 / Java 21.
2. Test Anti-ESP with stone, glass, leaves, slabs, chunk reloads, world changes, and quit; ensure visible containers are not left masked.
3. Test server stalls separately from client-only lag; verify bounded credits and Shield recovery window.
4. Run legit combat, inventory, scaffold, and mobile/touch profiles before enabling additional punishment lines.
5. Keep KeepSprint alert-only until vanilla and known-cheat clients produce repeatable separated traces.

See `UPDATE-125-NOTES.md` for the exact overlay list and test status.
