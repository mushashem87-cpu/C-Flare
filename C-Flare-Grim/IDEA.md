# UPDATE 120 — تشخيص كل البوتات + Bot Lab v3 (2026-12-25)

> قاعدة صاحب المشروع: كل تحديث لازم يرافقه ملف IDEA محدّث. وتنحل المشاكل بدفعة وحدة مو وحدة وحدة.

## الأدلة (latest.8643log + qa-report.json، تشغيل 16 بوت سوة على هاتف Android)
- السيرفر تجمّد (Watchdog 10-15 ثانية بالتشغيل السابق)، وping وصل 1277-11970ms، و keepalive timeout لأغلب البوتات وللاعب الحقيقي. فالنتائج غير صالحة.
- كل بوتات duel انقطعت بـ timeout ومع ذلك التقرير القديم كتب PASS (خطأ بالمختبر).
- legit_lowping انحظر بـ Honeypot (المختبر كان يضرب أي كيان لاعب، وغالباً ضرب الـ honeypot المخفي - يحتاج تأكيد).
- فلاگات على بوتات شرعية: Simulation, TimerLimit, Hitboxes, AimAssistTracker, SilentSwap.
- اللاعب الحقيقي ksoskskms وصل TimerLimit VL 365 أثناء التعليق.
- Shield حظر بوتات وping مالها آلاف المللي ثانية.
- spam_chat انطرد "Kicked for spamming" بسبب تكدّس الرسائل وقت التعليق (استنتاج).
- السيرفر يشغّل 2.3.75-0eba108 و تغييرات Update 119 غير موجودة بالـ main المرفوع (DEFAULT_SHADOW بعده AimAssist و TriggerBot فقط).

## انحل بالمختبر (v3.0) - مجرّب بس بـ mineflayer وهمي، مو على سيرفر حقيقي
- بروفايل واحد كل مرة مع هدف/خصم خاص، warmup 12s.
- يضرب هدفه فقط (ماعدا aim_aura)، والضربة بعد إرسال الدوران.
- شيل الحفر العشوائي من الشرعي، إصلاح تبديل الأدوات بـ mace و crystal.
- أسماء جديدة كل تشغيل. spam_chat كل 3.5s.
- قراءة latest.log للفلاگات والحظر، وحكم INCONCLUSIVE_SERVER_LAG.

## باقي للـ Update 120 بالبلگن (ما انكتب كوده بعد)
1. دمج Update 119 بالشجرة C-Flare-main/C-Flare-Grim.
2. انتبه: ملفات plugins/C-Flare الموجودة بالسيرفر ما تتحدث تلقائياً (تأكد من punishments/en.yml).
3. حارس تعليق السيرفر: إذا tick طوّل، لا حظر تلقائي من Shield ولا تراكم TimerLimit لفترة قصيرة.
4. التحقق من Simulation/Hitboxes على البوتات الشرعية بعد تشغيل نظيف بـ v3.
5. NullPointerException (netty IoRegistration) بالسطر 1275 من اللوگ: يحتاج فحص.

---

# C-FLARE — MASTER AI HANDOFF / PROJECT MEMORY
**Last updated:** 2026-12-25  
**Purpose:** This file is the authoritative handoff for the next AI assistant, future maintainers, and future C-Flare-related work. Read this section first, then continue into the historical progress log below. Never assume an earlier chat is available.

## 0. Mandatory handoff rules (do not skip)
1. **Read this file before changing code.** Update it in every delivered patch with what changed, why, what was tested, what failed, and the next exact steps.
2. Reply to the owner in **Arabic (Iraqi-friendly)** unless asked otherwise. Keep Java class names, file paths, commands, and API identifiers in English.
3. Never claim a build, test, or live-server verification succeeded unless the command was actually run and its result was inspected. Separate `implemented`, `static-checked`, `compiled`, `integration-tested`, and `real-player-validated`.
4. Patch ZIPs must be **flat-root overlays**: include only changed/new files at their real project-relative paths (`common/...`, `bukkit/...`, `IDEA.md`, update notes). Never wrap them in `C-Flare-main/`, `C-Flare-Grim/`, or another folder.
5. Before editing an uploaded archive, identify the canonical source root and compare duplicate trees. This archive contains a stale nested duplicate; do not patch it.
6. Do not rewrite broad detection thresholds to silence a test without identifying the source of the packet/event. Prefer evidence collection and a reversible shadow/alert-only hold.
7. Do not drop existing code or update notes while merging. Preserve unrelated user changes. Check exact ZIP contents after creation.
8. Existing code contracts and prohibited patterns are recorded in section 5. Re-check them before writing Java.
9. Do not guess the current version/update number. The uploaded archive's `IDEA.md` history ends at update 41, while conversation notes refer to a later u118 state and the source contains ThreatShield v18. Resolve version labels from actual source/notes before naming a new release.
10. Every handoff must state the exact source archive used, exact files changed, test commands/results, and remaining uncertainty.

## 1. Project identity and platform
- Project: **C-Flare**, a custom GrimAC-derived anti-cheat fork.
- Owner branding in project context: **CloudFlareiq**.
- Source lineage/version visible in the latest server log: `C-Flare 2.3.75-0eba108`.
- Target server observed in QA: Paper `1.21.11-133`, Minecraft `1.21.11`.
- Runtime observed: Java 21 on Android/Termux ARM64 (aarch64).
- PacketEvents observed in runtime: `2.15.2+fd38b82-SNAPSHOT`.
- Test server also loaded `CFlareTestBot 1.0.0`.
- Gradle multi-module project. Main implementation is in `common/`; Bukkit/Paper integrations are in `bukkit/`. Read `settings.gradle.kts`, module build files, and this file before selecting build tasks.
- The project supports multiple server platforms; common checks must not import Bukkit-only APIs.

## 2. Canonical source tree — critical archive finding
The uploaded archive `C-Flare-main (5).zip` contains nested copies:
- **Canonical outer project root:** `C-Flare-main/C-Flare-Grim/`
- **Stale embedded duplicate:** `C-Flare-main/C-Flare-Grim/C-Flare-main/C-Flare-Grim/`

The outer root contains the more complete/newer source. The duplicate has 1,086 files; 1,068 shared files match, but 18 shared files differ. Verified differences include:
- `common/.../manager/CheckManager.java`: outer registers `AimFactor`, `AimRounding`, `AimQuantization`, `AimAssistZeroLag`, and `AimConsistency`; nested copy is older.
- `common/.../manager/shield/ThreatShield.java`: outer includes explicit non-punitive handling for `Simulation` and `TimerLimit`, plus LiveTrustRegistry updates; nested copy lacks those changes.
- `common/src/main/resources/config/en.yml`: outer includes ban animation, resource-pack changes, Anti-ESP/Anti-Freecam/Anti-XRay, and debug hologram configuration.
- `common/src/main/resources/punishments/en.yml`: outer excludes `TimerLimit` from the Timer group and has a dedicated setback-only/alert-only TimerLimit group.
- `bukkit/.../BukkitControlMenu.java`: outer is substantially newer and includes the pure Bukkit String API/menu grace changes.
**Never patch the nested duplicate.** When building a full working tree, extract only the outer root and skip every path beginning `C-Flare-main/` inside that root.

## 3. Current architecture and existing systems
This is a working anti-cheat fork, not a greenfield project. Preserve the established systems unless a regression is demonstrated.

### Detection/check families
The project contains a broad check catalog across aim, autoclicker, bad packets, baritone, breaking, C-Flare-specific checks, chat, combat, crash, exploit, flight, ground spoof, elytra, mace, vehicle, velocity/knockback, inventory, movement, multi-actions, packet order, prediction, sprint, scaffolding, timer, and related packet/interaction families. Historical project context counted roughly 232 unique check/helper Java files across 24 families; re-count the canonical source before asserting an exact current number.

### ThreatShield / confidence / taxonomy
- Latest source has `ThreatShield v18`.
- `ThreatShield` uses weighted evidence, family corroboration, ping/launcher dampening, join grace, lag-burst dampening, combat mute, and a diagnostic confidence/mitigation layer.
- `CheckTaxonomy` is the canonical family classifier; unknown checks must not corroborate.
- `ConfidenceEngine` is diagnostic/forensic, not an independent ban authority.
- `BehavioralMitigator` is advisory/diagnostic.
- `Simulation` and `TimerLimit` are explicitly intercepted in `ThreatShield.onFlag(...)` and do not add ban score.
- `punishments/en.yml` currently keeps `TimerLimit` separate from `Timer`, with no auto-ban command.
- `AimAssist*` and `TriggerBot*` historically use shadow/forensic mode. Preserve this unless QA and owner explicitly approve enforcement.

