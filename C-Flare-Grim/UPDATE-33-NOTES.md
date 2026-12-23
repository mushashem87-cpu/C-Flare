# C-Flare Update 33 — ConfidenceEngine + ThreatShield v16

## Included changes
- Preserves all files from `C-Flare-update-32-MERGED.zip` unchanged except `ThreatShield.java` and `IDEA.md`.
- Adds **`common/src/main/java/ac/grim/grimac/manager/shield/ConfidenceEngine.java`** (pure Java, zero external dependencies):
  - **Independent cheat families:** `AIM`, `TRIGGER`, `REACH_HITBOX`, `COMBAT_BEHAVIOR`, `MOVEMENT`, `PACKET_TIMING`, `EXPLOIT`, plus isolated `SPAM` (never corroborates combat bans).
  - **Ping + jitter fairness dampening:** smooth `networkTrustFactor(pingMs, jitterMs)` in `[0.35, 1.00]` protecting high-ping and mobile/touch players while hard-evidence detectors stay at `1.00`.
  - **Lazy exponential decay:** 90 s half-life, no background threads, no timer drift.
  - **Cross-family correlation multiplier:** `1.00x` (1 family), `1.25x` (2 families), `1.45x` (3+ independent families).
  - **Normalized 0–100 score + Tier:** `CLEAN` (<25), `WATCH` (25–49), `SUSPICIOUS` (50–74), `HIGH` (75–89), `CONFIRMED` (90–100).
  - **Explainable forensic reports:** `compactTag(nowMs)` appended to Shield escalation logs + `formatReport(playerName, nowMs)` stored in a bounded 512-entry `ConcurrentHashMap` shadow registry (oldest evicted automatically).
- Upgrades **`ThreatShield.java`** from v15 to **v16**:
  - Instantiates `private final ConfidenceEngine confidence = new ConfidenceEngine();` safely under Rule #6 (not config-loaded, never read in `onReload`).
  - Feeds pre-dampened `baseWeight` into `confidence.recordFlag(...)` using `safePing()` so `ConfidenceEngine` never double-dampens.
  - Saves forensic snapshot, appends `confTag` to skipped-duplicate and escalation logs, and resets `confidence` on escalation.

## Verification performed
- Static delimiter/syntax balance check passed on `ConfidenceEngine.java` and `ThreatShield.java`.
- Python simulation replicating `ConfidenceEngine` math verified 5 scenarios:
  1. Single stray heuristic flag (low ping) -> stays `CLEAN`.
  2. Repeated timing flags on high-ping/jittery connection (`320ms ± 95ms`) -> dampened properly.
  3. Multi-family cheater (`AimAssistLock` + `TriggerBot` + `Reach`) -> `x1.45` boost pushes to `HIGH`/`CONFIRMED`.
  4. Hard-evidence flags (`Honeypot` + `AimInvalid`) at high ping -> bypass dampening (`>= 88%`).
  5. 3-minute exponential decay -> score drops smoothly.
- ZIP integrity verified with `zipfile.testzip()`.

## Not verified
- `javac` compilation / full Gradle build (no JDK compiler installed in sandbox; only `/usr/bin/java` is present).
- Live Paper 1.21.11 server integration or real-player testing.
- False-positive rates on real PC, touch, Bedrock/Geyser, or high-latency clients.

This is a consolidated source overlay (`common/...`), not a standalone plugin JAR.
