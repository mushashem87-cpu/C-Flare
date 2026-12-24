# C-Flare Update 43 — Eager Pack HTTP Server, Client Status Diagnostics & Portable Defaults

Builds directly on `C-Flare-update-87.zip` (Update 42).

## Changes

1. **Client Resource-Pack Status Telemetry (`PacketResourcePackStatus.java` + `EmbeddedPackServer.java`)**
   - Added `PacketResourcePackStatus` (registered in `PacketManager.java`, priority `MONITOR`) listening to `PacketType.Play.Client.RESOURCE_PACK_STATUS` via `WrapperPlayClientResourcePackStatus`.
   - Logs every client-reported status (`ACCEPTED`, `DOWNLOADED`, `SUCCESSFULLY_LOADED`, `DECLINED`, `FAILED_DOWNLOAD`, `INVALID_URL`, `FAILED_RELOAD`, `DISCARDED`) — warnings for failures/declines, info for normal progress.
   - Added `EmbeddedPackServer.recordClientStatus(...)` and `lastStatusSummary()`, included automatically inside `EmbeddedPackServer.diagnosticSummary()` and `/cflare menu pack`.

2. **Eager HTTP Server Startup (`EmbeddedPackServer.startEagerlyIfEnabled()`)**
   - Invoked from `PacketManager.start()` so the embedded HTTP server loads/hashes `cflare-pack.zip` and binds TCP `0.0.0.0:<port>` at server startup instead of waiting for the first player packet.
   - Still safely retries on player join if startup failed temporarily (e.g., port busy during reload).

3. **Portable Default Configs (`common/src/main/resources/config/*.yml`)**
   - Reverted hardcoded `public-host: "192.168.0.104"` back to `public-host: ""` across all 13 bundled language configs so auto-detection works on any LAN/server.
   - Servers that need a specific LAN or public host should set `resource-pack.public-host` (or HTTPS `resource-pack.external-url`) in their live `plugins/C-Flare/config.yml`.

4. **CI Shadow JAR Verification Fix (`.github/workflows/*.yml`)**
   - Replaced `ls .../*.jar | head -n 1` with `find ... -name '*.jar' ! -name '*-plain.jar' ! -name '*-sources.jar' ! -name '*-javadoc.jar' | head -n 1` across all three workflow files so verification always inspects the built shadow JAR.

5. **`GrimTest.java` Polish**
   - Added `resource-pack-diagnostics-callable` check calling `EmbeddedPackServer.diagnosticSummary()`.
   - Writes the `REPORT:` line into `diagnostics/latest.log` before closing the file instead of appending it only after writing.

6. **Control Menu Copy (`BukkitControlMenu.java`)**
   - Updated the pack status lore to reflect automatic startup at boot.

## Preserved

- Rule #6 (`Check.onReload`): no check fields touched.
- Shadow Mode on `AimAssist` / `TriggerBot` and Update 42 false-positive guardrails in `punishments/en.yml`.
- `common/src/main/resources/cflare-pack.zip` (85,477 bytes, 55 entries, SHA-1 `1259c37f97bf69d3b1a8aafa5b8e6797ca6cd583`).
- `ReplayLibrary`, `ControlMenu`, and `NEXUS-ARCHITECTURE.md` unchanged (still ready for further live hardening/backend integration).

## Verification Performed

- All 13 updated `config/*.yml` files verified valid YAML with PyYAML.
- `cflare-pack.zip` verified present and intact inside the archive.
- `zipfile.testzip()` verified on output archive `C-Flare-update-88-COMPLETE.zip`.

## Not Verified (Requires Gradle + Live Server)

- Full Gradle build (`:common:compileJava :bukkit:compileJava :bukkit:shadowJar`) could not run in this offline sandbox (`javac`/Gradle download unavailable).
- Live Paper 1.21.11 / Folia runtime, PacketEvents `WrapperPlayClientResourcePackStatus` callbacks, inventory click UX, and real-player anti-cheat replays require testing on a live server.
