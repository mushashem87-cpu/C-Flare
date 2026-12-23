package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * C-Flare helper (update 25): horizontal (yaw) geometry between the player's crosshair and the entity the player
 * attacked last. Used by {@link AimAssistLock} and by the entry-lock rule of the TriggerBot check. One instance per
 * check and player; it only reads raw flying packets (same source as HoneypotBot) and the compensated entity map.
 * <p>
 * Why yaw only: yaw depends on the x/z position of the target, which is exact; the pitch error would need the hit box
 * height of every entity type. Conventions: {@code err = wrap(bearingToTarget - yaw)}, so a positive error means the
 * target is on the side the player reaches by INCREASING yaw, and a flick toward the target has the same sign as the
 * error before the flick.
 * <p>
 * The target position is the compensated server position run through the vanilla client interpolation (3 equal
 * steps after every position change). How many ticks the camera really lags behind that position is not known, so
 * three hypotheses (0, 1 or 2 ticks late) run side by side:
 * <ul>
 *   <li>{@code err} / {@code prevErr} / {@code bearingStep}: hypothesis 0, the geometry that makes a crosshair entry
 *       look EARLIEST. TriggerBot uses it so a wrong guess can only lengthen a measured reaction time.</li>
 *   <li>{@code lockErr} / {@code lockPrevErr} / {@code lockBearingStep}: the hypothesis whose running mean |error| is
 *       lowest. AimAssistLock uses it so a 1-2 tick timing error does not blind it.</li>
 * </ul>
 * Packets that arrive in a burst or after a stall (gap below 5 ms or above 140 ms) restart the geometry, because the
 * entity positions of that moment do not belong to the camera of that packet.
 */
public final class AimTargetView {
    /** The attacked entity is "the target" for this long after the last attack. */
    public static final long TARGET_MS = 2500L;
    public static final double MIN_DIST = 1.0;
    public static final double MAX_DIST = 6.0;
    /** Hit box half width (0.3) plus a margin: a wider box can only make a crosshair entry look EARLIER (safe side). */
    private static final double HALF_WIDTH = 0.35;
    private static final long MIN_GAP_MS = 5L;
    private static final long MAX_GAP_MS = 200L;
    private static final int LERP_STEPS = 3;
    private static final int HYP = 3;
    private static final double EMA_KEEP = 0.92;
    private static final double SWITCH_RATIO = 0.8;

    /** Interpolation + bearing state for one "the camera sees the target k ticks late" hypothesis. */
    private static final class Hyp {
        boolean haveRender;
        double trackedX;
        double trackedZ;
        double renderX;
        double renderZ;
        double lerpX;
        double lerpZ;
        int lerpLeft;
        boolean haveBearing;
        double lastBearing;
        boolean haveErr;
        double lastErr;
        boolean haveEma;
        double ema;
        // results of the last update()
        boolean ok;
        boolean hasPrev;
        double err;
        double prevErr;
        double bearingStep;
        double step;
        double dist;

        void clear() {
            haveRender = false;
            haveBearing = false;
            haveErr = false;
            haveEma = false;
            lerpLeft = 0;
            ok = false;
        }

        void update(double tx, double tz, double px, double pz, float yaw) {
            boolean hadRender = haveRender;
            double oldX = renderX;
            double oldZ = renderZ;
            if (!haveRender) {
                renderX = tx;
                renderZ = tz;
                trackedX = tx;
                trackedZ = tz;
                lerpLeft = 0;
                haveRender = true;
            } else {
                if (tx != trackedX || tz != trackedZ) {
                    lerpX = tx;
                    lerpZ = tz;
                    lerpLeft = LERP_STEPS;
                    trackedX = tx;
                    trackedZ = tz;
                }
                if (lerpLeft > 0) {
                    renderX += (lerpX - renderX) / lerpLeft;
                    renderZ += (lerpZ - renderZ) / lerpLeft;
                    lerpLeft--;
                }
            }
            step = hadRender ? Math.hypot(renderX - oldX, renderZ - oldZ) : 0.0;
            double dx = renderX - px;
            double dz = renderZ - pz;
            dist = Math.hypot(dx, dz);
            ok = false;
            hasPrev = false;
            bearingStep = 0.0;
            if (dist < MIN_DIST || dist > MAX_DIST) {
                haveBearing = false;
                haveErr = false;
                return;
            }
            double bearing = Math.toDegrees(Math.atan2(-dx, dz));
            err = wrap(bearing - yaw);
            if (haveBearing) {
                bearingStep = wrap(bearing - lastBearing);
            }
            prevErr = lastErr;
            hasPrev = haveErr;
            lastBearing = bearing;
            haveBearing = true;
            lastErr = err;
            haveErr = true;
            ok = true;
        }
    }

    private final Hyp[] hyps = new Hyp[HYP];
    private final double[] histX = new double[HYP];
    private final double[] histZ = new double[HYP];
    private int histN;
    private int best;

    // ---- client state (raw flying packets)
    private double px;
    private double pz;
    private boolean havePos;
    private float yaw;
    private boolean haveRot;
    private long lastFlyMs;

