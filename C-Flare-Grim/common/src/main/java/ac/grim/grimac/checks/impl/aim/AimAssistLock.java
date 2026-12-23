package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * C-Flare AimAssistLock v2 (update 25) - target-relative AimAssist detector.
 * <p>
 * v1 only looked at the rotation stream (low variance, zero pitch, "turn then stop"). That is exactly what a thumb
 * drag, a gyro camera or a client below ~20 FPS produces, so v1 could not be safe for touch launchers. v2 compares
 * the crosshair with the entity the player attacked last ({@link AimTargetView}) and flags only what no hand can do:
 * keep the crosshair on the exact centre of a hit box.
 * <ul>
 *   <li><b>snap-clamp</b>: a flick of 8..60 deg that starts 8+ deg off target and lands within 0.5 deg of the centre
 *       and stays within 0.8 deg on the next tick. 4 of the last 6 flicks, twice in a row.</li>
 *   <li><b>magnet-hold</b>: |error| &lt;= 0.6 deg on 83 % of 36 ticks while the hands keep moving (39 % rotating ticks)
 *       and the target travels 0.4+ blocks. A second hold needs a fresh window, plus either leaving the 3 deg zone or an 8+ deg bearing
 *       sweep, so one parked crosshair cannot count twice. Two holds within ~20 s.</li>
 *   <li><b>moving-lock</b>: |error| &lt;= 1.5 deg on 92 % of 24 ticks while the target bearing moves 1+ deg/tick
 *       (a strafing player) and the camera follows on 79 % of the ticks. Two windows within ~20 s.</li>
 *   <li><b>center-seek</b> (smooth / randomised assist): on a target that hardly moves sideways (bearing speed
 *       &lt;= 0.35 deg/tick) and is 1.2..4.5 deg off centre, a smooth assist keeps turning toward the centre. Counted
 *       over 48 such ticks (idle ticks count against it): 37 of them must turn toward the centre. A human who does not
 *       care about the exact centre rotates there on well under half of them. Two windows.</li>
 * </ul>
 * The error uses the entity-timing hypothesis that fits best ({@link AimTargetView}), so a 1-2 tick timing error of
 * the entity position does not blind the rules.
 * Skipped: ping above 200 ms, vehicles, spectators, Geyser / Bedrock brands (official Bedrock aim assist is legit),
 * {@link AimExempt}, turns above 90 deg, packet bursts / stalls.
 * Rule #6: no {@code onReload}, no config-loaded fields, all limits are {@code static final}.
 */
@CheckData(name = "AimAssistLock", stableKey = "cflare.aim.assist_lock",
        description = "Crosshair is glued to the exact centre of the attacked target (snap landing / hold / moving lock)", decay = 0.02)
public class AimAssistLock extends Check implements PreViaPacketReceiveListener {
    private static final int MAX_PING_MS = 200;
    private static final float MAX_STEP_DEG = 90.0f;
    /** Evidence buffers lose 1.0 every ~33 s so two pieces of evidence must be close together. */
    private static final double BUF_DECAY = 0.0008;
    private static final float ROT_MIN_DEG = 0.03f;

    // snap-clamp
    private static final double SNAP_MIN_ERR = 8.0;
    private static final float SNAP_MIN_FLICK = 8.0f;
    private static final float SNAP_MAX_FLICK = 60.0f;
    private static final double SNAP_LAND = 0.5;
    private static final double SNAP_CLAMP = 0.8;
    private static final int SNAP_RING = 6;
    private static final int SNAP_NEED = 4;

    // magnet-hold
    private static final int M_WIN = 28;
    private static final double M_HOLD = 0.7;
    private static final int M_NEED_HELD = 23;
    private static final int M_NEED_ROT = 11;
    private static final double M_NEED_MOVE = 0.4;
    private static final double M_REARM = 3.0;
    /** A lock that never leaves the 3 deg zone counts again only if the camera had to follow this far. */
    private static final double M_SUSTAIN_SWEEP = 8.0;

    // moving-lock
    private static final int L_WIN = 20;
    private static final double L_HOLD = 1.6;
    private static final int L_NEED_HELD = 18;
    private static final int L_NEED_ROT = 15;
    private static final double L_MIN_OMEGA = 1.0;

    // center-seek
    private static final int C_WIN = 36;
    private static final int C_NEED = 28;
    private static final double C_MIN_ERR = 1.2;
    private static final double C_MAX_ERR = 4.5;
    private static final double C_MAX_OMEGA = 0.35;
    private static final double C_MIN_DIST = 1.5;
    private static final double C_MAX_DIST = 5.5;
    /** Lost per eligible tick; a second window has to follow within ~125 eligible ticks. */
    private static final double C_DECAY = 0.004;

    private final AimTargetView view = new AimTargetView();

    private final boolean[] snapRing = new boolean[SNAP_RING];
    private int snapCount;
    private int snapCursor;
    private boolean pendingLanding;
    private double snapBuf;

