# UPDATE 127 — Consolidated build fix and Anti-ESP ray audit

**Base:** canonical source from `C-Flare-main (6).zip`, with the complete Update 125 FULL and Update 126 FULL overlays merged. The ZIP contains all source files from both updates plus the corrections below.
**Target:** Paper 1.21.11 / Java 21 runtime. The project's GitHub Actions build uses JDK 25 and compiles Java sources with the repository's configured release target.
**Format:** one flat-root overlay ZIP; apply at repository root `C-Flare-main/C-Flare-Grim/`.

## 1. GitHub Actions failure diagnosis

The screenshots show `:bukkit:compileJava` failed at `CFlareAntiEsp.java:495` with `bad operand types for binary operator '+'`: the expression attempted `UUID + char` before string concatenation. The Fabric Loom `Cannot remap ...` messages shown earlier are emitted during project configuration and are not the fatal compiler diagnostic in the supplied log. The fatal diagnostic is the Bukkit Java source error.

**Correction:** the tile cache now uses a typed `ChunkCacheKey(UUID worldId, int chunkX, int chunkZ)` record as its map key. This removes the invalid expression and avoids string-key allocation. The record is supported by the project's Java 17 source release and Java 21/25 toolchains.

## 2. Anti-ESP / Freecam logic audit

The previous player/mob and interaction ray checks returned on the first non-occluding hit. A transparent/collision block could therefore cause the check to stop looking for an opaque wall farther along the same ray. That could reveal a target behind a later wall or allow an interaction through a transparent obstacle followed by an opaque wall.

**Correction:** player, mob, container, and Freecam checks now share `hasClearSightline`:

- opaque blocks terminate the ray as blocked;
- non-occluding collision blocks are stepped through and the next segment is checked;
- container and interaction rays recognize their intended destination block;
- entity rays stop just before the sampled entity point;
- no ray can traverse more than 24 non-occluding blocks, and each block-exit walk is capped at 40 increments. Reaching the traversal cap fails closed (hidden/blocked), avoiding unbounded work on the server tick thread.

This changes visual/interaction gating only; it does not create new ban evidence or alter punishment thresholds.

## 3. KeepSprint false-positive guard

The prior zero-initialized `lastSwingNanos` could make the first attack after player/check creation appear to have a very old preceding swing on JVMs with a positive `nanoTime()` origin. KeepSprint now requires an observed previous animation packet before it evaluates the 1.1-second charge gate. Teleport updates clear the pending movement sample and local buffer so pre-teleport velocity is not carried into a new position. KeepSprint remains alert/log-only and is excluded from Shield punishment escalation.

## 4. Consolidated files

The overlay includes the full Update 125 + Update 126 contents:

- Anti-ESP and Freecam implementation;
- lag-window and server-stall guards;
- Timer, TimerLimit, prediction-offset, knockback, and KeepSprint safeguards;
- ThreatShield and the expanded CheckTaxonomy;
- English config and punishment resources;
- LagWindow, ServerStallGuard, and CheckTaxonomy regression tests;
- IDEA.md and historical Update 125/126 notes.

Update 127 replaces `CFlareAntiEsp.java`, hardens `KeepSprintA.java`, and refreshes `IDEA.md`.

## 5. Validation status

**Verified in this environment:**

- ZIP entries are flat-root and contain no duplicated `C-Flare-main/` or `C-Flare-Grim/` prefix.
- The ZIP contains the complete merged file set from Updates 125 and 126 plus this correction.
- A source audit found 195 `@CheckData` names: 194 current flag-producing checks are covered by CheckTaxonomy; `CombatMute` intentionally does not emit detection flags.
- The standalone CheckTaxonomy Java audit, LagWindow boundary smoke tests, and ServerStallGuard timing smoke tests are re-run for this package.
- YAML syntax is checked for both English configuration files.
- Source-level assertions confirm the old UUID/char expression, the old first-transparent-block early returns, and the unguarded zero-origin KeepSprint startup condition are absent.
- Java parser accepts all modified production Java files at source level 17; this is a syntax-only check, not a dependency-aware compilation.

**Not claimed:**

- A fresh Gradle `:bukkit:shadowJar` build after Update 127 is not verified here. The local wrapper cannot download Gradle 9.8.2 in this environment, so this package is not described as compiled or CI-green.
- No live Paper 1.21.11 server test, player-track event test, client visibility test, or real-player anti-cheat benchmark was performed.
- This update does not prove C-Flare is stronger than MLSAC or Polar. Controlled same-version and same-condition testing is still required.

## 6. Apply

Back up the repository, stop the build/deployment process, extract this ZIP into `C-Flare-main/C-Flare-Grim/`, and run the existing GitHub Actions workflow. Do not deploy a JAR until the workflow reaches the artifact verification step and confirms that the generated JAR contains `cflare-pack.zip`.
