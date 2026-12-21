package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.jetbrains.annotations.NotNull;

/**
 * C-Flare TriggerBot detector v2 (update 25).
 * <p>
 * Combines robotic inter-attack timing with a <b>no-miss swing requirement</b>:
 * a legit human spamming fast taps or jitter-clicking swings at air between hits,
 * whereas a TriggerBot only dispatches an attack packet when the crosshair is inside
 * a real entity's hitbox.
 * <ul>
 *   <li><b>cooldown-lock</b>: 1.21 weapon-cooldown rhythm ({@code 420..1250 ms}, {@code std <= 13 ms}, {@code range <= 40 ms}).</li>
 *   <li><b>rapid-trigger</b>: rapid hits ({@code 70..260 ms}, {@code std <= 9 ms}, {@code range <= 28 ms})
 *       with near-zero missed swings ({@code missedSwings <= 1} across the window).</li>
 *   <li><b>no-miss-switch</b>: hitting across different targets repeatedly with {@code 0} missed swings
 *       and tight timing consistency ({@code std <= 20 ms}).</li>
 * </ul>
 * Skips high-ping players ({@code > 200 ms}) to avoid packet-buffering false positives.
 */
@CheckData(name = "TriggerBot", stableKey = "cflare.combat.triggerbot",
        description = "Attacks fire automatically on target with robotic timing and zero missed swings", decay = 0.025)
public class TriggerBot extends Check implements PreViaPacketReceiveListener {
    private static final int WINDOW = 7;
    private static final int MAX_PING_MS = 200;
    private static final long RESET_GAP_MS = 2800L;

    private final long[] deltas = new long[WINDOW];
    private int count = 0;
    private int cursor = 0;
    private long lastHitMs = 0L;
    private long lastSwingMs = 0L;
    private int swingsSinceLastHit = 0;
    private int missedInWindow = 0;
    private int switchesInWindow = 0;
    private int lastTargetId = -1;
    private double buffer = 0.0;

    public TriggerBot(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();

        // Track arm swings to measure missed-swing ratio (air swings between hits)
        if (type == PacketType.Play.Client.ANIMATION) {
            long now = System.currentTimeMillis();
            if (now - lastHitMs > 75L && now - lastSwingMs > 30L) {
                swingsSinceLastHit++;
            }
            lastSwingMs = now;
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
        if (targetId <= 0 || targetId == player.entityID) return;

        // Protect high-ping players from burst/jitter false positives
        if (player.getTransactionPing() > MAX_PING_MS) {
            buffer = Math.max(0.0, buffer - 0.25);
            swingsSinceLastHit = 0;
            return;
        }

        long now = System.currentTimeMillis();
        if (lastHitMs == 0L || now - lastHitMs > RESET_GAP_MS) {
            lastHitMs = now;
            lastTargetId = targetId;
            count = 0;
            cursor = 0;
            swingsSinceLastHit = 0;
            missedInWindow = 0;
            switchesInWindow = 0;
            return;
        }

        long dt = now - lastHitMs;
        lastHitMs = now;
        boolean switched = (targetId != lastTargetId);
        lastTargetId = targetId;

        int missedBeforeHit = Math.max(0, swingsSinceLastHit - 1);
        swingsSinceLastHit = 0;
        if (switched) switchesInWindow++;
        missedInWindow += missedBeforeHit;

        if (dt < 45L || dt > 1400L) return;

        deltas[cursor] = dt;
        cursor = (cursor + 1) % WINDOW;
        if (count < WINDOW) count++;

        if (count < WINDOW) return;

        double sum = 0.0;
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        for (int i = 0; i < WINDOW; i++) {
            long d = deltas[i];
            sum += d;
            if (d < min) min = d;
            if (d > max) max = d;
        }
        double mean = sum / WINDOW;
        double var = 0.0;
        for (int i = 0; i < WINDOW; i++) {
            double diff = deltas[i] - mean;
            var += diff * diff;
        }
        double std = Math.sqrt(var / WINDOW);
        long range = max - min;

        boolean cooldownBot = mean >= 420.0 && mean <= 1250.0 && std <= 13.0 && range <= 40L;
        boolean rapidBot = mean >= 70.0 && mean < 260.0 && std <= 9.0 && range <= 28L && missedInWindow <= 1;
        boolean noMissSwitch = switchesInWindow >= 2 && missedInWindow == 0 && std <= 20.0 && mean <= 1150.0;

        // Reset sliding counters for the next evaluation cycle
        int evalMissed = missedInWindow;
        int evalSwitches = switchesInWindow;
        if (cursor == 0) {
            missedInWindow = 0;
            switchesInWindow = 0;
        }

        if (cooldownBot || rapidBot || noMissSwitch) {
            buffer += (evalMissed == 0 ? 1.15 : 0.9);
            if (buffer >= 2.0) {
                String mode = cooldownBot ? "cooldown-lock" : (rapidBot ? "rapid-trigger" : "no-miss-switch");
                flag(mode + " mean=" + Math.round(mean) + "ms std=" + Math.round(std * 10.0) / 10.0
                        + "ms rng=" + range + "ms miss=" + evalMissed + " sw=" + evalSwitches);
                buffer = 0.65;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.35);
        }
    }
}
