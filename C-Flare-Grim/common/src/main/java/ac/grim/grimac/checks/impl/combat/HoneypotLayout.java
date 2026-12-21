package ac.grim.grimac.checks.impl.combat;

import java.util.Random;

/**
 * Randomised layout of the honeypot bots (pure geometry, no Minecraft classes).
 * <p>
 * The old layout was the same on every server and every spawn (180 / 255 / 105 degrees, fixed distance factors), so a
 * cheat author who read it once could blacklist those exact spots. A layout is now drawn per spawn with these
 * invariants (they are what the tests assert, and what keeps a legit player from ever seeing / aiming at a bot):
 * <ul>
 *     <li>every bot is at least {@link #MIN_OFFSET} degrees away from the view direction, so even with the sway it
 *     stays outside the horizontal field of view of any vanilla FOV setting;</li>
 *     <li>two bots are at least {@link #MIN_SEPARATION} degrees apart, so one wide flick never covers two of them;</li>
 *     <li>distance factors in [0.8, 1.3], heights in [0.2, 0.9], sway amplitude in [10, 20] degrees.</li>
 * </ul>
 */
public final class HoneypotLayout {
    public static final double MIN_OFFSET = 105.0;
    public static final double MAX_OFFSET = 255.0;
    public static final double MIN_SEPARATION = 45.0;
    public static final double MAX_SWAY = 20.0;

    public final int count;
    /** Yaw offset from the view direction in degrees, always inside [MIN_OFFSET, MAX_OFFSET]. */
    public final double[] yawOffset;
    public final double[] distFactor;
    public final double[] swayPhase;
    public final double[] swayAmp;
    /** Height of the bot's feet above the player's feet. */
    public final double[] height;

    private HoneypotLayout(int count) {
        this.count = count;
        this.yawOffset = new double[count];
        this.distFactor = new double[count];
        this.swayPhase = new double[count];
        this.swayAmp = new double[count];
        this.height = new double[count];
    }

    public static HoneypotLayout random(int count, Random rnd) {
        int n = Math.max(1, Math.min(3, count));
        // Rejection sampling over the WHOLE layout. Placing bot i greedily can paint the later bots into a corner
        // (three bots with 45 degrees separation in a 150 degree arc), so a failed placement restarts the layout.
        for (int outer = 0; outer < 48; outer++) {
            HoneypotLayout layout = new HoneypotLayout(n);
            boolean placed = true;
            for (int i = 0; i < n && placed; i++) {
                double offset = 0.0;
                boolean ok = false;
                for (int attempt = 0; attempt < 32 && !ok; attempt++) {
                    offset = MIN_OFFSET + rnd.nextDouble() * (MAX_OFFSET - MIN_OFFSET);
                    ok = true;
                    for (int j = 0; j < i; j++) {
                        if (Math.abs(offset - layout.yawOffset[j]) < MIN_SEPARATION) {
                            ok = false;
                            break;
                        }
                    }
                }
                if (!ok) {
                    placed = false;
                    break;
                }
                layout.yawOffset[i] = offset;
                layout.distFactor[i] = 0.8 + rnd.nextDouble() * 0.5;
                layout.swayPhase[i] = rnd.nextDouble() * Math.PI * 2.0;
                layout.swayAmp[i] = 10.0 + rnd.nextDouble() * 10.0;
                layout.height[i] = 0.2 + rnd.nextDouble() * 0.7;
            }
            if (placed && layout.valid()) return layout;
        }
        return fixed(n, rnd);
    }

    /** Deterministic layout (120 / 180 / 240 degrees) that always satisfies the invariants; only a last resort. */
    public static HoneypotLayout fixed(int count, Random rnd) {
        int n = Math.max(1, Math.min(3, count));
        HoneypotLayout layout = new HoneypotLayout(n);
        for (int i = 0; i < n; i++) {
            layout.yawOffset[i] = 120.0 + 60.0 * i;
            layout.distFactor[i] = 0.8 + rnd.nextDouble() * 0.5;
            layout.swayPhase[i] = rnd.nextDouble() * Math.PI * 2.0;
            layout.swayAmp[i] = 10.0 + rnd.nextDouble() * 10.0;
            layout.height[i] = 0.2 + rnd.nextDouble() * 0.7;
        }
        return layout;
    }

    /** Self check of the invariants (used by tests and as a runtime assertion before a layout is applied). */
    public boolean valid() {
        for (int i = 0; i < count; i++) {
            if (yawOffset[i] < MIN_OFFSET - 1.0E-9 || yawOffset[i] > MAX_OFFSET + 1.0E-9) return false;
            if (swayAmp[i] > MAX_SWAY + 1.0E-9) return false;
            if (distFactor[i] < 0.8 - 1.0E-9 || distFactor[i] > 1.3 + 1.0E-9) return false;
            for (int j = 0; j < i; j++) {
                if (Math.abs(yawOffset[i] - yawOffset[j]) < MIN_SEPARATION - 1.0E-9) return false;
            }
        }
        return true;
    }

    /** Yaw offset of bot i at the given tick including its sway. */
    public double yawAt(int i, long tick) {
        return yawOffset[i] + swayAmp[i] * Math.sin(tick * 0.15 + swayPhase[i]);
    }

    /** Number of ticks of look history that must be compared so a laggy client cannot match two angles by accident. */
    public static int historyTicks(int pingMs, int maxHist) {
        int n = (int) Math.ceil(Math.max(0, pingMs) / 50.0) + 3;
        return Math.max(5, Math.min(maxHist, n));
    }
}
