package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.aim.AimTargetView;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * C-Flare TriggerBot v2 (update 25).
 * <p>
 * A TriggerBot clicks by itself the moment the real crosshair is on a target. Two kinds of evidence:
 * <ul>
 *   <li><b>entry-lock</b> (reaction time): for every attack the check measures how long the crosshair had been inside
 *       the target's hit box ({@link AimTargetView}, yaw only, generous box). A human needs 100+ ms to react to the
 *       crosshair landing on the target; a trigger bot clicks within the same or the next tick. Only "fresh" entries
 *       count (crosshair was outside for 150+ ms, attack within 400 ms of the entry, the crosshair entered 500+ ms
 *       after the previous hit so a sword's cooldown was ready at the entry). Flags when 5 of the last 6 such attacks came within 60 ms of the entry and
 *       there was NO missed swing in that span (a bot only clicks when it is on target; humans pre-click and whiff).
 *       Needs two qualifying windows of 6.</li>
 *   <li><b>cooldown-lock / rapid-trigger</b> (cadence): 10 consecutive intervals of one weapon cadence
 *       (350..2200 ms, all within 50 ms of each other and std &lt;= 15 ms; or 70..350 ms within 30 ms and std &lt;= 9 ms)
 *       with no missed swing in between. A different cadence (weapon swap, long pause) starts a new window. Two
 *       qualifying, non-overlapping windows are needed.</li>
 * </ul>
 * Not covered on purpose: Geyser / Bedrock brands (hold-to-attack repeats at a fixed cadence), end crystals (CrystalAura
 * owns them), ping above 200 ms. A swing is counted as "missed" when it is not paired with an attack in the same client
 * tick; block placing or mining swings count as misses too, which can only suppress this check, never trigger it.
 * Rule #6: no {@code onReload}, no config-loaded fields, all limits are {@code static final}.
 */
@CheckData(name = "TriggerBot", stableKey = "cflare.combat.triggerbot",
        description = "Attacks fire the instant the crosshair enters a target or on a robotic cooldown cadence", decay = 0.025)
public class TriggerBot extends Check implements PreViaPacketReceiveListener {
    private static final int MAX_PING_MS = 200;

    // cadence rules
    private static final int WINDOW = 10;
    private static final long MIN_INTERVAL_MS = 70L;
    private static final long RAPID_MAX_MEAN_MS = 350L;
    private static final long COOLDOWN_MAX_MEAN_MS = 2200L;
    private static final long COOLDOWN_SPREAD_MS = 50L;
    private static final double COOLDOWN_MAX_STD = 15.0;
    private static final long RAPID_SPREAD_MS = 30L;
    private static final double RAPID_MAX_STD = 9.0;
    private static final long CADENCE_BREAK_MS = 180L;
    private static final long RESET_GAP_MS = 3000L;

    // entry-lock rule
    private static final long FRESH_OUTSIDE_MS = 150L;
    private static final long ENTRY_MAX_MS = 400L;
    private static final long INSTANT_MS = 60L;
    /** The crosshair must have entered this long after the previous hit (a sword's cooldown is done by then). */
    private static final long READY_AT_ENTRY_MS = 500L;
    private static final int ENTRY_RING = 6;
    private static final int ENTRY_NEED = 5;
    private static final long ENTRY_SPAN_MS = 120_000L;
    private static final double MIN_ENTRY_DIST = 1.5;
    private static final double MAX_ENTRY_DIST = 5.5;
    private static final int MISS_RING = 16;

    private final AimTargetView view = new AimTargetView();

    private final long[] ivl = new long[WINDOW];
    private final int[] ivMiss = new int[WINDOW];
    private int ivCount;
    private int ivCursor;
    private long lastHitMs;
    private int missesSinceHit;
    private double cadenceBuf;

    private final long[] missTimes = new long[MISS_RING];
    private int missCursor;
    private boolean attackThisTick;
    private boolean swingThisTick;
    private boolean touchBrand;

    private long pendingAttackMs;
    private long pendingSinceHitMs;
    private boolean inside;
    private long insideSinceMs;
    private boolean knownOutside;
    private long outsideSinceMs;
    private long entryOutsideMs;
    private final long[] entryDelay = new long[ENTRY_RING];
    private final long[] entryAt = new long[ENTRY_RING];
    private int entryCount;
    private int entryCursor;
    private double entryBuf;

    public TriggerBot(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            onFlying(new WrapperPlayClientPlayerFlying(event));
            return;
        }
        // 1.21.2+ clients send no movement packet while idle; TICK_END still separates their ticks
        if (type == PacketType.Play.Client.CLIENT_TICK_END && player.supportsEndTickPreVia()) {
            endTick(System.currentTimeMillis());
            return;
        }
        if (type == PacketType.Play.Client.ANIMATION) {
            swingThisTick = true;
            return;
        }
        int targetId = -1;
        if (type == PacketType.Play.Client.ATTACK) {
            targetId = new WrapperPlayClientAttack(event).getEntityId();
        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                targetId = interact.getEntityId();
            }
        }
        if (targetId > 0 && targetId != player.entityID) {
            onAttack(targetId);
        }
    }

    private void onAttack(int targetId) {
        if (!isEnabled()) return;
        touchBrand = isTouchBrand();
        if (touchBrand || isCrystal(targetId)) return;
        long now = System.currentTimeMillis();
        attackThisTick = true;
        view.onAttack(targetId, now);

        if (player.getTransactionPing() > MAX_PING_MS) {
            cadenceBuf = Math.max(0.0, cadenceBuf - 0.25);
            entryBuf = Math.max(0.0, entryBuf - 0.25);
            lastHitMs = 0L;
            pendingAttackMs = 0L;
            clearIntervals();
            return;
        }
        pendingAttackMs = now;
        pendingSinceHitMs = lastHitMs == 0L ? Long.MAX_VALUE : now - lastHitMs;
        if (lastHitMs != 0L && now - lastHitMs <= RESET_GAP_MS) {
            addInterval(now - lastHitMs);
        } else {
            clearIntervals();
        }
        lastHitMs = now;
        missesSinceHit = 0;
    }

    private void onFlying(WrapperPlayClientPlayerFlying flying) {
        if (!isEnabled() || touchBrand) return;
        long now = System.currentTimeMillis();
        endTick(now);

        view.onFlying(flying, player, now);
        trackInside(now);
        if (pendingAttackMs != 0L) {
            resolveEntry(pendingAttackMs, pendingSinceHitMs, now);
            pendingAttackMs = 0L;
        }
    }

    private void endTick(long now) {
        if (!isEnabled() || touchBrand) return;
        if (swingThisTick && !attackThisTick && lastHitMs != 0L && now - lastHitMs <= RESET_GAP_MS) {
            missTimes[missCursor] = now;
            missCursor = (missCursor + 1) % MISS_RING;
            missesSinceHit++;
        }
        swingThisTick = false;
        attackThisTick = false;
    }

    // ------------------------------------------------------------------ cadence rules

    private void addInterval(long dt) {
        // Do not retain older samples across faster-than-supported attacks. Otherwise a later
        // slower interval could complete a cadence window that was not actually consecutive.
        if (dt < MIN_INTERVAL_MS) {
            clearIntervals();
            cadenceBuf = Math.max(0.0, cadenceBuf - 0.35);
            return;
        }
        if (ivCount > 0 && Math.abs(dt - meanInterval()) > CADENCE_BREAK_MS) {
            clearIntervals();
        }
        ivl[ivCursor] = dt;
        ivMiss[ivCursor] = missesSinceHit;
        ivCursor = (ivCursor + 1) % WINDOW;
        if (ivCount < WINDOW) {
            ivCount++;
        }
        if (ivCount < WINDOW) return;

        double sum = 0.0;
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        int misses = 0;
        for (int i = 0; i < WINDOW; i++) {
            sum += ivl[i];
            min = Math.min(min, ivl[i]);
            max = Math.max(max, ivl[i]);
            misses += ivMiss[i];
        }
        double mean = sum / WINDOW;
        double var = 0.0;
        for (int i = 0; i < WINDOW; i++) {
            double d = ivl[i] - mean;
            var += d * d;
        }
        double std = Math.sqrt(var / WINDOW);
        long range = max - min;
        boolean cooldown = mean >= RAPID_MAX_MEAN_MS && mean <= COOLDOWN_MAX_MEAN_MS
                && range <= COOLDOWN_SPREAD_MS && std <= COOLDOWN_MAX_STD;
        boolean rapid = mean >= MIN_INTERVAL_MS && mean < RAPID_MAX_MEAN_MS
                && range <= RAPID_SPREAD_MS && std <= RAPID_MAX_STD;
        if ((cooldown || rapid) && misses == 0) {
            cadenceBuf += 1.0;
            if (cadenceBuf >= 2.0) {
                flag((cooldown ? "cooldown-lock" : "rapid-trigger") + " mean=" + Math.round(mean) + "ms std="
                        + (Math.round(std * 10.0) / 10.0) + "ms range=" + range + "ms misses=0/" + WINDOW);
                cadenceBuf = 0.5;
            }
            clearIntervals();
        } else {
            cadenceBuf = Math.max(0.0, cadenceBuf - 0.35);
        }
    }

    private double meanInterval() {
        double sum = 0.0;
        for (int i = 0; i < ivCount; i++) {
            sum += ivl[i];
        }
        return ivCount == 0 ? 0.0 : sum / ivCount;
    }

    private void clearIntervals() {
        ivCount = 0;
        ivCursor = 0;
    }

    // ------------------------------------------------------------------ entry-lock rule

    private void trackInside(long now) {
        if (!view.valid) {
            inside = false;
            insideSinceMs = 0L;
            knownOutside = false;
            return;
        }
        if (view.switched) {
            inside = false;
            insideSinceMs = 0L;
            knownOutside = false;
        }
        boolean in = Math.abs(view.err) <= AimTargetView.halfAngle(view.dist);
        if (in) {
            if (!inside) {
                inside = true;
                insideSinceMs = now;
                entryOutsideMs = knownOutside ? now - outsideSinceMs : 0L;
            }
        } else {
            if (inside || !knownOutside) {
                outsideSinceMs = now;
                knownOutside = true;
            }
            inside = false;
        }
    }

    /** The attack packet arrives before the flying packet of its client tick, so it is judged with that packet's camera. */
    private void resolveEntry(long attackMs, long sinceHitMs, long now) {
        if (!view.valid || !inside) return;
        if (view.dist < MIN_ENTRY_DIST || view.dist > MAX_ENTRY_DIST) return;
        if (entryOutsideMs < FRESH_OUTSIDE_MS) return;
        long delay = Math.max(0L, attackMs - insideSinceMs);
        if (delay > ENTRY_MAX_MS) return;
        if (sinceHitMs - delay < READY_AT_ENTRY_MS) return;

        entryDelay[entryCursor] = delay;
        entryAt[entryCursor] = now;
        entryCursor = (entryCursor + 1) % ENTRY_RING;
        if (entryCount < ENTRY_RING) {
            entryCount++;
        }
        if (entryCount < ENTRY_RING) return;

        long oldest = entryAt[entryCursor];
        int instant = 0;
        for (int i = 0; i < ENTRY_RING; i++) {
            if (entryDelay[i] <= INSTANT_MS) instant++;
        }
        int misses = missesSince(oldest);
        if (now - oldest <= ENTRY_SPAN_MS && instant >= ENTRY_NEED && misses == 0) {
            entryBuf += 1.0;
            if (entryBuf >= 1.5) {
                flag("entry-lock " + instant + "/" + ENTRY_RING + " attacks <=" + INSTANT_MS
                        + "ms after the crosshair entered, misses=0, dist=" + (Math.round(view.dist * 10.0) / 10.0));
                entryBuf = 0.5;
            }
        } else {
            entryBuf = Math.max(0.0, entryBuf - 0.35);
        }
        entryCount = 0;
        entryCursor = 0;
    }

    private int missesSince(long time) {
        int n = 0;
        for (int i = 0; i < MISS_RING; i++) {
            if (missTimes[i] >= time) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ helpers

    private boolean isCrystal(int entityId) {
        PacketEntity entity = player.compensatedEntities.entityMap.get(entityId);
        if (entity == null || entity.getType() == null) return false;
        return "end_crystal".equals(entity.getType().getName().getKey());
    }

    /** Geyser / Bedrock "hold to attack" repeats at a fixed cadence; those players are not judged here. */
    private boolean isTouchBrand() {
        String brand = player.getBrand();
        if (brand == null) return false;
        String b = brand.toLowerCase(Locale.ROOT);
        return b.contains("geyser") || b.contains("bedrock");
    }
}
