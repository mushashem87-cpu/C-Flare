# C-Flare update 14 (includes everything from 12 and 13)

## Fix
- AimInvalid: no longer uses RotationUpdate#getTo (not present in this Grim version -> build error).
  Reads the raw flying packet and drops invalid rotations.

## Honeypot v2 (checks/impl/combat/HoneypotBot.java)
- Up to 3 hidden bots instead of 1: straight behind, behind-left, behind-right (+-105 deg, outside every FOV),
  at 3 different distances, each with its own sway. Hitting two different bots within 1 s adds "multi-bot" to the flag.
- Config (all optional, defaults shown): honeypot.bots: 3 (1..3), honeypot.distance: 3.2, honeypot.min-angle: 50,
  honeypot.combat-seconds: 6, honeypot.enabled: true.

## Aim
- AimSnappyPitch: pitch snap (>=14 deg) that freezes (<0.12 deg) on an attack tick, 3 events / 18 s.
- AimJitter: yaw deltas >=12 deg flipping sign 5 ticks in a row while fighting (needs signed deltaYaw).

## Active mitigation
- CombatMute: ThreatShield drops the player's attack packets for weight*0.3 s (max 10 s) after a combat-cheat flag
  (COMBAT / SILENT_ROT / AUTO_MACE families, weight >= 6, Reach and Hitboxes excluded). Honeypot = 9 s.
  Config: shield.combat-mute: true.

## Packet guards (checks/impl/cflare)
PacketFlood 600/s, ClickFlood 160/s, MessageFlood 20/s, AttackRate 28/s, CreativeFlood 80/s, CloseFlood 40/s,
InvalidPosition, SlotInvalid, AttackBurst >4/tick, BlockBurst >4/tick, UseItemBurst >3/tick, DigBurst >8/tick,
SwingFlood >6/tick, ActionSpam >12/tick, HotbarSpam >12/tick.

## ThreatShield v7
- Hard evidence (AimInvalid, InvalidPosition, SlotInvalid) = 55% of threshold, ignores per-check cap (2 hits escalate).
- Families BUILD and PACKET added; x1.25 when 3+ families flag the same player.

## Punishments
Groups: InvalidRotation, InvalidPosition, PacketGuard, BurstGuard. AimInvalid excluded from Combat.
