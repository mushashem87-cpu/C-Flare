# C-Flare Update 35 — CheckTaxonomy + BehavioralMitigator + ThreatShield v17

## Why this update exists
Directly addresses the Update 34 audit critique and adds three proven architectural pillars inspired by top anti-cheats (Grim, Vulcan, Polar) cleanly as pure-Java, zero-dependency modules inside `ac.grim.grimac.manager.shield`:

1. **`CheckTaxonomy.java` (Unified Taxonomy — Grim-style architectural hygiene)**
   - Eliminates the duplicate family mapping between `ThreatShield` and `ConfidenceEngine`.
   - Defines canonical `Family` enum (`AIM`, `TRIGGER`, `REACH_HITBOX`, `COMBAT_BEHAVIOR`, `MOVEMENT`, `PACKET_TIMING`, `EXPLOIT`, `SPAM`, `UNKNOWN`).
   - Isolates `SPAM` and `UNKNOWN` via `isCorroborating(Family)` so unclassified or flood checks cannot trigger false cross-family corroboration.
   - Centralizes `isHardEvidence(String)` and `friendlyLabel(String)`.

2. **`BehavioralMitigator.java` (Vulcan + Polar + Grim concepts, diagnostic/advisory only)**
   - **Vulcan-style fractional buffer & decay:** smooth per-check buffer (`MAX_TRACKED_BUFFERS = 128`, 45 s half-life, weakest-entry eviction) ignores single stray spikes while catching sustained anomalies.
   - **Polar-style graduated mitigation profile:** emits advisory `MitigationLevel` (`NONE`, `OBSERVE`, `SHADOW_RECORD`, `SOFT_MITIGATE`, `HARD_MITIGATE`) with `advisoryDamageScale()` rather than blunt instant bans.
   - **Grim-style lag-burst freeze & cadence CV profiling:** pauses non-hard buffer growth during the 6 s Blink/Timer lag-burst window and measures inter-flag interval coefficient of variation (`std / mean`) over a bounded 16-sample ring buffer to flag robotic/metronomic bursts (`CV < 0.25`, `n >= 6`).
   - Does **not** cancel combat packets or trigger bans directly.

3. **`ConfidenceEngine.java` (cleanup)**
   - Delegates `classifyFamily(String)` to `CheckTaxonomy.classify(String)`.
   - Uses `HashMap` inside `static synchronized` methods for `SHADOW_REPORTS` instead of redundant `ConcurrentHashMap`.
   - Preserves all Update 34 hardening fixes (`isBlank()`, `Double.isFinite()`, `MAX_TRACKED_CHECKS = 128`, `SINGLE_CHECK_CAP`, `sampleVar`, valid `'\n'` char literals).

4. **`ThreatShield.java` (v16 -> v17)**
   - Instantiates `BehavioralMitigator` safely under Rule #6 (never read inside `onReload`).
   - Marks lag bursts on `isLagBurstFlag(name)`, feeds accepted flags into `mitigator.recordFlag(...)`, appends `mit=...` to the shadow report & logs, and resets on escalation.
   - Delegates `labelForCheck(name)` to `CheckTaxonomy.friendlyLabel(name)`.
   - Live punishment thresholds and family gates remain unchanged.

## Verification performed
- Strict Java lexer check (balanced `{}`, `()`, `[]`, zero raw newlines inside `'...'` or `"..."` literals, zero unclosed comments) passed on:
  - `CheckTaxonomy.java`
  - `BehavioralMitigator.java`
  - `ConfidenceEngine.java`
  - `ThreatShield.java`
- Python simulation verified:
  - Robotic burst (`500, 505, 498, 502, 499, 501` ms) -> `CV = 0.004` (`isRoboticCadence = True`).
  - Human/lag burst (`220, 810, 430, 1150, 310, 690` ms) -> `CV = 0.541` (`isRoboticCadence = False`).
  - Fractional buffer + lag-burst freeze blocks non-hard increments while allowing hard evidence.
- Preserved all 36 files from `C-Flare-update-34-AUDITED.zip` (0 missing).
- ZIP integrity verified with `zipfile.testzip()`.

## Not verified
- `javac` compilation / full Gradle build against Grim and PacketEvents (no JDK compiler in sandbox; only `/usr/bin/java` is installed).
- Live Paper 1.21.11 server integration or real-player false-positive rates.
- Wiring `BehavioralMitigator`'s advisory damage scale to live combat cancellation (intentionally deferred until live testing validates thresholds).

This is a source overlay (`common/...`), not a standalone plugin JAR.
