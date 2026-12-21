# Update 29 (punishments only)

- Removed the duplicate `TriggerBot` group; `TriggerBotGuard` is the only one.
- `AimAssistGuard` now contains only `AimAssistLock`.
- `Combat` (alert/log/webhook only) no longer excludes `AimAssistTracker`, `AimSnap`, `AimSnappy`, `AimSnappyPitch`. They no longer send `[proxy]` alerts.
- Shadow mode: both Guard tempbans are commented out. To enforce, uncomment the line under each `# SHADOW MODE:` comment.

## Before applying

- Built from the v26 `en.yml`, which differs from the task description: `AimAssistGuard` had 5 checks (not 10), and `Combat` had no `AimSmooth/Linear/Repeat/Entropy/Jitter` exclusions (`Aim` already covers them). If you have a newer `en.yml`, merge instead of overwriting.
- An existing server keeps its on-disk `punishments.yml`; make the same edits there.
- `TriggerBot` also matches `TriggerBotA`: one ban path now, but both count toward the same 4 violations.
- Noticed, not changed: `Misc`'s `Sprint` and `Place` also match `KeepSprint` and `FastPlace`.
- The 5 Java files are not in this zip (see `C-Flare-AimTrigger-update.zip`).

## Not tested

YAML parse only. No build or in-game run; Java check names, substring matching and the ThreatShield feed were not verified.
