package ac.grim.grimac.checks.impl.combat;

/**
 * Pure geometry for the honeypot bot (no Minecraft classes, so it can be unit tested on its own).
 * Minecraft convention: yaw 0 looks towards +Z, yaw 90 towards -X, pitch > 0 looks down.
 */
public final class HoneypotMath {
    private HoneypotMath() {
    }

    /** X component of the horizontal forward vector for a yaw in degrees. */
    public static double forwardX(float yaw) {
        return -Math.sin(Math.toRadians(yaw));
    }

    /** Z component of the horizontal forward vector for a yaw in degrees. */
    public static double forwardZ(float yaw) {
        return Math.cos(Math.toRadians(yaw));
    }

    /**
     * Angle in degrees between the look direction (yaw, pitch) of an eye at (ex, ey, ez) and the point (tx, ty, tz).
     * 0 = looking straight at the point, 180 = looking directly away from it.
     */
    public static double angleToPoint(double ex, double ey, double ez, float yaw, float pitch,
                                      double tx, double ty, double tz) {
        double dx = tx - ex;
        double dy = ty - ey;
        double dz = tz - ez;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0E-6) return 0.0; // standing inside it: cannot be "looking away"

        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double lx = -Math.cos(pitchRad) * Math.sin(yawRad);
        double ly = -Math.sin(pitchRad);
        double lz = Math.cos(pitchRad) * Math.cos(yawRad);

        double dot = (lx * dx + ly * dy + lz * dz) / length;
        dot = Math.max(-1.0, Math.min(1.0, dot));
        return Math.toDegrees(Math.acos(dot));
    }

    /** Smallest angle over every (eye position / rotation) pair of the given histories. */
    public static double minAngle(double[][] eyes, float[][] rotations, double[][] targets) {
        double best = 180.0;
        for (double[] eye : eyes) {
            for (float[] rot : rotations) {
                for (double[] target : targets) {
                    double angle = angleToPoint(eye[0], eye[1], eye[2], rot[0], rot[1], target[0], target[1], target[2]);
                    if (angle < best) best = angle;
                }
            }
        }
        return best;
    }
}
