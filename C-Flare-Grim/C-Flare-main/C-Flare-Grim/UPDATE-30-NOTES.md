# C-Flare Update 30 (FINAL) — Notes

Base: `C-Flare-main` (update 26) + `u27` + `u28` + `AimTrigger v2` + `u29` + `u30` engine wiring.

## Included Wired Files (Update 30)
1. `common/src/main/java/ac/grim/grimac/manager/ban/BanManager.java` — `StrikeLedger` ban dedupe + 14-day strike decay (all u26 Replay/Discord/PackSounds hooks preserved).
2. `common/src/main/java/ac/grim/grimac/manager/shield/ThreatShield.java` — v15 with `BanManager.INSTANCE.hasRecentBan(...)` double-ban guard (all v14 AimTrigger weights/labels preserved).
3. `common/src/main/java/ac/grim/grimac/checks/impl/cflare/PingSpoof.java` — `PingWindow` 60s rolling max transaction ping baseline.
4. `common/src/main/java/ac/grim/grimac/checks/impl/movement/BlinkA.java` — `CombatMath.StallTracker` selective hold check.
5. `common/src/main/java/ac/grim/grimac/checks/impl/combat/Backtrack.java` — `CombatMath.StallTracker` attack-in-gap / selective attack-in-burst check.
6. `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerBotA.java` — `CombatMath.CooldownLock` client-tick lock check (`n = 24`, alert-only).
7. `common/src/main/java/ac/grim/grimac/checks/impl/combat/HoneypotBot.java` — `HoneypotLayout` randomised layout + ping-scaled history (`HIST = 20`).
8. `common/src/main/java/ac/grim/grimac/checks/impl/aim/AimLinear.java` — `AimCorrMath` yaw/pitch coupling check (`n = 24`, alert-only).
9. `common/src/main/java/ac/grim/grimac/checks/impl/aim/AimSnap.java` — `SnapBackExact` exact return check added to `CLIENT_TICK_END` logic.

## Already Included from u27–u29 & AimTrigger v2
- `AimTargetView.java`, `AimAssistLock.java` (v2), `AimAssistTracker.java` (v2), `TriggerBot.java` (v2)
- `AimUseItem.java` (`wind_charge` fix), `AimSilent.java`, `SnapBackMath.java`
- All 9 pure math engines (`StatMath`, `AimCorrMath`, `AimLockMath`, `AimQuantMath`, `SnapBackExact`, `CombatMath`, `HoneypotLayout`, `PingWindow`, `StrikeLedger`)
- `common/src/main/resources/punishments/en.yml` (shadow mode enabled for `AimAssistGuard` and `TriggerBotGuard`; duplicate `TriggerBot:` group removed)
- `IDEA.md` (merged u26 + u27–u29 + u30 notes)

## Important Notes
- If `punishments/en.yml` already exists in your server's `plugins/C-Flare/punishments/` folder, delete or replace it so the updated config loads.
- Both `AimAssistGuard` and `TriggerBotGuard` tempban commands stay commented behind `# SHADOW MODE:` so you can verify alerts on real mobile/launcher/Bedrock players first.
- NOT tested: full Gradle compilation (`javac` unavailable in this environment), live Paper 1.21.11 server, real cheat/touch clients.
