# C-Flare Update 41 — Nexus In-Game GUI + Replay Vault Hardening

Update 41 is integrated into the full repository (not a changed-files overlay). It builds on the source tree supplied as `C-Flare-main (2).zip`, which already contains Update 39 and the embedded Maroon Royal resource pack.

## In-game control center

- Added `/cflare menu [home|players|shield|replays|pack]` (`cflare.menu`).
- Paper/Bukkit opens a custom 54-slot inventory menu with the existing C-Flare resource-pack glyphs in its title and section labels.
- Sections: overview/navigation, online player directory, read-only Shield report shortcuts, Replay Vault, and embedded resource-pack/HTTP status.
- Buttons route to existing C-Flare commands and retain each command's own permission check. Replay, Shield, Performance, and Reload actions are checked again at click time.
- The common module uses a small `ControlMenuService` bridge; Bukkit-specific inventory classes stay inside the Bukkit module.
- Folia intentionally uses the clickable chat fallback for now; the inventory menu is not enabled there because this implementation reads Bukkit player snapshots and has not been adapted to region ownership rules.

## Replay Vault and recorder

- Added `/cflare replay` and `/cflare replay list` (`cflare.replay`) plus `/cflare replay info <filename>`.
- Added `ReplayLibrary`, a bounded read-only index of direct-child `.json` files. It rejects traversal, excludes symlinks, caps result counts, and returns metadata only (no arbitrary path access).
- Replay JSON writes now use a temporary file followed by atomic move where supported, with a safe non-atomic fallback.
- Added `pingAtBan`, a frame schema label, and action legend to replay JSON while preserving `cflare-replay-v1`, existing frame/hit/flag arrays, and capture timing.
- Entity snapshots are sorted by entity ID for stable, deterministic replay output.
- Replay output folder resolution now rejects lexical paths outside the C-Flare data directory, and write-time real-path validation rejects a replay directory that resolves outside it.

## Resource pack

- Confirmed `common/src/main/resources/cflare-pack.zip` is present in the full project (85,477 bytes, 55 entries).
- The GUI reuses existing `WORDMARK`, `THREATSHIELD`, `REPLAY`, and owner glyphs; no duplicate pack was created.
- Added read-only EmbeddedPackServer status accessors for the GUI (resource presence, HTTP server state, configured port).

## Preserved

- Update 39 ThreatShield null/blank guards and retry behavior.
- Update 39 TriggerBot cadence correction.
- AimAssist and TriggerBot thresholds and Shadow-only behavior; no new punishment was added.
- Existing replay capture fields and ban-triggered snapshot workflow.

## Verification performed

- `zipfile.testzip()` passed for the supplied full project archive before edits.
- Java compiler parser parsed 694 Java source files across common/Bukkit/Fabric with zero syntax diagnostics after edits.
- `ReplayLibrary.java` compiled with `javac -Xlint:all`.
- ReplayLibrary regression harness passed: JSON-only filtering, newest-first metadata, limit clamping, path traversal rejection, and symlink exclusion (where symlink creation is supported).
- Embedded resource-pack ZIP was inspected: 55 entries, including `assets/minecraft/font/default.json`, C-Flare glyph textures, and alert/ban sound assets.

## Not verified

- Full Gradle compile/build: attempted `bash gradlew :common:compileJava :bukkit:compileJava --no-daemon`; Gradle wrapper could not download Gradle 9.8.2 because this environment has no DNS/network access to `services.gradle.org`.
- Real Paper 1.21.11 runtime, inventory click events, command registration/permissions, Folia behavior, and live ban replay generation.
- Web Nexus SaaS/backend, multi-tenant accounts, remote command transport, TLS deployment, and replay playback viewer are not implemented by this update. `NEXUS-ARCHITECTURE.md` remains a design specification, not a deployed service.
