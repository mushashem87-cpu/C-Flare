# UPDATE 128 — CheckManager registration audit

**Base:** canonical source from `C-Flare-main (6).zip`, with the complete consolidated Update 125/126/127 overlay applied.
**Target:** Paper 1.21.11 / Java 21 runtime.
**Format:** flat-root overlay ZIP; extract at `C-Flare-main/C-Flare-Grim/`.

## Findings and correction

A full scan of the `CheckManager` immutable class-to-instance builder found `AimGCD` registered twice. The duplicate entry was removed. The post-change source scan reports 213 registration entries and 213 unique registered classes, with no duplicate keys.

This is a registration correctness fix. It does not add a new detector, increase check sensitivity, change Shield thresholds, or alter punishment policy.

## Source audit

- Re-applied the complete Update 125 + Update 126 + Update 127 overlay to the canonical project tree before auditing.
- Enumerated all `@CheckData` declarations: 195 unique names.
- Re-evaluated taxonomy coverage: 194 names classify into explicit evidence families; `CombatMute` is the sole intentional `UNKNOWN` because it is a response/muting component and does not emit detection flags.
- Confirmed the consolidated Anti-ESP, KeepSprint, Timer/LagWindow, ServerStallGuard, ThreatShield, taxonomy, config, punishment, and regression-test files are present.
- Parsed `config/en.yml` and `punishments/en.yml` successfully.
- Compiled `CheckTaxonomy.java` with `javac --release 17` on Java 21 and ran targeted smoke assertions for world-interaction, packet-order, vehicle, spam, unknown, and hard-evidence boundaries.
- Compiled and ran standalone LagWindow and ServerStallGuard smoke tests, including bounded catch-up credits and stall quarantine with regular heartbeats.

## Validation limits

- Full Gradle compilation was attempted with the repository wrapper. It could not download Gradle 9.8.2 because this environment could not resolve `services.gradle.org` (`UnknownHostException`). No Gradle build is claimed.
- No live Paper 1.21.11 integration test, real-player trace replay, known-cheat client benchmark, or false-positive session was performed.
- No controlled comparison against Polar or another commercial anti-cheat was performed. Do not claim superiority from static source coverage or smoke tests.

## Files added/changed in this overlay

- `common/src/main/java/ac/grim/grimac/manager/CheckManager.java` — remove duplicate `AimGCD` registration.
- `IDEA.md` — Update 128 progress, bug status, future work, and changelog.
- `UPDATE-128-NOTES.md` — this audit record.

The ZIP retains the complete Update 125/126/127 source overlay so it can be applied as one consolidated update.
