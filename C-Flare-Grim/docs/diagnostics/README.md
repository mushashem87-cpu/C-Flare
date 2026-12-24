# C-Flare synthetic diagnostics

Run `/cflare test run` with permission `cflare.test` (or from console). The command writes/overwrites `plugins/C-Flare/diagnostics/latest.log` and mirrors the results to the server log.

The harness is deliberately offline and non-punitive. It validates the embedded resource pack, required detector classes, AimAssist smooth-vs-jitter math fixtures, TriggerBot cooldown-lock fixtures, and the AimAssist shadow punishment policy. It does **not** create a fake network client, inject live PacketEvents, or prove detection quality against a running Minecraft client. Live packet behaviour still requires a private test server and recorded sessions.

Never enable automatic AimAssist/TriggerBot punishments based only on this synthetic report.