### Anti-ESP / Freecam / X-Ray / UI
Project history records:
- `CFlareAntiEsp`: ray-traced opaque-block occlusion, Anti-ESP/Freecam/GhostHand-related protections, TPS/CPU backpressure, and safe recovery.
- `CFlareAntiXrayBootstrap`: Paper native `engine-mode: 2` setup.
- `CFlareDebugHologram` + `LiveTrustRegistry`: staff-only, non-persistent TextDisplay readout.
- `BukkitControlMenu`: Bukkit String API; do not reintroduce Adventure `Component` dependencies into this class.
- Ban animation/resource pack systems include `BukkitBanAnimation`, `BanAnimationService.java`, `MenuGraceRegistry.java`, and bundled `cflare-pack.zip`.
Verify each system in the current canonical tree before changing it; this section records project history, not a substitute for source inspection.

### Replay / resources
- `ReplayRecorder` and replay-related services are part of the existing codebase.
- Embedded pack serving has LAN/public-host/external-URL settings. A LAN URL is not automatically reachable from remote players.
- The log reported the embedded Maroon Royal pack served on port `25580`; this is expected project behavior, not a build error.

## 4. Current QA evidence — 2026-12-25
### Test inputs and scope
- Uploaded server log: `lat83637est.log`.
- Previously supplied QA report: `qa-report.json` (schemaVersion 2; run generated `2026-12-25T18:04:10Z`).
- QA scenario: `legit`, 120 seconds, host `127.0.0.1:25565`.
- Requested profiles: `legit_lowping`, `legit_highping`, `duel_sword`, `duel_sword`.
- Report says all four bots spawned, all four were kicked/banned, zero bot errors, and all four profiles had `expectNoBan=true`.
- The `duel_sword` profiles are mixed into the `legit` scenario. Keep the profile labels distinct in reports; do not describe the run as four pure non-combat legit profiles.
- The harness notes say its high-ping profile changes action cadence but does **not** emulate real 180–260 ms network latency. Its low-ping profile also does not establish real client/network equivalence.

### Server/runtime observations
- Server booted Paper 1.21.11-133 on Java 21.
- C-Flare loaded as `2.3.75-0eba108`; PacketEvents loaded as `2.15.2+fd38b82-SNAPSHOT`.
- `CFlareTestBot 1.0.0` also loaded.
- The server was in `offline-mode` / insecure mode. Do not expose this QA server publicly without securing authentication and RCON.
- RCON listener reported binding to `0.0.0.0:25575`; verify firewall and credentials before any public deployment.
- Spark's async-profiler native library failed to load because of the Android runtime (`dlopen` could not locate symbol `exit`). This is an environment limitation, not evidence of a C-Flare check failure.
- Paper printed that the installed build was six stable releases behind the latest stable release at the time of the log. This is an environment update notice, not an anti-cheat diagnosis.

### Observed flags in `latest.log`
Approximate counts from the supplied log:
- `Simulation`: 110
- `TimerLimit`: 34
- `AimModulo360`: 33
- `AntiKB`: 29
- `Post`: 27
- `Honeypot`: 9
- `GroundSpoof`: 8
- `AimEntropy`: 2
- `Hitboxes`, `AimSnap`, and `BlinkA`: one each.

The report and the server log are not identical summaries:
- The JSON report records three Honeypot Shield bans and one Post ban as each bot's final kick reason.
- The server log contains additional ban-command invocations, including direct `AntiKB`, `Post`, and `Honeypot` punishment actions. Some players receive multiple ban commands/case IDs during one run.
- Example: `CFQ_legitlow_1` receives a Shield Honeypot ban, a direct Post ban, then a second direct Honeypot ban. `CFQ_legithig_2` receives a Shield Honeypot ban, a direct Honeypot ban, and a direct AntiKB ban. `CFQ_duelswor_3` receives Shield Honeypot, direct Honeypot, and direct Post punishments. This duplicate punishment path is a real configuration/authority problem even before deciding whether each flag is a true positive.

### What the evidence suggests — not yet proven against human clients
- **Honeypot:** the log shows attacks against invisible bot IDs with angles such as 58–169 degrees and `bot#...`, sometimes `multi-bot`. This is strong evidence that the test client is sending attacks at fake entities. It does not, by itself, prove whether the bot harness intentionally selects all entities, has an entity-filter bug, or whether the Honeypot entity lifecycle/IDs need correction. Inspect the Bot-Lab source and instrument the exact attack target before concluding this is a real cheat or a detector bug.
- **Post:** repeated flags are `held item change`, `interact entity`, and `entity action` after a flying packet. `Post.java` queues action packets between tick/transaction boundaries and only emits flags when `player.isTickingReliablyFor(3)` is true. Mineflayer's asynchronous action cadence may not model a vanilla player's packet ordering. Do not change upstream packet-order logic until the harness's actual packet sequence is captured.
- **AntiKB:** the log includes repeated small offsets (for example `0.019600`) and larger values. The default `Knockback.threshold` in `config/en.yml` is `0.001`. Mineflayer physics, server velocity delivery, test-world knockback, or the bot's movement response may differ from a real client. Capture velocity packets, transaction boundaries, and subsequent movement before changing the check.
- **AimModulo360:** repeated large-yaw flags are concentrated in the high-ping synthetic profile. Capture raw yaw values/deltas and the harness's rotation-generation code. Do not assume synthetic cadence is representative of real mouse input.
- **AimEntropy:** only two flags were observed; inspect sample windows before changing statistical thresholds.
- `Simulation`/`TimerLimit` produced many flags but are explicitly non-punitive in the current Shield source/config. Preserve that safety boundary.

## 5. QA safety patch in this handoff (provisional, reversible)
The current patch changes only the enforcement path for checks implicated by the synthetic no-ban test:
- `ThreatShield.DEFAULT_SHADOW` now includes `Honeypot`, `Post`, `AntiKB`, and `AimModulo360`, in addition to the existing `AimAssist` and `TriggerBot` prefixes.
- `common/src/main/resources/config/en.yml` documents the same `shield.shadow-checks` list for fresh configs.
- `common/src/main/resources/punishments/en.yml` removes direct tempban commands from `Honeypot`, `Post`, and `Knockback`; their alerts/logs/webhooks/proxy notifications remain.
- Checks still execute. Honeypot still cancels packets targeting its fake entities; AntiKB retains native prediction/setback behavior; Post still records packet-order evidence. The hold only prevents these signals from independently scoring Shield or issuing direct tempbans.
- **Important:** an existing server config that explicitly sets `shield.shadow-checks` overrides the code fallback. Merge the six entries into the live server config if that key is explicitly present.
- This is a **QA quarantine**, not a permanent declaration that these checks are useless or false. Re-enable enforcement only after passing real vanilla clients, low/high latency clients, mobile/touch clients, and the full Bot-Lab matrix with server logs and packet-level evidence.
- Validation performed for this patch: both edited YAML files parsed successfully with PyYAML 6.0.3; static assertions confirmed all six shadow prefixes and no direct ban command in the three affected punishment groups; flat-root ZIP integrity passed. Gradle compile was attempted (`bash gradlew :common:compileJava :bukkit:compileJava --no-daemon`) but could not start because the wrapper could not resolve `services.gradle.org` (`UnknownHostException`). Live-server validation remains NOT RUN.

## 6. QA harness and validation plan
Known Bot-Lab profiles:
`duel_sword`, `duel_mace`, `duel_crystal`, `legit_lowping`, `legit_highping`, `aim_snap`, `aim_smooth`, `aim_aura`, `autoclick`, `combat_reach`, `movement_speed`, `timer_blink`, `world_scaffold`, `freecam_ghost`, `inventory_swap`, `spam_chat`.

The QA harness should produce `qa-report.json`. A kick is not automatically proof that a check correctly detected cheating; correlate the kick reason with server logs and replay. No-kick does not prove the check is absent.

Required test order:
1. Parse report and server log; match every bot name, spawn time, flag, kick, ban case, and final verdict.
2. Run the four no-ban profiles individually (not bundled with duel) and confirm zero punishment commands.
3. Capture the exact target entity ID/type/visibility when Honeypot receives ATTACK or INTERACT_ENTITY.
4. Capture Post packet order with timestamps/transaction IDs and determine whether actions were sent outside normal client ticks.
5. Capture server velocity packet, transaction sandwich, and movement response for AntiKB.
6. Record raw yaw/pitch packets for AimModulo360/AimEntropy.
7. Run all 16 profiles; require no bans on `legit_*`, ordinary `duel_*`, and `spam_chat` unless a separately documented abuse threshold is intentionally reached.
8. Re-test high latency with a real network emulator or a real remote client; cadence jitter alone is not a ping emulator.
9. Test Paper 1.21.11 and, where relevant, Folia/other supported platforms.
10. Only then consider restoring punishment lines or removing shadow prefixes.

