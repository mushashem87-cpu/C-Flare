package ac.grim.grimac.checks.impl.aim;

/** Pure maths for the silent rotation detector (no Minecraft classes, unit tested on its own). */
public final class SnapBackMath {
    private SnapBackMath() {
    }

    /** Wraps an angle difference into [-180, 180). */
    public static float wrap(float degrees) {
        float d = degrees % 360.0f;
        if (d >= 180.0f) d -= 360.0f;
        if (d < -180.0f) d += 360.0f;
        return d;
    }

    /**
     * Angular distance between two (yaw, pitch) pairs in degrees.
     */
    public static double angularDistance(float yawA, float pitchA, float yawB, float pitchB) {
        double dy = wrap(yawA - yawB);
        double dp = pitchA - pitchB;
        return Math.sqrt(dy * dy + dp * dp);
    }

    /**
     * True when two consecutive rotation deltas form a "there and back" movement: a big turn followed by an equally
     * big turn the other way, ending where it started. That is what a silent rotation (rotation set for one action,
     * camera restored afterwards) looks like on the wire.
     */
    public static boolean isThereAndBack(float firstDelta, float secondDelta, float minSpike, float tolerance) {
        float a = wrap(firstDelta);
        float b = wrap(secondDelta);
        return Math.abs(a) >= minSpike && Math.abs(b) >= minSpike && Math.abs(wrap(a + b)) <= tolerance;
    }

    /**
     * Multi-tick silent rotation ("snap away, hold for 1-3 ticks while acting, snap back to origin").
     *
     * @param deltas      ring buffer ordered oldest -> newest; length >= span
     * @param span        number of ticks between departure and return (2 or 3)
     * @param minSpike    minimum departure AND return magnitude (degrees)
     * @param maxHold     maximum allowed movement on each intermediate tick (degrees)
     * @param tolerance   maximum allowed net offset after returning (degrees)
     */
    public static boolean isMultiTickReturn(float[] deltas, int span, float minSpike, float maxHold, float tolerance) {
        if (deltas == null || span < 2 || deltas.length < span) return false;
        int end = deltas.length - 1;
        int start = end - span + 1;

        float depart = wrap(deltas[start]);
        float ret = wrap(deltas[end]);
        if (Math.abs(depart) < minSpike || Math.abs(ret) < minSpike) return false;
        if (Math.signum(depart) == Math.signum(ret)) return false;

        float sum = depart + ret;
        for (int i = start + 1; i < end; i++) {
            float mid = wrap(deltas[i]);
            if (Math.abs(mid) > maxHold) return false;
            sum += mid;
        }
        return Math.abs(wrap(sum)) <= tolerance;
    }

    /**
     * Same idea as {@link #isMultiTickReturn} but on the (yaw, pitch) vector, so a diagonal snap counts and a
     * coincidence on only one axis does not. span = samples from departure to return (2..4).
     */
    public static boolean isVectorReturn(float[] yaw, float[] pitch, int span, float minSpike, float maxHold,
                                         float tolerance) {
        if (span < 2 || yaw.length < span || pitch.length < span) return false;
        int end = yaw.length - 1;
        int start = end - span + 1;
        if (Math.hypot(wrap(yaw[start]), pitch[start]) < minSpike
                || Math.hypot(wrap(yaw[end]), pitch[end]) < minSpike) return false;

        float sumYaw = wrap(yaw[start]) + wrap(yaw[end]);
        float sumPitch = pitch[start] + pitch[end];
        for (int i = start + 1; i < end; i++) {
            if (Math.hypot(wrap(yaw[i]), pitch[i]) > maxHold) return false;
            sumYaw += wrap(yaw[i]);
            sumPitch += pitch[i];
        }
        return Math.hypot(wrap(sumYaw), sumPitch) <= tolerance;
    }
}
