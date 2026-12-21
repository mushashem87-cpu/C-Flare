package ac.grim.grimac.manager.ban;

/**
 * Strike bookkeeping with decay and ban de-duplication (pure, no Minecraft classes).
 * <p>
 * Before update 21 strikes never expired: three false flags months apart still ended in a permanent ban. Now one strike
 * is forgiven for every {@code decayMs} that passed since the last strike. A ban that was created a few seconds ago
 * (by a Grim punishment group, or by the Shield) is never replaced by a shorter or equal one and never causes a second
 * strike.
 */
public final class StrikeLedger {
    public static final long DEFAULT_DECAY_MS = 14L * 24L * 60L * 60L * 1000L;
    public static final long DEFAULT_DEDUPE_MS = 20_000L;
    public static final long PERMANENT = -1L;

    private StrikeLedger() {
    }

    /** Strikes still counted at {@code nowMs}. decayMs <= 0 disables the decay. */
    public static int effective(int strikes, long lastStrikeMs, long nowMs, long decayMs) {
        if (strikes <= 0) return 0;
        if (decayMs <= 0L || lastStrikeMs <= 0L || nowMs <= lastStrikeMs) return strikes;
        long forgiven = (nowMs - lastStrikeMs) / decayMs;
        return (int) Math.max(0L, strikes - forgiven);
    }

    /**
     * Should a new ban (expiring at {@code newExpiresAt}, PERMANENT = -1) replace the active one?
     * Outside the dedupe window a new ban always replaces (a staff member can still overwrite on purpose);
     * inside it the longer ban wins and an equal one is a duplicate.
     */
    public static boolean replaces(long existingExpiresAt, long existingCreatedAt, long newExpiresAt, long nowMs, long dedupeMs) {
        if (nowMs - existingCreatedAt > dedupeMs) return true;
        if (existingExpiresAt == PERMANENT) return false;
        if (newExpiresAt == PERMANENT) return true;
        return newExpiresAt > existingExpiresAt;
    }

    /** True when a ban created at {@code createdAt} is young enough to count as "this very incident". */
    public static boolean isRecent(long createdAt, long nowMs, long dedupeMs) {
        return nowMs - createdAt <= dedupeMs;
    }
}