## 7. Existing coding/build contracts
- Use `player.checkManager.get(AimCombat.class)`; do not use `getPrePredictionCheck`.
- Inside checks call `flag(String)`, not `flagAndAlert(String)`.
- Do not use `EntityData(17)`.
- Do not call `meta.setItemModel(` directly.
- Do not add Adventure `Component` usage to `BukkitControlMenu`.
- Verify Java char/string literals; never insert raw newlines inside `'...'` or `"..."`.
- Common code must remain platform-neutral.
- Keep `AimAssistZeroLag`, `AimFactor`, `AimRounding`, and `AimQuantization` experimental until QA approval.
- Do not silently change `Simulation`/`TimerLimit` from non-punitive status.
- Do not duplicate check registration or duplicate punishment groups.
- For a Java patch, inspect the actual class, CheckManager registration, CheckData annotation, config defaults, punishment group, and Shield classification/weight path together.

## 8. Build and release protocol
- Use the repository's Gradle wrapper and Java 21.
- Attempt the narrowest relevant compile first, then the intended full target (for example `:common:compileJava`, `:bukkit:compileJava`, or `:bukkit:shadowJar` as appropriate).
- If Gradle fails because it cannot download a distribution/dependency, report the exact network error. Do not label that as a source compile failure.
- Inspect `git diff` when a Git working tree exists; otherwise compare exact before/after files.
- For every patch ZIP:
  - only modified/new files;
  - flat-root paths;
  - list ZIP contents after creation;
  - ensure no duplicate wrapper directories;
  - include `IDEA.md` and a concise `UPDATE-xxx-NOTES.md`;
  - report SHA-256 and size.
- Do not call a patch “tested” merely because YAML parsed or a static script passed.

## 9. Current next steps (priority order)
1. Inspect the Bot-Lab source (must be supplied again if not available) and determine why legitimate profiles target invisible Honeypot entities.
2. Add diagnostic logging or a QA-only capture mode for Honeypot target IDs/entity metadata; avoid logging secrets or flooding production logs.
3. Capture packet-level traces for Post and AntiKB; determine whether these are Mineflayer artifacts or actual vanilla-client regressions.
4. Run the provisional shadow/alert-only patch through the same four profiles; verify no auto-bans and confirm alerts still appear.
5. Run the full 16-profile matrix and review `qa-report.json` plus `latest.log` together.
6. Validate all experimental aim checks against real clients before enabling enforcement.
7. Revisit the punishment model so a check has one clear punishment authority (direct punishment OR Shield escalation), not duplicate bans/case IDs.
8. Update this file and `UPDATE-119-NOTES.md` with actual results; do not increment the release/update label until the owner confirms the numbering convention.

## 10. Files inspected for this handoff
- `common/src/main/java/ac/grim/grimac/manager/CheckManager.java`
- `common/src/main/java/ac/grim/grimac/manager/shield/ThreatShield.java`
- `common/src/main/java/ac/grim/grimac/manager/shield/CheckTaxonomy.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/combat/HoneypotBot.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/combat/HoneypotLayout.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/combat/HoneypotMath.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/misc/Post.java`
- `common/src/main/java/ac/grim/grimac/checks/impl/velocity/KnockbackHandler.java`
- `common/src/main/resources/config/en.yml`
- `common/src/main/resources/punishments/en.yml`
- uploaded `lat83637est.log`
- prior uploaded `qa-report.json` (from the immediately preceding QA exchange)

---

## PROGRESS (update 41 — Paper control GUI + Replay Vault)
- [x] Full repository supplied and inspected; confirmed the embedded `common/src/main/resources/cflare-pack.zip` exists (85 KB) and contains the existing Maroon Royal glyphs and alert/ban sounds.
- [x] Added a Bukkit/Paper inventory control menu behind `cflare.menu`; menu actions route through existing permission-checked C-Flare commands rather than mutating undocumented internals.
- [x] Added a platform-neutral menu service contract so common command code does not import Bukkit classes; Paper installs the GUI provider, other platforms retain a clickable chat fallback.
- [x] Added bounded, read-only Replay Vault listing and metadata lookup; filenames are constrained to direct `.json` children and symlinks are excluded.
- [x] Preserved existing ReplayRecorder capture format and all prior Shield / Shadow Mode thresholds.
- [ ] NOT tested: Gradle build (wrapper distribution unavailable in this environment), live Paper 1.21.11 inventory events, Folia GUI behavior, external web service deployment, and real-player replay fidelity.

## PROGRESS (update 39 — Update 38 audit hardening)
- [x] Audited Update 38 against Slim v26 source contracts; added null/blank check-name guards at the ThreatShield flag boundary and in shadow matching.
- [x] Made resource-pack session marking occur only after a valid URL is resolved; failed packet-send attempts now release the session for retry.
- [x] TriggerBot cadence windows now reset on sub-70 ms attack intervals so skipped fast attacks cannot leave stale samples to be combined with later slower intervals.
- [x] Added actionable missing-resource and HTTP bind diagnostics, plus explicit LAN endpoint/port guidance.
- [x] Preserved AimAssistLock and TriggerBot thresholds and Shadow-only configuration; no detection threshold was changed.
- [x] Pure Java shield/math classes compile with `javac -Xlint:all`; full overlay compile was attempted but blocked by absent platform/Adventure/Cloud dependencies.
- [ ] NOT tested: full Gradle build, live Paper 1.21.11, real mobile/Bedrock/Geyser/Pojav clients, and public/LAN pack reachability.

## PROGRESS (update 38 - audit on top of u36; u37 ZIP was not available) - CODE DONE, NOT live tested
- [x] ThreatShield: AimAssist*/TriggerBot* are forensic only (no score, no mute, no ban) via `shield.shadow-checks`
- [x] ThreatShield: publish shadow report on normal flags, not only on escalation
- [x] AimAssistLock: non-overlapping magnet windows + allow sustained lock to count twice if the target bearing swept 8+ deg
- [x] TriggerBot: CLIENT_TICK_END is a tick boundary for missed-swing counting. u37 loosened thresholds NOT applied; cooldown spread 50 / std 15
- [x] ReplayRecorder: pack send even when replay is off; keep attack frames of standing players; brand/ping/hits fields
- [x] EmbeddedPackServer: 4 HTTP threads, prefer LAN interface over docker/VPN, retry failed start
- [x] /cflare shield <player> (GrimShield + CloudCommandService)
- [x] Stub compile + simulations
### Future ideas
- Tick-based (CLIENT_TICK_END) timing in AimTargetView: packet bursts (<5 ms) currently reset all aim windows.
- /cflare menu GUI: needs the Bukkit module (not in the overlay).

## PROGRESS (update 36 — canonical Shield taxonomy + per-check cadence isolation) — IMPLEMENTED, PURE-JAVA TESTS PENDING
- [x] Reviewed Update 35 PRO and compiled the pure-Java shield classes with `javac -Xlint:all`.
- [x] Removed the remaining duplicate `ThreatShield.familyOf()` mapping; Shield family gates now delegate to `CheckTaxonomy`. UNKNOWN checks do not corroborate, and SPAM remains isolated.
- [x] Changed BehavioralMitigator cadence sampling from a global mixed-check stream to per-check interval rings; mitigation corroboration now counts distinct canonical families, not detector count.
- [x] Reset all BehavioralMitigator ping/cadence/lag state on escalation reset; removed unused ping storage.
- [x] NOT tested: full Gradle/Grim/PacketEvents build, live Paper 1.21.11, and real-client false-positive rates.

