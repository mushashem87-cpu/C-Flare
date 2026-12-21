package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.utils.math.StatMath;

/**
 * Exact "there and back" detector for silent rotations (pure math, no Minecraft imports).
 * <p>
 * Silent aura / auto-mace modules show the server a rotation towards the target for 1-3 ticks (the attack is sent in
 * between) while the real camera never moved, so the next packet is the ORIGINAL rotation again. {@code AimSilent}
 * recognises the shape with a tolerance of 1.5-2.5 degrees. This class asks for the property a hand cannot reproduce:
 * the return lands on the same mouse count in BOTH axes (error far below one mouse step), the excursion is large, the
 * displaced interval is at most {@link #MAX_HOLD} ticks and an attack happened inside it.
 */
public final class SnapBackExact {
    public static final double MIN_EXCURSION_DEG = 5.0;
    public static final int MAX_HOLD = 3;
    /** Upper bound of the return tolerance (degrees); below one mouse count at the default sensitivity (0.15). */
    public static final double MAX_TOL_DEG = 0.04;
    public static final double MIN_TOL_DEG = 0.003;

    private SnapBackExact() {
    }

    /** Return tolerance for a player whose mouse step is known (0 / negative = unknown). */
    public static double toleranceFor(double stepDeg) {
        if (stepDeg < 1.0E-3) return 0.02;
        return StatMath.clamp(0.45 * stepDeg, MIN_TOL_DEG, MAX_TOL_DEG);
    }

    /**
     * @param yaw         tick aligned yaw history, oldest first, n entries
     * @param pitch       tick aligned pitch history
     * @param attackIndex index of the last tick packet that arrived BEFORE the attack packet
     * @return hold length (1..MAX_HOLD) of the displaced interval, or 0 if there is no exact snap back around the attack
     */
    public static int find(double[] yaw, double[] pitch, int n, int attackIndex, double tol) {
        for (int hold = 1; hold <= MAX_HOLD; hold++) {
            for (int s = 1; s + hold < n; s++) {
                int origin = s - 1;
                int ret = s + hold;
                // the attack must arrive after the origin packet and before the returning packet
                if (attackIndex < origin || attackIndex > ret - 1) continue;
                if (!exactReturn(yaw, pitch, origin, ret, tol)) continue;
                boolean displaced = true;
                for (int j = s; j < s + hold; j++) {
                    if (distance(yaw, pitch, j, origin) < MIN_EXCURSION_DEG) {
                        displaced = false;
                        break;
                    }
                }
                if (displaced) return hold;
            }
        }
        return 0;
    }

    private static boolean exactReturn(double[] yaw, double[] pitch, int origin, int ret, double tol) {
        return Math.abs(StatMath.wrap180(yaw[ret] - yaw[origin])) <= tol && Math.abs(pitch[ret] - pitch[origin]) <= tol;
    }

    private static double distance(double[] yaw, double[] pitch, int a, int b) {
        return Math.hypot(StatMath.wrap180(yaw[a] - yaw[b]), pitch[a] - pitch[b]);
    }
}
