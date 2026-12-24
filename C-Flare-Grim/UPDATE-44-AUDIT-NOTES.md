# C-Flare Update 44 — Resource-pack telemetry and lifecycle hardening

## Audited from Update 43

- Confirmed the PacketEvents dependency is `2.15.2+fd38b82-SNAPSHOT`.
- Confirmed `PacketManager.start()` runs after `GrimExternalAPI.load()` and `GrimExternalAPI.start()` in `InitManager`; the config manager is loaded before eager resource-pack startup.
- Confirmed the play-phase status wrapper exposes `getResult()` and `getPackId()` in PacketEvents 2.15.x Javadocs. The server sends this pack using the play-phase `WrapperPlayServerResourcePackSend`, so listening to the play-phase status packet is the matching path for this send operation.
- The configuration-phase status wrapper is a separate packet family; it is not used to report the play-phase request sent by this code.

## Changes

- Client status is now correlated to C-Flare's stable pack UUID; statuses for other plugins' packs are ignored.
- Status snapshots are immutable and thread-safe, retained per player with a bounded map, and removed on disconnect.
- Packet decoding errors are contained and logged rather than escaping the packet listener.
- Embedded HTTP server executor is retained and shut down with the plugin; listener state and retry timestamp are reset.
- Successful config reloads re-evaluate the embedded server: disabling the pack or switching to `external-url` stops the local listener; changing the HTTP port rebinds it. A failed bind on one port does not delay an immediate retry after the configured port changes.
- Disconnect cleanup now invokes resource-pack session/status cleanup.
- CI now requires exactly one deployable JAR after excluding plain/source/javadoc artifacts; it fails clearly on zero or multiple candidates and verifies the pack entry.

## Startup ordering

`InitManager` loads `GrimExternalAPI` before starting any `StartableInitable`. During start, `GrimExternalAPI.start()` is called before `PacketManager.start()`. `GrimExternalAPI.load()` calls `reload(configManagerFile)`, which loads the config into `GrimAPI`'s config manager. Therefore eager pack startup is not reading an uninitialized config in the current initialization sequence.

## Not claimed

- No full Gradle build was possible in this environment: wrapper download of Gradle 9.8.2 failed because `services.gradle.org` could not be resolved; local Java is 21.
- No live Paper 1.21.11 or Folia server/client test was performed.
- No end-to-end proof of external network reachability, router/firewall configuration, client pack acceptance, or GUI behavior is claimed.
- The broader Nexus, Replay Vault, Folia GUI and anti-cheat detector audit remains incomplete and is not represented as completed by this focused patch.