## PROGRESS (update 35 — CheckTaxonomy + BehavioralMitigator + ThreatShield v17)
- [x] **NEW `CheckTaxonomy.java`**: single canonical source of truth for cheat families (`AIM`, `TRIGGER`, `REACH_HITBOX`, `COMBAT_BEHAVIOR`, `MOVEMENT`, `PACKET_TIMING`, `EXPLOIT`, `SPAM`, `UNKNOWN`), `isHardEvidence()`, and `friendlyLabel()`. Resolves the Update 34 audit finding where `ConfidenceEngine` and `ThreatShield` diverged.
- [x] **NEW `BehavioralMitigator.java`** (diagnostic/advisory only, zero external deps): combines Vulcan-style fractional per-check buffer/decay (`MAX_TRACKED_BUFFERS = 128`, 45 s half-life), Polar-style graduated mitigation profile (`NONE/OBSERVE/SHADOW_RECORD/SOFT_MITIGATE/HARD_MITIGATE` + `advisoryDamageScale()`), and Grim-style 6 s lag-burst freeze + 16-sample inter-flag cadence CV profiler (`isRoboticCadence()`).
- [x] Updated **`ConfidenceEngine.java`** to delegate family classification to `CheckTaxonomy.classify(...)` and switched `SHADOW_REPORTS` to plain `HashMap` inside `static synchronized` methods (removes redundant `ConcurrentHashMap` locking). Preserves all Update 34 hardening fixes.
- [x] Upgraded **`ThreatShield.java`** from `v16` to **`v17`**: wired `BehavioralMitigator` (Rule #6 safe), lag-burst freeze hook, `mit=...` tag appended to shadow report & escalation logs, and `labelForCheck(...)` delegates to `CheckTaxonomy.friendlyLabel(...)`. Live Shield punishment gates remain unchanged.
- [x] Strict static Java lexer check (no raw newlines in char/string literals, balanced braces/parens/brackets) passed on all 4 shield Java files; Python simulation verified buffer/lag-freeze/cadence-CV math.
- [x] NOT tested: `javac` / full Gradle build (no JDK compiler in sandbox), live Paper 1.21.11 integration, real-player false-positive rates.

## PROGRESS (update 34 — ConfidenceEngine audit & bounded forensic scoring)
- [x] Fixed invalid newline character literals in `ConfidenceEngine.formatReport()` that prevented Java compilation.
- [x] Hardened evidence input: reject blank check names and non-finite weights; bound per-player tracked check names to 128, evicting the weakest entry and its hard-evidence marker.
- [x] Prevented repeated flags from one hard-check name from inflating the diagnostic score without limit (per-check evidence is capped); distinct hard checks remain independently visible.
- [x] Added an `UNKNOWN` family so unclassified/future check names cannot accidentally corroborate each other as packet-timing cheats.
- [x] Made shadow-report insert/eviction atomic across concurrent callers; retained the 512-entry global cap.
- [x] Clarified that the ping-variation estimate is based on ping samples observed when flags arrive, not true packet-level jitter. ConfidenceEngine remains diagnostic only; existing ThreatShield score/family gates still decide escalation.
- [x] Compiled `ConfidenceEngine.java` with `javac -Xlint:all` and ran a standalone regression harness covering classification, spam isolation, unknown isolation, trust bounds, hard-evidence cap, multi-family scoring, decay, report formatting, and shadow report get/remove.
- [x] NOT tested: full Gradle build against real Grim/PacketEvents dependencies, live Paper 1.21.11 integration, staff command wiring, or real-player false-positive rates.

## PROGRESS (update 33 — ConfidenceEngine forensic scoring & ThreatShield v16)
- [x] Added pure-Java, zero-dependency `common/src/main/java/ac/grim/grimac/manager/shield/ConfidenceEngine.java` (exponential 90 s half-life decay, smooth ping + jitter trust dampening `[0.35, 1.00]`, cross-family correlation `1.00x / 1.25x / 1.45x`, 0-100 score + `CLEAN/WATCH/SUSPICIOUS/HIGH/CONFIRMED` tier, `compactTag()`, `formatReport()`, and bounded 512-entry shadow registry).
- [x] Wired `ConfidenceEngine` cleanly into `ThreatShield.java` (v16) with Rule #6 compliance (never read in `onReload`), pre-dampened base weight feed (no double-dampening), forensic snapshot saved on escalation, and `confTag` appended to Shield escalation logs.
- [x] Preserved all 33 source/document files present in `C-Flare-update-32-MERGED.zip` (`AimSnap`, `PackSounds`, `EmbeddedPackServer`, `TriggerBot`, `AimTargetView`, `CombatMath`, `AimAssistLock`, `AimAssistTracker`, `punishments/en.yml` shadow mode).
- [x] Static brace/delimiter check passed on both Java files; Python math simulation verified 5 scenarios (legit low-ping, laggy/mobile dampening, multi-family cheater boost, hard-evidence bypass, and 3-min exponential decay).
- [x] NOT tested: `javac` / full Gradle build (JDK compiler not installed in sandbox), live Paper 1.21.11 integration, real-player false-positive rates.

## PROGRESS (update 32 — consolidated Update 31 + AimSnap ring alignment fix)
- [x] Consolidated every file from `C-Flare-update-31-FINAL.zip` without dropping its AimAssist, TriggerBot, combat, punishment, resource-pack, and sound changes.
- [x] Merged the independently verified `AimSnap` correction: track the attack's age in rotation samples and map it into the current ring snapshot (`n - 1 - pendingAttackAge`) instead of reusing a stale ring index.
- [x] Hardened `AimSnap.reset()` to clear pending attack age, ring count, rotation availability, and snap history so exempt/reset transitions cannot reuse stale state.
- [x] Added `UPDATE-32-NOTES.md` documenting the merge and verification boundaries.
- [x] Pure-math regression harness passed: wrapped ring alignment, short ring alignment, attack after return rejection, and no exact return rejection. `AimSnap.java` compiled with `javac -Xlint:all` against hand-written API stubs.
- [x] NOT tested: full Gradle build against the real Grim/PacketEvents dependencies, live Paper 1.21.11 integration, real clients, resource-pack delivery across hosting providers, or real-player false-positive rates.

## PROGRESS (update 30 — FINAL Complete Engine Wiring on top of u26 + u27–u29)
- [x] Wired ALL ready update 28 math engines cleanly on top of `C-Flare-main` (u26) + `u27–u29` + `AimTrigger v2`:
  - `BanManager.java` (preserved `ReplayRecorder`, `DiscordLinkStore`, `PackSounds` hooks): wired `StrikeLedger` (prevents ban downgrade/duplicate within 20s, adds 14-day strike decay with backward-compatible 3-col `strikes.tsv`, adds `hasRecentBan(UUID)`).
  - `ThreatShield.java` (v15): wired `BanManager.INSTANCE.hasRecentBan(...)` guard before `escalate(...)` so Shield + group bans never double-ban/double-strike.
  - `PingSpoof.java`: wired `PingWindow` (12 × 5s = 60s rolling max tx ping) so old lag spikes after Paper's KeepAlive smoothing never false-flag.
  - `BlinkA.java`: wired `CombatMath.StallTracker` (flags only selective movement holds >= 650 ms where transaction pongs kept arriving).
  - `Backtrack.java`: wired `CombatMath.StallTracker` (flags only gaps > 450 ms with `attackInGap` or selective `attackInBurst`).
  - `TriggerBotA.java`: wired `CombatMath.CooldownLock` (client-tick based, `WINDOW = 24`, no miss swings in between, uses `Attributes.ATTACK_SPEED`, alert-only under `Combat`).
  - `HoneypotBot.java`: wired `HoneypotLayout` (random per-spawn offset/distance/height + ping-scaled lookback `HIST = 20`, Rule #6 safe).
  - `AimLinear.java`: added `AimCorrMath` yaw/pitch Spearman coupling detection (`n=24`, alert-only under `Combat`, respects `AimExempt`).
  - `AimSnap.java`: kept `CLIENT_TICK_END` snap-and-lock from u27 and added `SnapBackExact` exact same-mouse-count return check.
- [x] Preserved ALL `u26` hooks (`ReplayRecorder`, `DiscordLinkStore`, `PackSounds`, `Check.java` rounding), `u27` fixes (`AimUseItem` `wind_charge`, `AimSilent`), `AimTrigger v2` (`AimTargetView`, `AimAssistLock` v2, `AimAssistTracker` v2, `TriggerBot` v2), and `u29` `punishments/en.yml` (shadow mode).
- [x] NOT tested: `javac` / full Gradle build (no JDK in sandbox), live Paper 1.21.11 server, real cheat/touch clients.

## PROGRESS (MERGED — updates 27 + 28 + AimTrigger + 29)
- [x] **Update 27 (Aim & Rotation):** `AimUseItem` (reads flying-packet rotation, 5 deg, `wind_charge` needs 3 mismatches), `AimSilent` (yaw+pitch vector return within 500 ms), `AimSnap` (`CLIENT_TICK_END` stream).
- [x] **Update 28 (9 Pure Math Engines, unhooked & javac-clean):** `StatMath`, `AimCorrMath`, `AimLockMath`, `AimQuantMath`, `SnapBackExact`, `CombatMath` (`CooldownLock`, `ReactionTracker`, `RhythmTracker`, `SwitchTracker`, `StallTracker`, `SlotBurst`), `HoneypotLayout`, `PingWindow`, `StrikeLedger`.
- [x] **AimTrigger Rewrite (supersedes u27 `AimAssistLock`/`AimAssistTracker`):** NEW `AimTargetView` (0/1/2 tick timing hypotheses), `AimAssistLock` v2 (target-relative: snap-clamp / magnet-hold / moving-lock / center-seek, Bedrock skip), `AimAssistTracker` (removed zero-pitch clause, consecutive ticks), `TriggerBot` v2 (`entry-lock <= 60ms`, `outside >= 150ms`, `ready >= 700ms`, Bedrock/end-crystal skip), `ThreatShield` v14 (AimAssistLock weight, ping/launcher dampening, TriggerBot label fix).
- [x] **Update 29 (`punishments/en.yml`):** Removed duplicate `TriggerBot:` group (`TriggerBotGuard` only), `AimAssistGuard` = `AimAssistLock` only, weak `Aim*` heuristics returned to alert-only `Combat`, both Guard tempbans commented behind `# SHADOW MODE:`.
- [x] NOT tested: full Gradle build, live Paper 1.21.11 server, real cheat/touch clients, re-simulation of final AimTrigger amendments.

## PROGRESS (update 26 — Auto-Play Maroon Royal Sounds `cflare:alert` & `cflare:ban`)
- [x] Kept Claude's exact **update 25** files untouched (`PunishmentManager.java`, `PackIcons.java` with 191 unique check icons, and `cflare-pack.zip` Maroon Royal 1.21.11).
- [x] **NEW `PackSounds.java`:** Automatically plays `cflare:alert` (1.2s per-staff cooldown, default vol `0.65`) and `cflare:ban` (default vol `0.85`), configurable under `resource-pack.sounds.*`.
- [x] Hooked `PackSounds.playAlert(sent)` into `AlertManagerImpl.sendAlert(...)` and `PackSounds.playBanAll()` into `BanManager.ban(...)`.
- [x] NOT tested: full Gradle build, live Paper 1.21.11 server, in-game audio playback.

# C-Flare (Grim fork, Minecraft Java 1.21.11) - IDEA.md

Made in IRAQ - CloudFlareiq

## RULES (always)
1. Update IDEA.md (PROGRESS, FUTURE IDEAS, CHANGELOG) BEFORE changing any code.
2. Updates ship as `C-Flare-update-N.zip` = changed files only, root `common/...`. N goes up by 1 every time.
3. GitHub Actions `apply-update-and-build` unpacks the zip and builds the jar.
4. A false flag on a legit player is a bug. Fix thresholds first, ban ladders second.
5. Say plainly what was NOT tested.
6. `Check.onReload` runs INSIDE the Check constructor (before the subclass fields are initialised). Never use an instance field object (null there) or an initialiser on a config-loaded field (it overwrites the value) in onReload. Use static holders or no initialiser.

## PROGRESS (update 25 - Maroon Royal pack v2: one icon per check)
- [x] New `cflare-pack.zip`: unique 13x9 glyph for all 191 `@CheckData` checks (`\uE200`-`\uE2BE`), redrawn badges / wordmark / portrait, new `alert.ogg` / `ban.ogg`. Old codes `\uE100`-`\uE125` keep their meaning.
- [x] `PackIcons.java`: exact check-name map + old family fallback.
- [x] `PunishmentManager`: new alert placeholders `%check_icon%` and `%severity_icon%` (opt-in, add to `alerts-format` in messages.yml; empty when `resource-pack.use-icons: false`).
- [x] Not wired: the plugin still does not play `cflare:alert` / `cflare:ban`.
- [x] NOT tested: full Gradle build, live 1.21.11 client/server. `PackIcons.java` was compiled on its own.

## PROGRESS (update 24 — FINAL MERGED: u21 + u22 + u23, AimAssist & TriggerBot Focus)
- [x] **Single all-in-one update zip** combining everything from updates 21 → 23 cleanly:
  1. **AimAssist protection:** NEW `AimAssistLock` (pull-and-clamp + low-variance magnet tracking), tuned `AimAssistTracker`, `HoneypotBot` v3, `AimAssistGuard` punishment group (`6:0` 1d tempban `AimAssist detected (C-Flare)`), excluded from alert-only `Combat` group.
  2. **TriggerBot protection:** NEW `TriggerBot` (`cooldown-lock` + `rapid-trigger`, skips ping > 200ms), `TriggerBotGuard` punishment group (`4:0` 1d tempban `TriggerBot detected (C-Flare)`), `ThreatShield v13` scoring & labels.
  3. **Discord `/dislink` + Webhook Alerts:** `GrimDislink.java` + `DiscordLinkStore.java` (`/dislink <invite>`, `/dislink webhook <url>`, `/dislink test`, persisted in `plugins/C-Flare/discord.properties`, async flag & ban embeds, live `BanScreen` update).
  4. **Ban Replay System:** `ReplayRecorder.java` (default 60s ring buffer, configurable 15–120s, saves JSON to `plugins/C-Flare/replays/` on every ban, auto-pruning; open with `C-Flare-Replay-Viewer.html`).
  5. **Embedded Maroon Royal Iraq Resource Pack:** `common/src/main/resources/cflare-pack.zip` (MC Java `1.21.9–1.21.11`, **38 unique glyphs** for every check + Owner portrait + Iraq flag badge + custom `alert.ogg`/`ban.ogg`) served automatically via `EmbeddedPackServer.java` and mapped 1-to-1 in `PackIcons.java`.
- [x] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server, real AimAssist/TriggerBot clients.

## PROGRESS (update 23 — 30+ Per-Check Unique Icons + TriggerBot Protection)
- [x] **NEW `TriggerBot` check (`checks/impl/combat/TriggerBot.java`):** Detects robotic cooldown-synced (`420..1250ms`, `std <= 13ms`) and rapid (`70..260ms`, `std <= 9ms`) automatic attacks when the crosshair crosses a target. Skips ping `> 200ms`. Registered in `CheckManager`, `ThreatShield v12`, and `punishments/en.yml` (`TriggerBotGuard` `4:0` 1d tempban).
- [x] **Maroon Royal Iraq Edition Resource Pack (`cflare-pack.zip`):** Expanded to **38 custom glyphs** (`\uE100`–`\uE125`) giving **every check its own distinct icon** (AimAssistLock, AimTracker, AimSilent, AimSnap, AimSmooth, AimInvalid, Honeypot, TriggerBot, KillAura, Reach, Hitboxes, CrystalAura, Mace, AutoClicker, AntiKB, KeepSprint, Criticals, Speed/Fly, GroundSpoof, NoFall, Timer, Blink, PingSpoof, Scaffold, FastBreak, Inv/Chest, Totem/Swap, PacketGuard, Replay, Discord, Iraq Flag, Owner Portrait).
- [x] Updated `PackIcons.java` with 1-to-1 icon mappings for every check.
- [x] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server.

## PROGRESS (update 22 — Embedded Maroon Royal Iraq Resource Pack + Per-Check Icons)
- [x] **Embedded Resource Pack (`common/src/main/resources/cflare-pack.zip`):** Custom **Maroon Royal Iraq Edition** pack (MC Java `1.21.9–1.21.11`, `min_format: [69,0]`, `max_format: [75,0]`) with the owner's framed crown portrait (`pack.png` + `\uE100`), Iraq flag pride badge (`\uE110`), maroon/gold wordmark (`\uE10B`), severity badges (`LOW`/`MED`/`HIGH`/`CRIT`/`BAN`), unique icons for every check category (Aim, Combat, Move, Honeypot, Crystal/Mace, Timer/Blink, Scaffold, Clicker, Replay, Discord), and synthesized `cflare:alert` + `cflare:ban` `.ogg` sounds.
- [x] **Built-in Pack Server (`EmbeddedPackServer.java`):** Zero-dependency JDK `HttpServer` serving `/cflare-pack.zip` with automatic SHA-1 hashing and PacketEvents `WrapperPlayServerResourcePackSend` push on player join. Supports `resource-pack.external-url` override if the host blocks extra ports.
- [x] **Per-Check Glyph Map (`PackIcons.java`) + `BanScreen.java` Integration:** Renders the owner avatar, wordmark, Iraq badge, Replay icon, and Discord icon automatically on ban/kick screens when `resource-pack.use-icons: true`.
- [x] Includes all update 21 changes (`AimAssistLock`, tuned `AimAssistTracker`, `AimAssistGuard`, `/dislink` + webhook alerts, `ReplayRecorder`).
- [x] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server.

## PROGRESS (update 21 — AimAssistLock + Discord Link + Ban Replay System)
- [x] **AimAssist root-cause diagnosis (`late7st.log`):** Player `ksoskskms` hit a zombie (`Reach VL 1`), then `Simulation` jumped VL 5→25 in 4s (`#PFHJ53`, `Speed/Fly (Simulation)`). Zero Aim/Honeypot flags fired because: (1) `HoneypotBot` only spawns bots *behind* the player (`180°/255°/105°`), so camera-nudge AimAssist targeting a real mob in front never hits them; (2) `Combat` punishment group had no ban command for `Aim*` checks (only alert/log/webhook); (3) `AimAssistTracker` thresholds missed randomized/smooth AimAssist.
- [x] **NEW `AimAssistLock` check (`checks/impl/aim/AimAssistLock.java`):** Active-combat pull-and-clamp + low-variance magnet tracking check (skips `AimExempt`), registered in `CheckManager` & `ThreatShield v11`.
- [x] **Tuned `AimAssistTracker` + NEW `AimAssistGuard` punishment group:** `punishments/en.yml` v21 now bans `AimAssist detected (C-Flare)` at VL 6 (`1d`), and `Combat` excludes those checks so they don't stay alert-only.
- [x] **Discord Link on Ban/Kick Screen (`BanScreen.java`):** Added `ban-screen.discord`, `ban-screen.show-discord-on-kick` (default `false`), and `Replay: Saved (#ID)` line when replay recording is enabled.
- [x] **NEW Ban Replay System (`manager/replay/ReplayRecorder.java`):** Per-player ring buffer (default 60s, configurable 15–120s) capturing movement, yaw/pitch, onGround, attacks/swings, nearby targets, and all check flags (`Check.recordFlag` hook). Saves async JSON replays on every `BanManager.ban(...)` to `plugins/C-Flare/replays/<BAN_ID>-<player>-<timestamp>.json` with auto-pruning (`replay.max-files`). Companion offline viewer: `C-Flare-Replay-Viewer.html`.
- [x] **`/dislink` Command + Discord Webhook Alerts (`GrimDislink.java`, `DiscordLinkStore.java`):** In-game `/dislink <inviteUrl>`, `/dislink webhook <webhookUrl>`, `/dislink test`, `/dislink clear`, `/dislink webhook clear` (also `/cflare dislink ...`, perm `cflare.discord`). Persisted in `plugins/C-Flare/discord.properties`. Sends async Discord embed alerts for flags (4s cooldown per player/check) and bans (with Ban ID, Reason, Duration, and Replay filename), and updates `BanScreen` live.
- [x] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox), live Paper 1.21.11 server, real AimAssist client.

### update 21 config additions (optional, defaults shown)
```yaml
ban-screen:
  discord: ""                 # e.g. "https://discord.gg/your-invite" (empty = hidden)
  show-discord-on-kick: false
replay:
  enabled: true
  window-seconds: 60          # 30 or 60 (15..120)
  max-files: 100
  folder: "replays"
```

## PROGRESS (update 20 — MERGED: Claude + ChatGPT + C-Flare fixes)
- [x] **CrystalAura v2 (Claude):** ping-adaptive `id-predict` (`dt < 0.6*refPing - 15`, `refPing >= 40 ms`, 2 events, only rule that cancels), `robotic-response` (`dt - ping` mean < 60 ms, std < 4.5 ms, range < 16 ms over 8 breaks x 2 windows), `multi-crystal` (3 distinct crystals / 60 ms, 2 events).
- [x] **ThreatShield v10 (merged):** 12 s join grace (x0.35 on non-hard heuristics), 6 s lag-burst dampening (x0.6 on timing heuristics after Blink/Timer), never dampens Honeypot / PingSpoof / Backtrack / CrystalAura, exact labels (`Timer`, `Speed / Fly (Simulation)`, `GroundSpoof`, `NoFall`, `Blink / FakeLag`, `ChestStealer`, `AutoArmor`, `Criticals`), `static volatile ConfigManager CONFIG` (strict Rule #6), `Set<String> hardEvidenceChecks` (requires >= 2 distinct hard-evidence checks for Shield hard-evidence-only escalation, preventing duplicate Honeypot double-bans), and `"UnknownCheck"` fallback instead of generic `"Cheating"`.
- [x] **punishments/en.yml v20 (fixed):** kept real auto-bans active (did NOT turn C-Flare into alert-only), split `Simulation`, `Timer`, `GroundSpoof`, `NoFall`, `ChestStealer`, `AutoArmor`, `NoSwing`, `FastPlace`, `Blink` into exact groups, AND **restored `- "TimerLimit"`** inside the new `Timer` group (was accidentally dropped when split from `Simulation`).
- [x] NOT tested: full Gradle build, `javac` compilation (no JDK in sandbox, only JRE 17), live Paper 1.21.11 server, real cheat clients, touch launcher clients.

## PROGRESS (update 19 — Exact Cheat Labels + PingSpoof)
- [x] Build fix: AimInvalid no longer uses `RotationUpdate#getTo()` (does not exist in this Grim version)
- [x] 15 packet guards in `checks/impl/cflare` (flood / burst / invalid packets)
- [x] Includes update 16 fix (`ExemptList` static) so this single zip applies cleanly directly on top of update 15
- [x] Fixed `onReload` field-initialiser overwrite bug in `ThreatShield` and `HoneypotBot` (`shield.threshold: 80` and `honeypot.*` were previously overwritten back to hardcoded defaults inside the constructor!)
- [x] Honeypot v3: **completely invisible** (`EntityData` index 0 = `0x20` Invisible, index 4 = Silent, index 5 = NoGravity, `listed = false`, `onGround = false`, realistic random ping `25..115 ms`)
- [x] **NEW — Polar / Karhu / Intave inspired checks (zero name collisions with built-in Grim checks):**
  - `AttackTiming`: inter-attack variance / coefficient-of-variation check (catches cooldown-locked 1.21.x KillAura, TriggerBot & smart AutoClickers that stay under CPS limits; skips ping `> 180 ms`)
  - `AimConsistency`: yaw-vs-pitch decoupling check (catches smooth AimAssist / KillAura that locks yaw onto moving targets with zero vertical drift during combat; skips mobile/touch launchers)
  - `ScaffoldRhythm`: inter-block-place variance check (catches automated Scaffold / AutoBridge with robotic placement timing; skips ping `> 180 ms`)
  - `ClickEntropy`: statistical kurtosis + duplicate-delay autoclicker check on `ARM_ANIMATION` (catches flat-randomized & equal-delay humanized autoclickers; skips ping `> 180 ms`)
  - `SwingOrder`: per-tick attack-to-swing pairing check (catches silent/delayed-swing KillAura variants; buffer `>= 4.0`)
  - `ScaffoldSnap`: sharp snap-and-return rotation check on block placement (catches silent scaffold modules; skips mobile/launcher brands & ping `> 200 ms`)
  - `CrystalAura`: End Crystal ID-prediction (`< 25 ms` spawn-to-hit) and fast place-break loop (`<= 95 ms`) check for 1.21.11 Crystal PvP (skips fast-break on ping `> 200 ms`)
  - `Backtrack`: detects FakeLag / Backtrack suppressing movement packets (`> 450 ms` gap) while attacking (skips ping `> 220 ms` and warmup ticks)
- [x] `MaceB` / `MaceD` timing variance: calculates inter-repeat interval standard deviation (`std=...ms`) and tags robotic spacing as `auto-rhythm` to separate AutoMace from human touch-launcher shortcut taps
- [x] `SilentSwap`: ping-aware 1-tick tolerance (`+2` repeats when ping `> 250 ms`) and ping diagnostics
- [x] `ThreatShield v8`: hard-evidence separation (`Honeypot`, `AimInvalid`, `InvalidPosition`, `SlotInvalid`), ping dampening on heuristic checks, dedicated `SPAM` family (chat/UI floods never ban), safer `CombatMute`, touch/launcher brand dampening, weights/families for `AttackTiming`, `AimConsistency`, `ScaffoldRhythm`
- [x] Punishments v17: `Honeypot` 2 VL -> 7d ban, `PacketGuard` floods kick instead of 1d ban, `InvalidSlot` hard-exploit group (`2:0` 3d ban), new `TimingGuard` group (`4:0` 1d ban), safer thresholds on `Mace`, `SilentSwap`, `BurstGuard`, `DoomsDayExtra`
- [x] NOT tested: full Gradle build, Java compilation in sandbox (only JRE 17 available, no `javac`), a live server, real cheat clients, touch launcher clients

## BUGS found & fixed
### update 20 (driven by `lates5t.log` 22:01-22:21 + client `latestlog.txt`, 2026-12-19)
Client log shows the tester ran `automace`, `cloudflare_autolunge`, `optimalaim`, `spear-hitboxes`, `kindscrystaloptimizer`, `quickthrow`, `aligner`, `dd`, `ilk-modum`.
Server log was still on Shield v8 (generic `Cheating detected (... v8)` reasons) - v9 labels shipped in update 19 and are not re-tested live here.
1. **CrystalAura false-ban risk (CONFIRMED by reasoning, not by a legit player report):** `ID_PREDICT_MS = 25` and `FAST_BREAK_MS = 75` were absolute. A legit player who holds attack while placing crystals (click already queued, crosshair already on the spot) has `dt = RTT + 0..one click interval`. On 5-20 ms ping that is `dt` 10-80 ms -> flagged, attack cancelled, 1d ban at VL4 (`CrystalGuard 4:0`). Bots, however, answer the spawn packet with a *constant* delay (log: `36, 39, 42, 38 ms` at ping 9-12 = `dt - ping` = 27/30/33/29 ms, std ~3 ms), while human spam is spread over the whole click interval (std >= 8 ms). v2 uses the spread, plus an impossible-vs-ping rule that only fires when ping >= 40 ms (attack arrived before the spawn could even reach the client).
2. **Join lag-burst flags (log 22:05:32, 22:07:48, 22:12:02):** `BlinkA burst=10 in 27-75ms` and `TimerLimit VL 5` on *every* join within 2-6 s (phone-hosted server, chunk load stall). Not a ban by themselves, but they fed the Shield (`Blink` weight 8) and the shared `Simulation` punishment group. Fixed with Shield join grace + lag-burst dampening.
3. **Generic ban reasons (rule 5 violation):** `Timer`, `TickTimer`, `Simulation`, `GroundSpoof`, `NoFall` all showed `Movement/Simulation exploit (C-Flare)` (log #8FGGN8, #HQXKFU, #45HLAJ, #L7SS64, #FK8GTJ); `Blink`, `NoSwing`, `FastPlace`, `ChestStealer`, `AutoArmor` all showed `Exploiting detected`. Split into one group per cheat in `en.yml`.
4. **Double punishment for one event (log 22:13:35, 22:15:04) - OBSERVED, NOT CHANGED:** Shield ban (generic v8 reason, strike +1) and the `Honeypot` group ban (`2:0 7d`) fire in the same second, so one cheat can burn a Shield strike and a group ban together. Grim's punishment groups run outside the Shield and the strike store (`BanManager`) is not in the update zip, so this cannot be fixed safely here. Listed under FUTURE IDEAS.
5. **Not changed on purpose:** `Hitboxes` on `end_crystal` x6 in one tick (22:09:25) is consistent with a multi-target aura and `Hitboxes 4:0` stays. CrystalAura v2 now also names this pattern `multi-crystal`.
### update 19 (driven by long live playtest logs 22:10-22:21, 2026-12-19)
- **Live proof update 18 fixed everything:** **ZERO** `AimUseItem` false flags across the entire 12-minute session! Real catches:
  - `AntiKB` + `VelocityCheckA` -> banned `Anti-Knockback detected`
  - `CrystalAura` (`36-42 ms` at `9 ms` ping!) -> banned `AutoCrystal / ID-Predict detected`
  - `KeepSprintA` (`kept=100-101%`) -> banned `KeepSprint detected`
  - `Honeypot [invis]` (`angle=51-96deg`, `multi-bot`) -> caught `AutoMace` every single time while completely invisible
  - `AimSilent`, `AimSnap`, `AimSnappy`, `AimAssistTracker`, `BadPacketsJ`, `Simulation`, `FastBreak`, `GroundSpoof`, `TickTimer`, `BlinkA` all caught real cheats!
- **Improvements shipped in update 19:**
  1. `ThreatShield v9`: ban reason now displays the **exact dominant cheat label** (`AutoMace`, `PingSpoof`, `Killaura (Honeypot)`, `AutoCrystal`, `SilentRotation`, `Anti-Knockback`, `KeepSprint`, `Scaffold / AutoBridge`, `Backtrack / FakeLag`, etc.) instead of generic `"Cheating detected"`, and logs the top 3 check scores to console.
  2. New `PingSpoof` check (`checks/impl/cflare/PingSpoof.java`): detects inflated KeepAlive ping vs real Transaction ping (`diff >= 180 ms` & `ratio >= 2.0` across `buffer >= 4.0`). Registered in `CheckManager`, `ThreatShield`, and `punishments/en.yml` (`PingSpoofGuard`, `4:0` 1d ban `"PingSpoof detected (C-Flare)"`).
  3. `CrystalAura`: tightened `FAST_BREAK_MS` from `95 -> 75 ms` (live AutoCrystal was `36-42 ms`; borderline hits were `87-88 ms`).
  4. **Crystal-PvP Obsidian Wall AntiKB Fix:** `VelocityCheckA` now skips when `horizontalCollision` / `verticalCollision` is true (buffer `2.0 -> 4.0`, ratio `0.35 -> 0.30`). `punishments/en.yml` raised `Knockback` `6:0 -> 12:0` and `VelocityCheck` `5:0 -> 10:0` because standing against obsidian while breaking a crystal caused false `AntiKB` `.072636` offsets.

### update 18 (PROVEN by live server logs 21:44-21:48, 2026-12-19)
- **Live proof update 17 built & worked:** ZERO NullPointerExceptions, and invisible Honeypot v3 caught `AutoMace` at `21:45:03` (`angle=65deg, bot#1=2.7b, invis`) and `21:45:09` (`angle=85deg, bot#1=2.7b, invis`), banning `#U8NBRD`!
- **ROOT CAUSE of false bans without cheats (`#DT5NKF`, `#G4F3K5`, `#JMVBKU`, `#62E2PZ`):**
  `AimUseItem` ran a broken pre-tick `instant-spoof` check comparing `USE_ITEM` rotation against the *previous* tick's `player.yaw/player.pitch`. In vanilla 1.21+, `USE_ITEM` arrives *before* the end-of-tick flying packet, so flicking the camera to throw a `wind_charge` (`diff=17..60°`) or eating `rotten_flesh` (`diff=15.6°`) caused instant false flags, cancelled throws, and 1d bans even with cheats **disabled** (`21:46:26 AutoMace disabled`).
- **Fix in update 18:** Removed `instant-spoof`, raised `SEVERE_ANGLE_DEG` from `6.0` -> `12.0`, added `buffer >= 2.0`, always compares against BOTH `player.yaw/pitch` and `player.lastYaw/lastPitch` on the tick packet, lowered `AimUseItem` Shield weight (`15 -> 10`), and bumped `SilentRotation` punishment (`3:0 -> 5:0`).

### update 16 / 17 (latest.log 20:35, 2026-12-19)
`NullPointerException: Cannot invoke ExemptList.reload(...) because "this.exempt" is null` in `SilentSwap.onReload`
-> thrown from `Check.<init>` -> `CheckManager.<init>` -> `PlayerDataManager.addUser`.
Effect: the player's whole CheckManager failed to build, so every player joined with NO checks at all (commands still worked).
Fix: `ExemptList` is now static (included in update 17 zip too, since `C-Flare-full.zip` was still at update 15).

### update 17 (found by auditing all `onReload` overrides)
1. `ThreatShield` and `HoneypotBot` had field initialisers (`private double threshold = 25.0;`, `private boolean enabled = true;`, etc.) on config-loaded fields. Because `onReload` runs inside `super(player)`, those initialisers silently **overwrote** `config.yml` values back to defaults on every join (e.g., `shield.threshold: 80` was ignored!). Fixed by removing initialisers and guarding defaults.
2. `HoneypotPackets` never sent `WrapperPlayServerEntityMetadata` with the `0x20` invisible flag, so the bots spawned as **visible** player models behind the player. Fixed in v3.
3. `CombatMute` muted attacks on the very first `MaceB`/`SilentSwap` flag (`weight >= 6.0`), hurting legit touch-launcher players. Now only mutes on hard/confirmed combat cheats or repeated high-weight flags.
4. `punishments/en.yml` tempbanned for 1 day on `PacketGuard` floods (chat/close/hotbar spam) and on 1 single `Honeypot` hit. Rebalanced so floods kick, hard exploits ban fast, and heuristic checks require repeated evidence.

## KNOWN ISSUE (touch launchers & shortcut macros)
Touch launchers (Pojav / Zalith / FoldCraft / Amethyst / FCL / etc.) can have shortcut buttons that bundle "select slot + attack (+ select back)" in one press.
Fixes built into update 17:
1. Default `mace.swap-hits: 5`, `mace.swap-hit-swaps: 3`, `mace.auto-combos: 3`, `mace.cancel-after: 3`, `silentswap.zero-tick: 2`, `silentswap.one-tick: 3`.
2. `ThreatShield` dampens `Mace`/`SilentSwap`/`HotbarSpam` heuristic weight by `shield.launcher-shortcut-scale` (`0.75` default) for known mobile/launcher brands and by ping when `> 180 ms` / `> 300 ms`.
3. `AimConsistency` skips mobile/touch launcher brands (horizontal-only thumb drags are normal).
4. `AttackTiming` and `ScaffoldRhythm` skip high-ping players (`> 180 ms`).
5. `MaceB` / `MaceD` print `std=...ms` and `auto-rhythm` so staff can immediately distinguish robotic AutoMace from human shortcut taps.
6. `CombatMute` does not silence a player on a single borderline swap flag.
7. `PacketGuard` kicks instead of tempbanning 1d for hotbar/close/message floods.
8. Put trusted players (UUID preferred) in `cflare-exempt.players`.

## CONFIG (all optional, defaults shown)
```yaml
honeypot:
  enabled: true
  invisible: true    # sends EntityData 0x20 (Invisible) + Silent + NoGravity
  bots: 3            # 1..3
  distance: 3.2
  min-angle: 50
  combat-seconds: 6
shield:
  enabled: true
  combat-mute: true  # only mutes on hard/confirmed combat cheats or repeats
  threshold: 45
  window-seconds: 300
  single-check-cap: 0.6
  min-families-for-ban: 2
  launcher-shortcut-scale: 0.75
  ladder:
    - "tempban 1d"
    - "tempban 7d"
    - "ban"
mace:
  swap-hits: 5
  swap-hit-swaps: 3
  auto-combos: 3
  cancel-after: 3    # hits are only dropped from the Nth repeat on
silentswap:
  zero-tick: 2
  one-tick: 3
cflare-exempt:
  players: []        # names or UUIDs: skipped by MaceB, MaceD, SilentSwap and ThreatShield
```

## FUTURE IDEAS
- One-event-one-punishment: let `BanManager` remember the last ban time so Shield and the Grim punishment groups do not both ban (and burn a strike) in the same second
- Spear / Lunge automation check (`cloudflare_autolunge` was in the tester's client): needs the 1.21.11 spear attack-range / lunge API from the full Grim source, which the update zip does not include
- Strike decay in `BanManager` (strikes never expire, so 3 old false flags could still end in a permanent ban)
- Crystal-PvP `look-vs-target` check: attacking a crystal while the crosshair is > 25 deg off its box (needs `compensatedEntities` API)
- Per-check tuning command in game (`/cflare tune <check> <value>`) so thresholds change without a rebuild
- Evidence log: last 5 s of packets written to a file when a ban fires, for appeals
- Discord webhook message with the check, VL and the Shield score breakdown
- Automated Gradle/CI compile + unit tests for `AimJitter`, `AimSnappyPitch`, `HoneypotMath`, `AttackTiming`, and `ThreatShield` scoring rules
- Honeypot: optional random real player names from the online tab list to fool advanced AntiBot filters
- Entropy / kurtosis check on combat rotation deltas (companion to `AimEntropy`)

## CHANGELOG
### update 20
- CRYSTALAURA v2: ping-adaptive impossible-reaction rule (ping >= 40 ms), robotic `dt - ping` statistics (mean < 60 ms, std < 5 ms, 6+ samples), multi-crystal burst (3 distinct crystals / 60 ms, 2 events). Removed absolute 25 ms / 75 ms rules (false-ban risk for hold-click players). Attack cancel only on the impossible-vs-ping rule. Ban reason `CrystalGuard` is now just `AutoCrystal detected (C-Flare)`.
- SHIELD v10: 12 s join grace (x0.35 on non-hard heuristics; PingSpoof / Backtrack / CrystalAura / Honeypot exempt), 6 s lag-burst dampening (x0.6, packet-timing heuristics only) after Blink/Timer flags, exact labels (Timer, Speed / Fly (Simulation), GroundSpoof, NoFall, Blink / FakeLag, ChestStealer, AutoArmor, Criticals)
- PUNISHMENTS v20: separate groups + exact ban reasons for Simulation, Timer, GroundSpoof, NoFall, Blink, NoSwing, FastPlace, ChestStealer, AutoArmor
### update 19
- SHIELD v9: Exact dominant cheat label in ban reasons (`AutoMace`, `PingSpoof`, `Killaura (Honeypot)`, `AutoCrystal`, `SilentRotation`, etc.) + top-3 score breakdown in console logs
- NEW: `PingSpoof` check (KeepAlive vs Transaction ping inflation detector) + `PingSpoofGuard` punishment group
- TUNING: `CrystalAura` `FAST_BREAK_MS` tightened `95 -> 75 ms` based on live playtest data
### update 18
- FIX: Removed broken `AimUseItem` pre-tick `instant-spoof` check that falsely banned legit `wind_charge` / eating / camera flicks (#DT5NKF, #G4F3K5, #JMVBKU)
- TUNING: `AimUseItem` threshold `6 -> 12 deg` with `buffer >= 2.0`, always compares both current & previous tick rotation; `AimUseItem` weight `15 -> 10` in ThreatShield; `SilentRotation` `3:0 -> 5:0` in punishments/en.yml
### update 17
- FIX: Removed field initialisers on config-loaded fields in `ThreatShield` and `HoneypotBot` so `shield.threshold` and `honeypot.*` config values actually apply on join
- FIX: Includes update 16 static `ExemptList` fix (safe directly on top of update 15)
- HONEYPOT v3: Completely invisible bots (`EntityData` 0x20 Invisible, Silent, NoGravity, `listed=false`, `onGround=false`, realistic random ping `25..115 ms`), configurable `honeypot.invisible: true`
- NEW CHECKS (Polar/Karhu/Intave style): `AttackTiming` (cooldown-locked Aura/TriggerBot timing variance), `AimConsistency` (yaw-vs-pitch decoupling), `ScaffoldRhythm` (automated bridge/scaffold timing variance)
- MACE/SILENTSWAP: Inter-repeat timing variance (`std=...ms` / `auto-rhythm`) in `MaceB` & `MaceD`; ping-aware 1-tick tolerance in `SilentSwap`
- SHIELD v8: Higher safer default threshold (`25 -> 45`), hard-evidence separation (`Honeypot`, `AimInvalid`, `InvalidPosition`, `SlotInvalid`), ping dampening on heuristic checks, dedicated `SPAM` family, safer `CombatMute`, touch/launcher brand dampening
- PUNISHMENTS v17: `Honeypot` 2 VL -> 7d ban, `PacketGuard` floods kick instead of 1d ban, `InvalidSlot` split from `PacketGuard`, `TimingGuard` added, safer thresholds on `Mace`, `SilentSwap`, `BurstGuard`, `DoomsDayExtra`
### update 16
- FIX: NullPointerException in update 15 that disabled all checks (ExemptList static, no initialisers on config-loaded fields)
### update 15
- MaceB / MaceD / SilentSwap read thresholds from config; defaults are more tolerant than update 14
- Attack cancel in MaceB / MaceD only from the 3rd repeat inside 90 s (`mace.cancel-after`)
- `cflare-exempt.players` (new `ExemptList` helper), also honoured by ThreatShield
### update 14
- Honeypot v2 (3 bots), AimSnappyPitch, AimJitter, CombatMute, CreativeFlood, CloseFlood
### update 13
- AttackRate, MessageFlood, SlotInvalid, UseItemBurst, DigBurst; ThreatShield weights / families
### update 12
- Fix AimInvalid build error; PacketFlood, ClickFlood, InvalidPosition, AttackBurst, BlockBurst, SwingFlood, ActionSpam, HotbarSpam; punishment groups InvalidRotation, InvalidPosition, PacketGuard, BurstGuard

## CHANGELOG — update 36
- Unified ThreatShield family gates with CheckTaxonomy; UNKNOWN cannot corroborate.
- BehavioralMitigator now profiles cadence per check and counts distinct families for advisory mitigation.
- Reset clears ping and lag telemetry as well as buffers.

## CHANGELOG (update 39)
- Update 38 audit hardening: null-safe Shield flag handling; resource-pack delivery retry after failed URL/startup; explicit missing-pack and port-bind diagnostics; LAN deployment notes. Aim/trigger detection thresholds and Shadow Mode remain unchanged.

## Update 120 — يشمل Update 119 + Anti-ESP

هذا يحل محل ملف Update 119 وملف Update 120-ANTI-ESP.

### Anti-ESP
- الـ OP ينشمل (`anti-esp.exempt-ops: false`). الكرياتڤ والسبكتيتر مستثنين.
- إخفاء الموبات ورا الجدران (`anti-esp.hide-mobs: true`).
- شستات وهمية مدفونة (`anti-esp.decoy-chests: true`, `anti-esp.decoy-chest-count: 8`).

### من Update 119 (بتعديل)
- `Post` و `AntiKB`: تنبيه وتسجيل فقط، بدون حظر، لحد ما يتأكدون بلاعب حقيقي.
- `AimModulo360`: ما يدخل بنقاط Shield.
- `Honeypot`: بقى يحظر (بعكس 119)، لأن آخر فحص ما طلع عليه إلا `aim_aura`.

### مهم
ملف punishments الموجود على السيرفر ما يتحدث تلقائياً بالـ jar؛ لازم يتعدل أو ينحذف حتى يتولد من جديد.

لم يُبنَ ولم يُختبر على سيرفر بعد.

### نتائج فحص 2026-12-25 (السيرفر 2.3.75-0eba108)

- حظر بوتات Mineflayer سببه Post و Anti-Knockback؛ الأرجح من محاكاة البوت، فلا تُضعف الفحوصات بسببها قبل التأكد بلاعب حقيقي.
- TimerLimit تكرر على اللاعب الحقيقي (setback فقط، بدون حظر): يحتاج متابعة.
- Update 119 مدمج داخل Update 120 (مع إبقاء حظر Honeypot).
