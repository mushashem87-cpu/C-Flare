# C-Flare Update 39 — Complete audited overlay

Built from the supplied `C-Flare-update-38-COMPLETE.zip`; all existing source files and `common/...` paths are retained. This is a complete source overlay ZIP, not a standalone server JAR.

## Changes

### ThreatShield safety boundary
- `onFlag(null)` is ignored safely.
- Null or blank check names are ignored before taxonomy, weights, mute logic, or score maps are touched.
- `isShadow(null)` and blank names now return `false` safely.
- Existing shadow checks remain forensic-only in `ThreatShield`: they update diagnostic reports but do not add live Shield score, mute combat, or escalate to bans.

### Resource-pack reliability and diagnostics
- `sendIfEnabled` now returns whether delivery was actually queued (or pack delivery is disabled); a session is not marked as sent before URL resolution succeeds.
- `ReplayRecorder` only marks `packSent` after a successful queue and retries failed attempts at most once per 60 seconds, rather than on every movement packet.
- If sending the packet throws, the session is removed from the sent set and a later scheduled attempt can retry.
- Missing `cflare-pack.zip` diagnostics now name the exact source location: `common/src/main/resources/cflare-pack.zip`, explain that it must be packaged at the JAR root, and mention `resource-pack.external-url` as an alternative.
- Bind/start failures report the configured port, common causes, firewall guidance, alternate-port option, external URL option, and the 60-second retry.
- Successful startup logs the LAN URL and reminds operators that the HTTP port must be reachable separately from the Minecraft game port.

### TriggerBot cadence continuity
- Sub-70 ms intervals now clear the cadence sample window and slightly decay its buffer. This prevents older eligible intervals from being combined with later slower intervals across skipped faster attacks. It does not expand detection to faster attack rates.

### Detection policy retained
- `AimAssistLock` and `TriggerBot` thresholds and detection logic were not changed.
- Both remain shadow-only in `shield.shadow-checks` (default `AimAssist`, `TriggerBot`). The `AimAssistGuard` and `TriggerBotGuard` punishment groups in `punishments/en.yml` retain alert/log/webhook/proxy visibility while their tempban commands remain commented out.
- No new ban or kick action was added.

## LAN delivery notes
For a server reachable at `192.168.0.104:25565`, the Minecraft connection endpoint and pack HTTP endpoint are distinct:

- Minecraft server: `192.168.0.104:25565` (existing game port).
- Embedded pack: `http://192.168.0.104:25580/cflare-pack.zip` (HTTP TCP port from `resource-pack.port`).

Example `config.yml` values:

```yaml
resource-pack:
  enabled: true
  required: true
  port: 25580
  public-host: "192.168.0.104"
  external-url: ""
```

This example only works after the pack file exists in the built JAR and clients can reach TCP 25580. For internet players, configure a publicly reachable host / DNS name and forward the HTTP port, or host the pack on HTTPS and set `resource-pack.external-url`. A private `192.168.x.x` address is LAN-only.

**Important verified gap:** neither supplied ZIP contains `common/src/main/resources/cflare-pack.zip`. The source overlay cannot recreate the binary pack from its Java references or documentation. Update 39 improves the diagnostics and retry behavior, but actual embedded pack delivery remains unavailable until the original binary is restored to the project resources before building.

## Verification actually run
- `zipfile.testzip()` on Update 38 input: passed.
- `javac -Xlint:all` on dependency-free `CheckTaxonomy`, `BehavioralMitigator`, `ConfidenceEngine`, `StatMath`, `AimLockMath`, `AimCorrMath`, `AimQuantMath`, `SnapBackMath`, `CombatMath`, `HoneypotLayout`, and `PingWindow`: passed with exit code 0.
- Full `javac -Xlint:all` attempt across the overlay, including `CloudCommandService.java` and `GrimShield.java`, was made with both supplied source trees. It did not compile because the supplied ZIPs do not include the platform API and external Cloud / Adventure / annotations dependencies (for example `ac.grim.grimac.platform.api.*`, `org.incendo.cloud.*`, and `net.kyori.adventure.*`). This is an environment/dependency limitation, not a successful full compile.
- Source audit confirmed `CloudCommandService` adds `GrimShield` while Slim v26 does not; its method shape follows the existing `BuildableCommand` registration pattern. Runtime command execution remains unverified.
- Rule #6 scan: `HoneypotBot` has `onReload`, but its initialized history arrays are not config-loaded and are not read from `onReload`; `AimAssistLock` and `TriggerBot` have no `onReload` or config-loaded instance fields.
- Synthetic cadence Monte Carlo (30,000 independent 10-interval windows per case) was used only to understand the existing TriggerBot cadence gate. A single window passed at ~99.9% for Gaussian 5 ms jitter around 100 ms, ~42.3% for 10 ms jitter, ~5.4% for 15 ms jitter, and ~0.7% for 20 ms jitter. Around 600 ms, pass rates were ~99.95%, ~58.9%, and ~19.1% at 8/15/20 ms jitter. These are synthetic one-window gate rates, not real-player false-positive rates; production logic also requires a second qualifying window, no misses, and/or independent entry-lock evidence.
- TriggerBot continuity regression model: a run of nine eligible 100 ms intervals, a 40 ms interval, then later 100 ms intervals must not carry the earlier nine samples across the fast interval; the patched logic clears that window.
- No AimAssistLock/TriggerBot numeric thresholds were altered based on this model. Timing-only heuristics have unavoidable blind spots against varied timing and movement; retain Shadow Mode until real-client telemetry supports a change.

## Not tested
- Full Gradle build against the real GrimAC + PacketEvents + platform dependency graph.
- Live Paper 1.21.11 server execution, `/cflare shield` in-game, or permission behavior.
- Real player false-positive/false-negative rates for mobile/touch launchers, Pojav/Zalith/FCL, Bedrock/Geyser, or high ping.
- Actual resource-pack download, because the binary pack is absent from both supplied ZIPs.
- LAN / WAN firewall, NAT, DNS, or public hosting reachability.