    // ---- target state
    private int targetId = -1;
    private long lastAttackMs;
    private boolean switchPending;

    // ---- results of the last onFlying()
    /** Geometry is usable this tick (target known, 1..6 blocks away, timing sane). */
    public boolean valid;
    /** First valid tick after the target changed: windows that span ticks must restart. */
    public boolean switched;
    /** The packet carried a rotation. */
    public boolean rotated;
    public float dYaw;
    /** Hypothesis 0 (conservative): yaw error after this tick's rotation, degrees. */
    public double err;
    public double prevErr;
    public boolean hasPrevErr;
    /** Change of the target bearing since the previous valid tick (target motion plus player motion), degrees. */
    public double bearingStep;
    /** Best-fitting hypothesis (see class doc). */
    public double lockErr;
    public double lockPrevErr;
    public boolean lockHasPrev;
    public double lockBearingStep;
    /** Blocks the (rendered) target moved this tick. */
    public double targetStep;
    public double dist;
    public long gapMs;

    public AimTargetView() {
        for (int k = 0; k < HYP; k++) {
            hyps[k] = new Hyp();
        }
    }

    public static double wrap(double deg) {
        double d = deg % 360.0;
        if (d >= 180.0) {
            d -= 360.0;
        } else if (d < -180.0) {
            d += 360.0;
        }
        return d;
    }

    /** Half angle (degrees) of the target's hit box as seen from {@code dist} blocks. */
    public static double halfAngle(double dist) {
        return Math.toDegrees(Math.atan2(HALF_WIDTH, Math.max(dist, 0.1)));
    }

    public void onAttack(int entityId, long now) {
        if (entityId != targetId) {
            targetId = entityId;
            switchPending = true;
            clearTarget();
        }
        lastAttackMs = now;
    }

    public void onFlying(WrapperPlayClientPlayerFlying flying, GrimPlayer player, long now) {
        valid = false;
        switched = false;
        rotated = false;
        hasPrevErr = false;
        lockHasPrev = false;
        dYaw = 0.0f;
        bearingStep = 0.0;
        lockBearingStep = 0.0;
        targetStep = 0.0;

        Location loc = flying.getLocation();
        if (flying.hasPositionChanged()) {
            px = loc.getX();
            pz = loc.getZ();
            havePos = true;
        }
        gapMs = lastFlyMs == 0L ? 50L : now - lastFlyMs;
        lastFlyMs = now;
        if (flying.hasRotationChanged()) {
            float newYaw = loc.getYaw();
            if (haveRot) {
                dYaw = (float) wrap((double) newYaw - (double) yaw);
                rotated = true;
            }
            yaw = newYaw;
            haveRot = true;
        }
        if (!havePos || !haveRot) return;
        if (gapMs < MIN_GAP_MS || gapMs > MAX_GAP_MS) {
            clearTarget();
            return;
        }
        if (targetId < 0 || now - lastAttackMs > TARGET_MS) {
            clearTarget();
            return;
        }
        PacketEntity entity = player.compensatedEntities.entityMap.get(targetId);
        if (entity == null) {
            clearTarget();
            return;
        }

        double tx = entity.trackedServerPosition.getPos().getX();
        double tz = entity.trackedServerPosition.getPos().getZ();
        for (int k = HYP - 1; k > 0; k--) {
            histX[k] = histX[k - 1];
            histZ[k] = histZ[k - 1];
        }
        histX[0] = tx;
        histZ[0] = tz;
        if (histN < HYP) {
            histN++;
        }
        for (int k = 0; k < HYP; k++) {
            int idx = Math.min(k, histN - 1);
            hyps[k].update(histX[idx], histZ[idx], px, pz, yaw);
        }
        Hyp h0 = hyps[0];
        dist = h0.dist;
        targetStep = h0.step;
        if (!h0.ok) return;

        for (int k = 0; k < HYP; k++) {
            Hyp h = hyps[k];
            if (!h.ok) continue;
            double a = Math.abs(h.err);
            h.ema = h.haveEma ? EMA_KEEP * h.ema + (1.0 - EMA_KEEP) * a : a;
            h.haveEma = true;
        }
        int b = hyps[best].ok && hyps[best].haveEma ? best : 0;
        for (int k = 0; k < HYP; k++) {
            if (hyps[k].ok && hyps[k].haveEma && hyps[k].ema < SWITCH_RATIO * hyps[b].ema) {
                b = k;
            }
        }
        best = b;

        err = h0.err;
        prevErr = h0.prevErr;
        hasPrevErr = h0.hasPrev;
        bearingStep = h0.bearingStep;
        Hyp hb = hyps[b];
        lockErr = hb.err;
        lockPrevErr = hb.prevErr;
        lockHasPrev = hb.hasPrev;
        lockBearingStep = hb.bearingStep;
        switched = switchPending;
        switchPending = false;
        valid = true;
    }

    private void clearTarget() {
        for (int k = 0; k < HYP; k++) {
            hyps[k].clear();
        }
        histN = 0;
        best = 0;
    }
}
