# C-Flare Update 34 — ConfidenceEngine audit & hardening

## Included
- Fixes invalid Java newline character literals in `ConfidenceEngine.formatReport()`.
- Rejects blank check names and non-finite base weights.
- Bounds per-player check evidence to 128 distinct names, evicting the weakest evidence and its matching hard-evidence marker.
- Caps evidence accumulated from a single hard-check name so repeated reports from one detector cannot alone inflate the diagnostic score indefinitely. Two distinct hard-check names still receive the existing hard-evidence floor.
- Adds `Family.UNKNOWN`; unclassified check names no longer get grouped into `PACKET_TIMING` and cannot create false cross-family corroboration.
- Makes static shadow-report insertion and eviction atomic across concurrent callers while retaining the 512-report cap.
- Records forensic evidence only after the live Shield computes a positive accepted contribution, preventing flags rejected by the live per-check cap from inflating the diagnostic report.
- Uses smoothed ping for trust calculation and reports latest + average ping. Labels the secondary metric as sampled ping variation, not true packet jitter, because samples are only observed when flags arrive.
- Clarifies `ThreatShield` documentation: `ConfidenceEngine` is forensic/diagnostic only and does not independently authorize bans. Existing Shield score and family gates remain authoritative.

## Audit findings / design critique
- Update 33 had a compile-blocking malformed newline literal in `ConfidenceEngine.formatReport()`.
- `ThreatShield` already has its own score decay, per-check caps, family corroboration, join grace, ping dampening, and launcher dampening. The new engine is a parallel diagnostic score, not a replacement decision engine. This is intentionally retained for this patch to avoid silently changing live punishment behavior.
- `ConfidenceEngine`'s sampled ping variation is not a network-layer jitter measurement. It must not be treated as proof of lag or cheating.
- Family mappings in `ConfidenceEngine` and `ThreatShield.familyOf()` are not identical. Confidence families are diagnostic only; do not use them as the live ban gate until a single shared taxonomy is designed and tested.
- `getShadowReport(UUID)` exists, but no staff command is wired to it. A command was not added because no verified command-registration/permission API was available in the overlay; inventing one would be unsafe.
- Mobile/touch and Bedrock/Geyser fairness cannot be proven from brand strings alone. Existing launcher dampening is heuristic and requires real-client validation.

## Verification performed
- `javac -Xlint:all` compiled `ConfidenceEngine.java` successfully using the available Java compiler.
- Standalone regression harness passed: family classification, spam/unknown isolation, network trust bounds, single-hard-check cap, two distinct hard-check floor, multi-family scoring, exponential decay, report formatting, and shadow-report get/remove.
- Compared extracted Update 33 against Update 32: all 33 files from Update 32 are retained; only `IDEA.md` and `ThreatShield.java` are modified among those files, with `ConfidenceEngine.java` and this notes file added.
- ZIP integrity checked after packaging.

## Not verified
- Full Gradle build against the real Grim and PacketEvents dependencies.
- Live Paper 1.21.11 server integration.
- Command integration for staff forensic inspection.
- Real PC, touch/mobile, Pojav/Zalith/FCL, Bedrock/Geyser, high-ping, or cheat-client false-positive/false-negative rates.
- ConfidenceEngine is not connected to the punishment decision and must not be described as a validated ban-confidence model.

This is a source overlay, not a standalone plugin JAR.
