<h1 align="center">C-Flare AntiCheat</h1>

C-Flare is a prediction-based Minecraft anticheat for Paper / Folia / Spigot (and Fabric), a fork of
[GrimAC](https://github.com/GrimAnticheat/Grim) (GPLv3). The checks are the upstream prediction engine plus the C-Flare
additions (aim suite, built-in mute, exempt list, lag guard, maroon alert system).

## Install

1. Run the **C-Flare Build** workflow on GitHub (Actions tab) and download the `C-Flare-jar` artifact.
2. Put `C-Flare-<version>.jar` into `plugins/` together with [PacketEvents](https://github.com/retrooper/packetevents) if your build does not shade it.
3. Start the server. If an old `plugins/GrimAC` folder exists it is copied once into `plugins/C-Flare` (the old folder is left untouched).

Message files update themselves (`messages.yml` config-version 4): the new prefix, `/cflare` commands and colours reach
existing servers, text you edited yourself is kept (the old file is saved as a backup).

## Commands

Main command `/cflare` (aliases `/cf`, `/cflareac`). `/cflare` alone opens the command centre.
The help screen only lists what you may use, and every entry is clickable.

| Command | Permission | What it does |
|---|---|---|
| `/cflare` , `/cflare help` | `cflare.help` | Command centre |
| `/cflare info` | `cflare.help` | Status overview (version, platform, TPS, tracked / exempt / muted, uptime) |
| `/cflare alerts` | `cflare.alerts` | Toggle alerts |
| `/cflare verbose` | `cflare.verbose` | Show every flag without buffers |
| `/cflare brands` | `cflare.brand` | Toggle client brand notices |
| `/cflare sendalert <message>` | `cflare.sendalert` | Custom alert to staff |
| `/cflare profile <player>` | `cflare.profile` | Ping, version, brand, sensitivity |
| `/cflare spectate <player>` , `/cflare stopspectating` | `cflare.spectate` | Spectate a player |
| `/cflare history <player> ...` | `cflare.history` | Session history |
| `/cflare list <list>` | `cflare.list` | Lists of specific data |
| `/cflare exempt <player> [duration] [reason]` , `unexempt`, `exemptlist` | `cflare.exemptmanage` | Built-in exempt list |
| `/cflare mute`, `tempmute`, `unmute`, `mutelist` | `cflare.mute` | Built-in mute |
| `/cflare ban`, `tempban`, `unban`, `banlist`, `baninfo`, `kick` | `cflare.ban` | Built-in ban system with the C-Flare ban screen (reason, duration, expiry, ban ID) |
| `/cflare reload` | `cflare.reload` | Reload configuration |
| `/cflare version` | `cflare.version` | Installed version |
| `/cflare perf`, `debug`, `log`, `dump`, `testwebhook` | `cflare.performance`, `cflare.debug`, `cflare.log`, `cflare.dump`, `cflare.testwebhook` | Developer tools |

Punishment command lists (`punishments.yml`) can use them, for example `cflare tempmute %player% 30m Reason`
or `cflare tempban %player% 7d Killaura (%check_name%)`. Bans are stored in `plugins/C-Flare/bans.tsv`.
Bans are enforced at login on Bukkit / Paper / Folia (on Fabric the player is kicked but not blocked from rejoining).
Optional config keys for the ban screen: `ban-screen.title`, `ban-screen.appeal`, `ban-screen.footer`.

## Synthetic protection diagnostics

Run `/cflare test run` with permission `cflare.test` (console is supported). It checks the embedded resource pack, core detector/shield class presence, AimAssist smooth-vs-jitter math fixtures, TriggerBot cooldown-lock positive/negative fixtures, and confirms AimAssist remains non-punitive. The command writes `plugins/C-Flare/diagnostics/latest.log` (overwritten on each run) and mirrors each result to the server console.

This is an offline synthetic regression harness, not a real Minecraft bot: it does not connect as a player, inject live packets, or validate every check against real gameplay. Use it before live tests, then collect real server logs/replays to validate packet-level behaviour. It never issues bans or kicks.

## New protection layer

| Check | What it catches | Default action |
|---|---|---|
| `Honeypot` | A hidden fake player is sent behind a player while he fights another player. A normal client can never aim at it, so an attack on it is a killaura / multi-aura | alert, kick on the 3rd flag |
| `MaceA` | Up / down moves of 0.8+ blocks in single ticks with a mace (fall distance farming) | alert |
| `MaceB` | Switch to mace + hit (+ switch away) in one tick, repeated | alert |
| `MaceC` (experimental) | Smash with a fall distance that does not match the movement | alert |
| `AutoClickerA` | 3 seconds in a row above 21 clicks per second | alert |
| `AutoClickerB` (experimental) | Click rhythm that is far too regular | alert |

Honeypot config (all optional, `config.yml`): `honeypot.enabled` (true), `honeypot.distance` (3.0),
`honeypot.combat-seconds` (6), `honeypot.min-angle` (50). It needs a 1.20.2+ server.
| `AuraSwitch` | 3+ different targets attacked within 5 ticks, three times in 20 s (switch / multi aura) | alert |

| `AimSilent` | Turn away and back to the exact same angle around an attack (silent rotation mods) | alert |
| `InventoryMoveA` | Sprinting / holding movement keys between inventory clicks (also works when a mod only stops for the click itself) | alert |
| `SilentSwap` | Select slot, act, select the old slot again inside one tick (auto totem / auto mace / slot sync mods) | alert |

Alerts now start early: `Combat` (Aim) alerts from 3 flags (was 20), `Misc` from 5 (was 10), and inventory move
(`MultiActionsC/D` + `InventoryMoveA`) has its own group that alerts on the first flag.

**Threat Shield** (`shield.*` in `config.yml`): every flag of every check adds points to one risk score per player
(Honeypot 25, MaceA 10, MaceB / AuraSwitch 8, Reach / Hitboxes 6, AutoClickerA 5, Aim 3, others 0.5; change with
`shield.weights.<CheckName>`). A single check can contribute at most 50 % of the threshold (`shield.single-check-cap`),
so at least two different checks must agree. At the threshold (`shield.threshold`, default 60, drains over
`shield.window-seconds`, default 300) the player gets a strike and the next ladder step runs:
`shield.ladder` default `kick, tempban 1d, tempban 7d, ban`. Turn it off with `shield.enabled: false`.
Permission `cflare.shield.bypass` skips it. Strikes are stored in `strikes.tsv`.

Experimental checks only run when `experimental-checks: true`.

## Permissions

Every node moved from `grim.*` to `cflare.*` (for example `cflare.alerts`, `cflare.exempt`, `cflare.exempt.<check>`,
`cflare.nosetback`, `cflare.nomodifypacket`). Old `grim.*` nodes that are explicitly granted (LuckPerms) keep working,
so a server does not lose staff access when updating.

PlaceholderAPI: the identifier is now `cflare` (`%cflare_version%`, `%cflare_player_ping%`, ...).

## Build

Java 25 toolchain, `./gradlew :bukkit:shadowJar` (the GitHub workflow does this). The jar is written to
`bukkit/build/libs/C-Flare-<version>.jar`.

## License

GPLv3, see `LICENSE`. C-Flare is based on GrimAC by the GrimAC contributors; the original copyright and license
headers stay in the source.

## C-Flare Update 41 — Nexus in-game menu and Replay Vault

- `/cflare menu` opens the Paper/Bukkit inventory control center (permission `cflare.menu`).
- `/cflare replay` or `/cflare replay list` browses recent saved replay metadata; `/cflare replay info <filename>` shows a selected file's metadata (permission `cflare.replay`).
- The menu reuses the bundled `cflare-pack.zip` glyphs and links only to existing permission-checked commands.
- Folia currently uses the clickable chat fallback instead of the inventory UI until region-safe menu/player snapshots are implemented.
- See `UPDATE-41-NOTES.md` and `NEXUS-ARCHITECTURE.md` for scope and verification boundaries.
