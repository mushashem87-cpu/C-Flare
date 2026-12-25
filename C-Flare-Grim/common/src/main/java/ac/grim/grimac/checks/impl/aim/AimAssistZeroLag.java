package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/** Same-tick target-motion/rotation correlation. Experimental and alert-only. */
@CheckData(name = "AimAssistZeroLag", stableKey = "cflare.aim.zero_lag",
        description = "Same-tick correlation between strafing target movement and player rotation", experimental = true, decay = 0.02)
public final class AimAssistZeroLag extends Check implements PreViaPacketReceiveListener {
    private static final int WINDOW = 32;
    private static final double KEEP = 0.95;
    private static final double MIN_TARGET_STEP = 0.025;
    private final AimTargetView view = new AimTargetView();
    private final AimEwmaBuffer scorer = new AimEwmaBuffer(0.35, 0.76, 0.28, 1.7, 0.28, 4);
    private final double[] x = new double[WINDOW];
    private final double[] y = new double[WINDOW];
    private int cursor, count;
    private double meanX, meanY, varX, varY, covariance;
    private int exemptTicks;

    public AimAssistZeroLag(GrimPlayer player) { super(player); }

    @Override public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            if (!isEnabled()) return;
            if (AimExempt.isExempt(player)) { exemptTicks = 4; reset(); return; }
            if (exemptTicks > 0) { exemptTicks--; reset(); return; }
            if (!player.checkManager.getPrePredictionCheck(AimCombat.class).attackedWithin(1500L)) {
                scorer.push(0.0); resetWindowOnly(); return;
            }
            view.onFlying(new WrapperPlayClientPlayerFlying(event), player, System.currentTimeMillis());
            if (!view.valid || view.switched || view.gapMs < 5L || view.gapMs > 200L
                    || view.dist < 1.0 || view.dist > 6.0 || view.targetStep < MIN_TARGET_STEP) {
                scorer.push(0.0); return;
            }
            // Both values are from this packet/tick: no delayed target prediction is applied.
            double targetYawStep = view.bearingStep;
            double playerYawStep = view.dYaw;
            if (!view.rotated || Math.abs(targetYawStep) < 0.08 || Math.abs(playerYawStep) < 0.08) {
                scorer.push(0.0); return;
            }
            add(targetYawStep, playerYawStep);
            if (count < 12) return;
            double denom = Math.sqrt(Math.max(1.0e-9, varX * varY));
            double corr = Math.max(-1.0, Math.min(1.0, covariance / denom));
            double slope = covariance / Math.max(1.0e-9, varX);
            double fit = Math.max(0.0, 1.0 - Math.abs(slope - 1.0) / 1.5);
            double score = Math.max(0.0, corr) * fit;
            if (scorer.push(score) && corr > 0.88 && fit > 0.55) {
                flagAndAlert(String.format(java.util.Locale.US, "sameTickCorr=%.2f fit=%.2f", corr, fit));
            }
            return;
        }
        int id = -1;
        if (type == PacketType.Play.Client.ATTACK) id = new WrapperPlayClientAttack(event).getEntityId();
        else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) id = interact.getEntityId();
        }
        if (id > 0 && id != player.entityID) view.onAttack(id, System.currentTimeMillis());
    }

    private void add(double a, double b) {
        double oldX = x[cursor], oldY = y[cursor];
        if (count == WINDOW) {
            meanX = KEEP * meanX + (1.0 - KEEP) * a;
            meanY = KEEP * meanY + (1.0 - KEEP) * b;
            varX = KEEP * varX + (1.0 - KEEP) * (a - meanX) * (a - meanX);
            varY = KEEP * varY + (1.0 - KEEP) * (b - meanY) * (b - meanY);
            covariance = KEEP * covariance + (1.0 - KEEP) * (a - meanX) * (b - meanY);
        } else {
            double dx = a - meanX, dy = b - meanY;
            meanX += dx / (count + 1); meanY += dy / (count + 1);
            varX += dx * (a - meanX); varY += dy * (b - meanY);
            covariance += dx * (b - meanY); count++;
        }
        x[cursor] = a; y[cursor] = b; cursor = (cursor + 1) % WINDOW;
        if (count == WINDOW && (oldX != 0.0 || oldY != 0.0)) {
            // Bounded decayed statistics avoid allocations and retain long memory.
            varX = Math.max(varX, 1.0e-8); varY = Math.max(varY, 1.0e-8);
        }
    }
    private void resetWindowOnly() { cursor = 0; count = 0; meanX = meanY = varX = varY = covariance = 0.0; }
    private void reset() { resetWindowOnly(); scorer.push(0.0); }
}
