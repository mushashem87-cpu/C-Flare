# C-Flare — IDEA / Update 128

**Target:** Paper 1.21.11, Java 21 runtime.  
**Source base:** `C-Flare-main (6).zip`, canonical root `C-Flare-main/C-Flare-Grim/`.  
**Consolidated base:** Updates 125 and 126 are both included in this single overlay; Update 127 corrects the GitHub Actions compilation failure and hardens Anti-ESP line-of-sight checks.  
**Delivery:** flat-root overlay ZIP, apply at repository root.

## Objective

Improve the reliability of C-Flare's evidence aggregation without increasing ban sensitivity blindly. The update closes gaps in the central check-family taxonomy used by ThreatShield, ConfidenceEngine, and BehavioralMitigator.

## Update 126 changes

1. **Expanded canonical families:** added `WORLD_INTERACTION`, `PACKET_ORDER`, and `VEHICLE`.
2. **World interaction coverage:** placement, scaffold, and block-breaking checks now share one family. Several checks observing the same world interaction therefore cannot masquerade as separate corroborating families.
3. **Packet-order coverage:** `PacketOrder*`, `TransactionOrder`, `Post`, and `MultiActions*` share one family.
4. **Vehicle coverage:** `Vehicle*` checks are recognized independently from ordinary player movement. `VehicleTimer` is intentionally treated as vehicle evidence.
5. **Previously unmapped signal checks:** crash/protocol checks, invalid interactions, sprint/elytra/no-slow/phase/baritone movement checks, and combat interaction checks now have explicit families.
6. **Fail-closed unknown handling:** `UNKNOWN` remains non-corroborating. `SPAM` remains excluded from cheat-family corroboration.
7. **Hard-evidence boundary unchanged:** the new `EXPLOIT` classification does not make every exploit/protocol check hard evidence. Only the existing explicit `isHardEvidence` list retains that status.
8. **Regression coverage:** tests enumerate all current flag-producing `@CheckData` names and verify each maps to a family. `CombatMute` is the only intentionally unclassified `@CheckData` entry because it drops attacks but never emits detection flags.


## Update 127 changes

1. **Build failure fixed:** replaced the invalid `UUID + ':'` chunk-cache key expression with a typed `ChunkCacheKey(UUID, chunkX, chunkZ)` record. This removes the compiler error shown by the GitHub Actions log and avoids building/allocating a string key for every cache lookup.
2. **Unified bounded ray traversal:** player, mob, tile/container, and Freecam visibility checks now share one ray walker. Non-occluding collision blocks are traversed and the ray continues to check blocks behind them, instead of treating the first transparent block as a clear line.
3. **Bounded work:** each ray can traverse at most 24 non-occluding blocks, with a bounded exit-step loop. If this cap is reached, the result is conservative (the entity remains hidden or the interaction is blocked) rather than allowing unbounded server-thread work.
4. **Consistent target handling:** tile and interaction rays explicitly recognize the destination block; player and mob rays stop just before the entity sample point.
5. **KeepSprint safety:** the check requires an observed previous swing before applying the charge-time gate and resets transient movement evidence on teleport.
6. **Consolidated delivery:** one flat-root ZIP now carries the full Update 125 + Update 126 source overlay and these Update 127 corrections.

## Language strategy

- **Java remains the production core.** Paper/Bukkit lifecycle, Grim state, packet events, prediction, checks, and punishments already live on the JVM. Keeping the hot path in Java avoids native deployment and ABI failure modes.
- **Kotlin is optional, not a performance upgrade.** It runs on the same JVM and is useful only if the team prefers its syntax for new modules.
- **Rust is the preferred future native option only after profiling.** A narrow, deterministic math/feature-processing module could be evaluated if profiling proves a CPU hotspot. It must not call Bukkit/Paper APIs, must have a Java fallback, and must ship binaries for every supported OS/architecture before activation.
- **C/C++ is not recommended as a default layer.** Use it only when an existing native library or measured requirement justifies the additional memory-safety and packaging burden.
- **Python belongs in offline analysis/training tooling**, not the per-packet decision path.
- Java 21's Foreign Function & Memory API is still a preview API. This update therefore adds no native dependency and does not require `--enable-preview` or a JVM launch-flag change.

## Safety and punishment policy

- No check weights, global Shield threshold, family minimum, punishment ladder, or hard-evidence rules were raised in this update.
- Multiple checks from one underlying action stream are intentionally grouped together.
- An unmapped future check remains `UNKNOWN` and cannot create cross-family corroboration until it is explicitly reviewed and classified.
- A taxonomy mapping is not proof that a detector is accurate. New family coverage must still be tested against legitimate vanilla, modded, Bedrock/Geyser, and mobile clients before enabling aggressive punishment behavior.

## Validation status

- Static scan found 195 `@CheckData` names in the current source tree. 194 flag-producing names now map to a canonical family; `CombatMute` is intentionally `UNKNOWN` because it never records detection flags.
- `CheckTaxonomy.java` compiled with `javac --release 17` on Java 21.
- A standalone Java audit passed across all 195 discovered names and the key corroboration/hard-evidence invariants.
- JUnit regression tests were added to the source tree. Full Gradle/JUnit execution is **not verified** in this environment because the repository wrapper requires Gradle 9.8.2 and the distribution could not previously be fetched.
- No full project build, Paper server integration test, or real-client anti-cheat benchmark is claimed.
- No superiority claim against MLSAC, Polar, or another product is made without controlled same-version, same-hardware, same-network tests.

See `UPDATE-127-NOTES.md` for the consolidated overlay contents, the CI failure diagnosis, and validation details. `UPDATE-125-NOTES.md` and `UPDATE-126-NOTES.md` are retained as historical change records.


## Update 128 — full-source audit follow-up

### PROGRESS
- Re-opened the canonical source tree and merged the complete Update 125/126/127 overlay before auditing.
- Audited the complete `CheckManager` registration builder and found a duplicate `AimGCD` registration. Removed the duplicate so each processor/check class is registered once.
- Re-ran the `@CheckData` taxonomy inventory against the merged source: 195 unique check names; 194 classify into explicit evidence families; `CombatMute` remains the sole intentional `UNKNOWN` because it is a response/muting component rather than a flag producer.
- Confirmed the update-127 Anti-ESP, KeepSprint, lag-window, stall-guard, and taxonomy files are present in the merged tree.

### BUGS
- The duplicate `AimGCD` registration was a source-level registration defect and is corrected in Update 128.
- Full Gradle compilation was attempted but remains unverified: the wrapper could not resolve `services.gradle.org` while downloading Gradle 9.8.2.
- YAML parsing passed for the English config and punishment files; standalone taxonomy, LagWindow, and ServerStallGuard smoke tests passed. No Paper 1.21.11 live-server test, real cheat-client replay, false-positive session, or Polar comparison has been performed. Do not represent these as passed.

### FUTURE IDEAS
- Add an automated registration uniqueness test for every `CheckManager` builder entry.
- Add deterministic replay suites for Reach/Hitboxes, Aim, Velocity/Knockback, Timer, movement prediction, packet ordering, and world interaction.
- Add legitimate-client baselines for vanilla, Fabric, Lunar/Feather-style clients, Geyser/Bedrock, and mobile launchers before enabling any new automatic punishment.
- Profile packet hot paths and Anti-ESP per-viewer budgets under synthetic player/chunk load; optimize only measured bottlenecks.
- Add controlled same-hardware/same-version comparisons against Polar and other protections using identical trace corpora.

### CHANGELOG
- 128: Removed duplicate `AimGCD` registration in `CheckManager`; refreshed full-source audit status and validation limitations.