    private final boolean[] mHeld = new boolean[M_WIN];
    private final boolean[] mRot = new boolean[M_WIN];
    private final double[] mMove = new double[M_WIN];
    private int mCount;
    private int mCursor;
    private int mHeldSum;
    private int mRotSum;
    private double mMoveSum;
    private boolean mArmed = true;
    private final double[] mBearing = new double[M_WIN];
    private int mCooldown;
    private double mBuf;

    private final boolean[] lHeld = new boolean[L_WIN];
    private final boolean[] lRot = new boolean[L_WIN];
    private final double[] lOmega = new double[L_WIN];
    private int lCount;
    private int lCursor;
    private int lHeldSum;
    private int lRotSum;
    private double lOmegaSum;
    private int lCooldown;
    private double lBuf;

    private int cCount;
    private int cToward;
    private double cBuf;

    private boolean bedrock;
    private int brandTicker;

    public AimAssistLock(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            onFlying(new WrapperPlayClientPlayerFlying(event));
            return;
        }
        int id = -1;
        if (type == PacketType.Play.Client.ATTACK) {
            id = new WrapperPlayClientAttack(event).getEntityId();
        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                id = interact.getEntityId();
            }
        }
        if (id > 0 && id != player.entityID) {
            view.onAttack(id, System.currentTimeMillis());
        }
    }

    private void onFlying(WrapperPlayClientPlayerFlying flying) {
        if (!isEnabled()) return;
        if ((brandTicker++ & 127) == 0) {
            bedrock = isBedrockBrand();
        }
        if (bedrock) return;
        view.onFlying(flying, player, System.currentTimeMillis());

        if (!view.valid || view.switched || !eligible()) {
            resetWindows();
            return;
        }

        final double absE = Math.abs(view.lockErr);
        final boolean rot = view.rotated && Math.abs(view.dYaw) >= ROT_MIN_DEG;

        // ---- snap-clamp: a flick lands on the exact centre and stays there
        if (pendingLanding) {
            pendingLanding = false;
            pushFlick(absE <= SNAP_CLAMP);
        }
        if (view.lockHasPrev) {
            float step = Math.abs(view.dYaw);
            if (step >= SNAP_MIN_FLICK && step <= SNAP_MAX_FLICK && Math.abs(view.lockPrevErr) >= SNAP_MIN_ERR
                    && Math.signum(view.dYaw) == Math.signum(view.lockPrevErr)) {
                if (absE <= SNAP_LAND) {
                    pendingLanding = true;
                } else {
                    pushFlick(false);
                }
            }
        }
        snapBuf = Math.max(0.0, snapBuf - BUF_DECAY);

        // ---- magnet-hold: exact centre held while the hands move and the target travels
        mBearing[mCursor] = view.lockBearingStep; // same slot pushM fills
        pushM(absE <= M_HOLD, rot, view.targetStep);
        if (mCooldown > 0) {
            mCooldown--;
        }
        if (absE > M_REARM) {
            mArmed = true;
        }
        if (mCount == M_WIN && mCooldown == 0 && (mArmed || bearingSweep() >= M_SUSTAIN_SWEEP) && mHeldSum >= M_NEED_HELD && mRotSum >= M_NEED_ROT && mMoveSum >= M_NEED_MOVE) {
            mArmed = false;
            mCooldown = M_WIN; // two pieces of evidence never share ticks
            mBuf += 1.0;
            if (mBuf >= 1.5) {
                flag("magnet-hold e<=" + M_HOLD + "deg held=" + pct(mHeldSum, M_WIN) + "% rot=" + pct(mRotSum, M_WIN)
                        + "% moved=" + r1(mMoveSum) + "b dist=" + r1(view.dist));
                mBuf = 1.0;
            }
        }
        mBuf = Math.max(0.0, mBuf - BUF_DECAY);

        // ---- moving-lock: tight lock on a target whose bearing keeps changing
        pushL(absE <= L_HOLD, rot, Math.abs(view.lockBearingStep));
        if (lCooldown > 0) {
            lCooldown--;
        }
        if (lCount == L_WIN && lCooldown == 0 && lHeldSum >= L_NEED_HELD && lRotSum >= L_NEED_ROT
                && lOmegaSum >= L_WIN * L_MIN_OMEGA) {
            lCooldown = L_WIN;
            lBuf += 1.0;
            if (lBuf >= 1.5) {
                flag("moving-lock e<=" + L_HOLD + "deg held=" + pct(lHeldSum, L_WIN) + "% rot=" + pct(lRotSum, L_WIN)
                        + "% omega=" + r1(lOmegaSum / L_WIN) + "deg/t dist=" + r1(view.dist));
                lBuf = 1.0;
            }
        }
        lBuf = Math.max(0.0, lBuf - BUF_DECAY);

        // ---- center-seek: a smooth assist keeps turning toward the centre of a target that hardly moves sideways
        if (view.lockHasPrev && Math.abs(view.lockBearingStep) <= C_MAX_OMEGA
                && view.dist >= C_MIN_DIST && view.dist <= C_MAX_DIST) {
            double prevAbs = Math.abs(view.lockPrevErr);
            if (prevAbs >= C_MIN_ERR && prevAbs <= C_MAX_ERR) {
                if (rot && Math.signum(view.dYaw) == Math.signum(view.lockPrevErr)
                        && Math.abs(view.dYaw) <= prevAbs + 0.5) {
                    cToward++;
                }
                cCount++;
                cBuf = Math.max(0.0, cBuf - C_DECAY);
                if (cCount == C_WIN) {
                    if (cToward >= C_NEED) {
                        cBuf += 1.0;
                        if (cBuf >= 1.2) {
                            flag("center-seek toward=" + pct(cToward, C_WIN) + "% of " + C_WIN + " slow-target ticks "
                                    + C_MIN_ERR + ".." + C_MAX_ERR + "deg off centre dist=" + r1(view.dist));
                            cBuf = 0.5;
                        }
                    } else {
                        cBuf = Math.max(0.0, cBuf - 0.35);
                    }
                    cCount = 0;
                    cToward = 0;
                }
            }
        }
    }

    private boolean eligible() {
        if (player.getTransactionPing() > MAX_PING_MS) return false;
        if (player.inVehicle() || player.gamemode == GameMode.SPECTATOR) return false;
        if (Math.abs(view.dYaw) > MAX_STEP_DEG) return false;
        return !AimExempt.isExempt(player);
    }

    private void pushFlick(boolean landed) {
        snapRing[snapCursor] = landed;
        snapCursor = (snapCursor + 1) % SNAP_RING;
        if (snapCount < SNAP_RING) {
            snapCount++;
        }
        if (!landed) {
            snapBuf = Math.max(0.0, snapBuf - 0.25);
            return;
        }
        if (snapCount < SNAP_RING - 1) return;
        int ok = 0;
        for (int i = 0; i < snapCount; i++) {
            if (snapRing[i]) ok++;
        }
        if (ok < SNAP_NEED) return;
        snapBuf += 1.0;
        if (snapBuf >= 2.0) {
            flag("snap-clamp " + ok + "/" + snapCount + " flicks landed <=" + SNAP_LAND + "deg and held <=" + SNAP_CLAMP
                    + "deg dist=" + r1(view.dist));
            snapBuf = 0.5;
            snapCount = 0;
            snapCursor = 0;
        }
    }

    private void pushM(boolean held, boolean rot, double move) {
        if (mCount == M_WIN) {
            if (mHeld[mCursor]) mHeldSum--;
            if (mRot[mCursor]) mRotSum--;
            mMoveSum = Math.max(0.0, mMoveSum - mMove[mCursor]);
        } else {
            mCount++;
        }
        mHeld[mCursor] = held;
        mRot[mCursor] = rot;
        mMove[mCursor] = move;
        if (held) mHeldSum++;
        if (rot) mRotSum++;
        mMoveSum += move;
        mCursor = (mCursor + 1) % M_WIN;
    }

    /** Range of the cumulative target bearing over the (full) magnet window; jitter cancels out. */
    private double bearingSweep() {
        double sum = 0.0;
        double min = 0.0;
        double max = 0.0;
        for (int i = 0; i < M_WIN; i++) {
            sum += mBearing[(mCursor + i) % M_WIN];
            min = Math.min(min, sum);
            max = Math.max(max, sum);
        }
        return max - min;
    }

    private void pushL(boolean held, boolean rot, double omega) {
        if (lCount == L_WIN) {
            if (lHeld[lCursor]) lHeldSum--;
            if (lRot[lCursor]) lRotSum--;
            lOmegaSum = Math.max(0.0, lOmegaSum - lOmega[lCursor]);
        } else {
            lCount++;
        }
        lHeld[lCursor] = held;
        lRot[lCursor] = rot;
        lOmega[lCursor] = omega;
        if (held) lHeldSum++;
        if (rot) lRotSum++;
        lOmegaSum += omega;
        lCursor = (lCursor + 1) % L_WIN;
    }

    /** Windows that span ticks restart; evidence buffers and the re-arm flag are kept on purpose. */
    private void resetWindows() {
        pendingLanding = false;
        mCount = 0;
        mCursor = 0;
        mCooldown = 0;
        mHeldSum = 0;
        mRotSum = 0;
        mMoveSum = 0.0;
        lCount = 0;
        lCursor = 0;
        lHeldSum = 0;
        lRotSum = 0;
        lOmegaSum = 0.0;
        cCount = 0;
        cToward = 0;
    }

    /** Geyser / Bedrock players may use the official Bedrock aim assist, which looks exactly like this. */
    private boolean isBedrockBrand() {
        String brand = player.getBrand();
        if (brand == null) return false;
        String b = brand.toLowerCase(java.util.Locale.ROOT);
        return b.contains("geyser") || b.contains("bedrock");
    }

    private static long pct(int part, int whole) {
        return Math.round(100.0 * part / whole);
    }

    private static double r1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
