# C-Flare Update 42 — False-positive guardrails and LAN pack defaults

## Changes

- `Simulation` remains active for prediction evidence and setback handling, but its standalone automatic tempban was removed. A single simulation family can be affected by client physics differences, server lag, and unusual movement abilities; it should not independently issue a ban without corroboration.
- `Hitboxes` remains visible to staff and in logs/webhooks, but no longer independently tempbans. A hitbox geometry anomaly is not, by itself, proof of KillAura.
- `AimConsistency` remains in the timing/automation telemetry group, but that mixed heuristic group no longer independently tempbans. This avoids punishing legitimate input patterns based on a single heuristic.
- `AimAssistLock` and `TriggerBot` remain non-punitive / shadow telemetry. No automatic bans were enabled for either detector.
- Added embedded resource-pack defaults to every bundled language config and bumped the main config schema from v11 to v12. Defaults enable the pack, require it, use TCP 25580, advertise `192.168.0.104`, enable icons and sounds, and leave `external-url` empty.
- The existing build-time shadow JAR check for `cflare-pack.zip` remains in place.

## Resource-pack network note

`192.168.0.104` is a private LAN address. It works only for clients that can route to the server on the same LAN (or through a private VPN). It is not a public Internet address. The embedded HTTP service binds to `0.0.0.0:25580`; the host firewall must allow TCP 25580 for LAN clients. Public players need a reachable public host or HTTPS `external-url`.

## Verification

- All bundled YAML files parsed successfully with PyYAML.
- `common/src/main/resources/cflare-pack.zip` exists, is 85,477 bytes, passes ZIP integrity testing, contains 55 entries including `assets/minecraft/font/default.json`, and has SHA-1 `1259c37f97bf69d3b1a8aafa5b8e6797ca6cd583`.
- The existing `bukkit:shadowJar` task contains a post-build assertion that the ZIP is present at the JAR root and non-empty; the workflows also inspect the JAR entry.
- Gradle compilation was not completed in this environment: the wrapper attempted to download Gradle 9.8.2 and DNS/network access to `services.gradle.org` failed. The available runtime is Java 21. No live Paper/Folia/PacketEvents test was performed.

## Remaining validation

AimAssist and TriggerBot detector thresholds still require controlled replay datasets across Java, Bedrock/Geyser, Pojav/Zalith, high-ping, and different input devices before any enforcement should be enabled. The full Folia GUI, replay, Nexus, and end-to-end 1.21.11 packet compatibility audits are not claimed complete by this update.
