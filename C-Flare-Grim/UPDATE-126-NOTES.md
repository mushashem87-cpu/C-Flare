# UPDATE 126 — Shield taxonomy coverage

**Base:** canonical C-Flare source with Update 125 FULL applied.  
**Target:** Paper 1.21.11 / Java 21 runtime.  
**Format:** flat-root overlay ZIP; apply at repository root `C-Flare-main/C-Flare-Grim/`.

## Why this update exists

A static audit of the source tree found 195 `@CheckData` names. Before this update, 84 names were returned as `UNKNOWN` by `CheckTaxonomy`. One of those names, `CombatMute`, is intentionally not a detection source: it cancels attacks after ThreatShield has already made a decision. The remaining 83 flag-producing checks therefore lacked an explicit evidence-family mapping.

Since `ThreatShield`, `ConfidenceEngine`, and `BehavioralMitigator` all use `CheckTaxonomy`, these omissions weakened their ability to describe and corroborate evidence consistently.

## Changes

- Added `WORLD_INTERACTION` for scaffold, placement, and breaking checks.
- Added `PACKET_ORDER` for `PacketOrder*`, `TransactionOrder`, `Post`, and `MultiActions*`.
- Added `VEHICLE` for `Vehicle*` checks.
- Mapped previously unclassified crash/protocol validation checks to `EXPLOIT` without making them hard evidence.
- Mapped Elytra, Phase, NoSlow, Baritone, Sprint, and ChatC to `MOVEMENT`.
- Mapped AntiExplosion, FastStab, and MultiInteract checks to `COMBAT_BEHAVIOR`.
- Kept `SPAM` and `UNKNOWN` non-corroborating.
- Added a regression test covering all 194 current flag-producing check names and targeted family-boundary cases.
- Corrected the human-readable label for `NoSwingBreak` so it is not presented as a combat NoSwing check.

## Explicitly unchanged

- No check weight changes.
- No Shield threshold or minimum-family setting changes.
- No punishment ladder changes.
- No change to which checks count as hard evidence.
- No Rust/C++ native library or new server dependency.

## Files in overlay

- `common/src/main/java/ac/grim/grimac/manager/shield/CheckTaxonomy.java`
- `common/src/test/java/ac/grim/grimac/manager/shield/CheckTaxonomyTest.java`
- `IDEA.md`
- `UPDATE-126-NOTES.md`

## Validation

- `javac --release 17` compiled the updated `CheckTaxonomy.java` successfully on Java 21.
- A standalone audit enumerated all 195 `@CheckData` names and passed: 194 signal-bearing checks map explicitly; `CombatMute` is the one intentional non-flagging exception.
- The standalone audit also checked the new packet-order, vehicle, world-interaction, spam/unknown, and hard-evidence boundaries.
- Full Gradle build and JUnit execution are **not verified**. The Gradle wrapper distribution could not previously be downloaded in this environment.
- No live Paper test or real-player validation was performed.

Do not infer lower false-positive rates or superior cheat detection from taxonomy coverage alone. Validate the resulting Shield behavior with controlled legitimate-client and known-cheat traces before changing punishment policy.
