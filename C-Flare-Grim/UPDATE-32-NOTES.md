# C-Flare Update 32 — Consolidated Update 31 + AimSnap Alignment Fix

## Included changes
- Preserves all 32 files from `C-Flare-update-31-FINAL.zip`, including its Update 31 code, configuration, resource-pack, sound, combat, and documentation changes.
- Merges the independently prepared `AimSnap.java` fix from the previous C-Flare update work.

## AimSnap correction
- Replaces the stale absolute `attackSampleIdx` with `pendingAttackAge`, the number of rotation samples appended after the last pre-attack sample.
- Maps the attack marker into the current rolling snapshot with `attackIndex = n - 1 - pendingAttackAge`.
- Rejects an index that has fallen outside the retained snapshot rather than clamping it to an unrelated sample.
- Clears pending age and ring/rotation/snap state during reset to prevent stale state from crossing exemption/reset transitions.

## Verification
- Pure-math regression harness passed:
  - wrapped ring attack alignment
  - short ring attack alignment
  - attack after return rejected
  - no exact return rejected
- `AimSnap.java` compiled with `javac -Xlint:all` against hand-written API stubs.
- ZIP integrity checked after packaging.

## Not verified
- Full Gradle build against the actual Grim and PacketEvents dependencies.
- Live Paper 1.21.11 integration or real-player testing.
- False-positive rates on real PC, touch, Bedrock/Geyser, or high-latency clients.
- Resource-pack delivery and forced-download behavior on different hosting/network configurations.

This is a consolidated source overlay, not a standalone plugin JAR or a complete project checkout.
