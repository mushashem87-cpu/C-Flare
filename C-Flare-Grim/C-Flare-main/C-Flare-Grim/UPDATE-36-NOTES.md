# C-Flare Update 36 — Canonical Shield Families + Isolated Cadence

## Changes
- `ThreatShield.familyOf()` now delegates to `CheckTaxonomy.classify()`; the previous legacy family map was removed.
- `UNKNOWN` checks do not enter Shield corroboration or count toward the minimum independent-family gate. `SPAM` remains isolated.
- Hard-evidence classification delegates to `CheckTaxonomy.isHardEvidence()`.
- BehavioralMitigator now counts distinct canonical families for its advisory mitigation tiers; multiple checks from one family no longer masquerade as independent corroboration.
- Cadence intervals are tracked per check, not across a mixed stream of unrelated checks. A regular sequence from one detector cannot be created by interleaving unrelated detector flags.
- SPAM and UNKNOWN events no longer pollute BehavioralMitigator's sampled ping telemetry.
- `BehavioralMitigator.reset()` now clears ping baseline/variation as well as buffers and lag/cadence state.
- ThreatShield version/log labels advanced to v18.

## Verification performed
- `javac -Xlint:all` compiled `CheckTaxonomy`, `BehavioralMitigator`, `ConfidenceEngine`, and `ThreatShield` against minimal hand-written Grim/PacketEvents-facing API stubs. This verifies Java syntax and the referenced stubbed method signatures only; it is not a real Grim/PacketEvents dependency build.
- Executed a Java regression harness covering canonical family classification, SPAM/UNKNOWN isolation, distinct-family advisory corroboration, per-check cadence isolation, and ConfidenceEngine baseline scoring. All assertions passed.
- The three pure-Java shield classes also compiled independently with `javac -Xlint:all`.

## Not verified
- Full Gradle build against the actual GrimAC and PacketEvents dependencies.
- Live Paper 1.21.11 integration.
- Real-player false-positive rates, especially touch/mobile, Pojav/Zalith/FCL, Bedrock/Geyser, low-FPS, and high-ping clients.
- No live punishment thresholds were increased or changed; BehavioralMitigator remains advisory only.

This is a changed-files-only source overlay intended to be applied on top of `C-Flare-update-35-PRO.zip`, not a standalone plugin JAR.
