# UPDATE 125 FULL — includes Update 124
**Base:** `C-Flare-main (6).zip`  
**Merged input:** `C-Flare-update-124-FULL.zip`  
**Canonical root:** `C-Flare-main/C-Flare-Grim/`  
**Format:** flat-root overlay ZIP; apply at repository root.

## Update 124 status
Update 124 was **not already merged**. Nine existing source/resource files differed from the canonical tree; `LagWindow.java` and `ServerStallGuard.java` were new. Both are included, because the JVM heartbeat and Bukkit tick heartbeat detect different stall types.

## Files in overlay
- `bukkit/src/main/java/ac/grim/grimac/platform/bukkit/esp/CFlareAntiEsp.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/combat/KeepSprintA.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/prediction/OffsetHandler.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/velocity/KnockbackHandler.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/timer/Timer.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/timer/TimerLimit.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/timer/LagWindow.java` (new)
- `common/src/main/java/ac/grim/grimac/manager/shield/ThreatShield.java`
- `common/src/main/java/ac/grim/grimac/manager/shield/ServerStallGuard.java` (new)
- `common/src/main/resources/config/en.yml`
- `common/src/main/resources/punishments/en.yml`
- `common/src/test/java/ac/grim/grimac/checks/impl/timer/LagWindowTest.java` (new)
- `common/src/test/java/ac/grim/grimac/manager/shield/ServerStallGuardTest.java` (new)
- `IDEA.md` (updated)

## Additional corrections
- Combined the existing JVM heartbeat with the complementary Bukkit tick-thread heartbeat; one catches process pauses, the other catches main-thread stalls.
- Shield heuristic score is suppressed for eight seconds after a measured process or tick-thread stall; evidence remains visible to staff.
- KeepSprint excluded from Shield scoring and auto-punishment.
- Default heuristic escalation now requires three independent families.
- Anti-ESP scan budgets are per viewer and scale down with online player count; hidden tile state is restored/cleared on disable, world change, and quit.
- Chunk-load handling does not mask containers already visible by ray trace.
- Transparent blocks are treated as visible by the first hit test, avoiding unsafe multi-block ray stepping.
- LagWindow and ServerStallGuard use monotonic time and have regression tests.

## Test status
- Full Gradle build: **NOT RUN / NOT VERIFIED**. Gradle 9.8.2 download failed because `services.gradle.org` could not be resolved.
- CI should build with the repository's configured JDK 25 toolchain.
- Live Anti-ESP, lag, and real-client tests remain required.
- No superiority claim against Polar or other anti-cheats without controlled comparative testing.
