package ac.grim.grimac.checks.impl.combat;

/**
 * Pure combat statistics (no Minecraft / PacketEvents imports, so the shipped code itself is simulated with javac).
 * <p>
 * Everything here works in CLIENT TICKS. The vanilla client acts once per 50 ms tick and TCP keeps the packet order,
 * so "how many tick packets arrived between two events" is exact whatever the ping, lag burst or Nagle delay was.
 * Millisecond arrival times are only used by {@link StallTracker}, whose whole job is to look at arrival times.
 */
public final class CombatMath {
    private CombatMath() {
    }

    // ------------------------------------------------------------------------------------------------------
    // Weapon cooldown lock (TriggerBotA)
    // ------------------------------------------------------------------------------------------------------

    /**
     * Collects {@link #WINDOW} CONSECUTIVE cooldown-gated hits (no miss swing in between, interval within
     * [full - 1, full + 10] ticks) and reports whether (almost) all of them landed on the very same tick offset
     * from the moment the weapon was ready. A bot that waits for the cooldown and fires the first possible tick has
     * share ~ 1.0; a human reaction / rhythm jitter spreads the offsets (even a metronome-like human rarely exceeds
     * 70 % on one offset).
     */
    public static final class CooldownLock {
        public static final int WINDOW = 16;
        private final int[] offsets = new int[WINDOW];
        private int count;
        private int lastMode;
        private double lastShare;

        public void reset() {
            count = 0;
        }

        /**
         * @param dtTicks    client ticks between this attack and the previous attack
         * @param fullTicks  ticks a full strength swing needs with the current weapon
         * @param missSwings swings without an attack between the two attacks
         * @return true when a window of WINDOW hits was just completed and looks automated
         */
        public boolean addHit(int dtTicks, int fullTicks, int missSwings) {
            boolean gated = missSwings == 0 && dtTicks >= fullTicks - 1 && dtTicks <= fullTicks + 10;
            if (!gated) {
                if (missSwings == 0 && dtTicks > fullTicks + 10 && dtTicks <= fullTicks + 25) {
                    // Brief moving/strafe target gap: step back gently instead of wiping the whole window.
                    count = Math.max(0, count - 2);
                } else {
                    count = 0;
                }
                return false;
            }
            offsets[count++] = dtTicks - fullTicks;
            if (count < WINDOW) return false;
            count = 0;

            int[] hist = new int[12]; // offset -1 .. 10
            for (int o : offsets) hist[Math.max(0, Math.min(11, o + 1))]++;
            int best = 0;
            int bestIdx = 0;
            for (int i = 0; i < hist.length; i++) {
                if (hist[i] > best) {
                    best = hist[i];
                    bestIdx = i;
                }
            }
            lastMode = bestIdx - 1;
            lastShare = (double) best / WINDOW;
            return lastShare >= 0.90;
        }

        public int lastMode() {
            return lastMode;
        }

        public double lastShare() {
            return lastShare;
        }
    }

    /** Ticks a full strength swing needs: client condition (ticker + 0.5) / (20 / speed) >= 1. */
    public static int fullStrengthTicks(double attackSpeed) {
        if (!(attackSpeed > 0.05)) return 12;
        return (int) Math.ceil(20.0 / attackSpeed - 0.5 - 1.0E-6);
    }

    // ------------------------------------------------------------------------------------------------------
    // Crosshair entry -> attack reaction (ReactionTime)
    // ------------------------------------------------------------------------------------------------------

    /**
     * Follows ONE target. An "entry" is the first tick of an on-target streak that
     * (a) was preceded within 3 ticks by a tick on which the crosshair was CERTAINLY off the target (so the
     * entry is fresh, the player did not just keep aiming at it), (b) was preceded by at least
     * {@link #SILENCE_TICKS} ticks without any swing (no click train running) and (c) happened at least
     * {@link #READY_TICKS} ticks after the last attack (the weapon was ready, no cooldown wait).
     * The outcome of an entry is the number of ticks until the attack on the target, or -1 when none came
     * within {@link #WINDOW_TICKS} ticks / the crosshair left the target first.
     * <p>
     * An aimbot-triggered attack answers the entry in the same / next tick EVERY time. A human answers after a
     * visual reaction time (>= 3-4 ticks), or not at all when he only swept over the target.
     */
    public static final class ReactionTracker {
        public static final int SILENCE_TICKS = 8;
        public static final int READY_TICKS = 14;
        public static final int WINDOW_TICKS = 10;
        private static final int RING = 16;

        private final int[] outcomes = new int[RING];
        private int outHead;
        private int outSize;

        private boolean prevOnTarget;
        private boolean armed;
        private int armedAge;
        private int silence = 1000;
        private int sinceAttack = 1000;
        private int sinceCertainOff = 1000;

        public void reset() {
            prevOnTarget = false;
            armed = false;
            silence = 1000;
            sinceAttack = 1000;
            sinceCertainOff = 1000;
            outHead = 0;
            outSize = 0;
        }

        public void tick(boolean onTarget, boolean certainOff, boolean swing, boolean attackAny, boolean attackOnTarget) {
            int silencePrev = silence;
            int sinceAttackPrev = sinceAttack;
            int sinceOffPrev = sinceCertainOff;

            silence = swing ? 0 : Math.min(silence + 1, 1000);
            sinceAttack = attackAny ? 0 : Math.min(sinceAttack + 1, 1000);
            sinceCertainOff = certainOff ? 0 : Math.min(sinceCertainOff + 1, 1000);

            boolean streakStart = onTarget && !prevOnTarget;
            prevOnTarget = onTarget;

            if (armed) {
                if (attackOnTarget) {
                    record(armedAge);
                    armed = false;
                } else {
                    armedAge++;
                    if (!onTarget || armedAge > WINDOW_TICKS) {
                        record(-1);
                        armed = false;
                    }
                }
                return;
            }
            if (streakStart && sinceOffPrev <= 2 && silencePrev >= SILENCE_TICKS && sinceAttackPrev >= READY_TICKS) {
                if (attackOnTarget) {
                    record(0);
                } else {
                    armed = true;
                    armedAge = 0;
                }
            }
        }

        private void record(int ticks) {
            outcomes[outHead] = ticks;
            outHead = (outHead + 1) % RING;
            if (outSize < RING) outSize++;
        }

        public int events() {
            return outSize;
        }

        /** Share of the recorded entries that were answered within 1 tick. */
        public double fastShare() {
            if (outSize == 0) return 0.0;
            int fast = 0;
            for (int i = 0; i < outSize; i++) {
                if (outcomes[i] >= 0 && outcomes[i] <= 1) fast++;
            }
            return (double) fast / outSize;
        }

        public boolean automated(int minEvents, double minFast) {
            return outSize >= minEvents && fastShare() >= minFast;
        }

        public void clearOutcomes() {
            outHead = 0;
            outSize = 0;
        }
    }

    // ------------------------------------------------------------------------------------------------------
    // Sprint-reset rhythm (CombatRhythm)
    // ------------------------------------------------------------------------------------------------------

    /**
     * For every attack the offset (in ticks) of the nearest sprint toggle within +-3 ticks, or {@link #NONE}.
     * A human W-tap / S-tap is a motor program with a spread of a tick or more and is skipped on many hits;
     * a macro toggles on (almost) every hit at the SAME offset.
     */
    public static final class RhythmTracker {
        public static final int NONE = 99;
        private static final int RING = 24;
        private final int[] offsets = new int[RING];
        private int head;
        private int size;

        public void add(int offsetOrNone) {
            offsets[head] = offsetOrNone;
            head = (head + 1) % RING;
            if (size < RING) size++;
        }

        public int size() {
            return size;
        }

        public int toggledCount() {
            int c = 0;
            for (int i = 0; i < size; i++) {
                if (offsets[i] != NONE) c++;
            }
            return c;
        }

        public double toggledFraction() {
            return size == 0 ? 0.0 : (double) toggledCount() / size;
        }

        /** Share of the toggled attacks that used the most common offset. */
        public double modeShare() {
            int toggled = toggledCount();
            if (toggled == 0) return 0.0;
            int[] hist = new int[7];
            for (int i = 0; i < size; i++) {
                if (offsets[i] != NONE) hist[offsets[i] + 3]++;
            }
            int best = 0;
            for (int c : hist) best = Math.max(best, c);
            return (double) best / toggled;
        }

        public boolean automated(int minAttacks, double minToggled, double minMode) {
            return size >= minAttacks && toggledFraction() >= minToggled && toggledCount() >= 14 && modeShare() >= minMode;
        }

        public void clear() {
            head = 0;
            size = 0;
        }
    }

    // ------------------------------------------------------------------------------------------------------
    // Multi target switching (AuraMulti)
    // ------------------------------------------------------------------------------------------------------

    /** Angle in degrees between two direction vectors. */
    public static double angleDeg(double ax, double ay, double az, double bx, double by, double bz) {
        double la = Math.sqrt(ax * ax + ay * ay + az * az);
        double lb = Math.sqrt(bx * bx + by * by + bz * bz);
        if (la < 1.0E-9 || lb < 1.0E-9) return 0.0;
        double dot = (ax * bx + ay * by + az * bz) / (la * lb);
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
    }

    /** Unit view vector of a Minecraft yaw / pitch (degrees). */
    public static double[] viewVector(double yawDeg, double pitchDeg) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cp = Math.cos(pitch);
        return new double[]{-Math.sin(yaw) * cp, -Math.sin(pitch), Math.cos(yaw) * cp};
    }

    /**
     * Counts "teleport switches": an attack on a DIFFERENT entity within {@link #MAX_TICKS} ticks of the previous
     * attack although the two targets are at least {@link #MIN_ANGLE} degrees apart as seen from the attacker.
     * A hand needs >= 150 ms to flick that far and also click; a multi aura does it every switch.
     */
    public static final class SwitchTracker {
        public static final double MIN_ANGLE = 35.0;
        public static final int MAX_TICKS = 2;
        private static final int RING = 8;
        private final int[] eventTicks = new int[RING];
        private int head;
        private int size;

        public boolean isFastSwitch(double angleBetweenTargets, int dtTicks) {
            return angleBetweenTargets >= MIN_ANGLE && dtTicks <= MAX_TICKS;
        }

        public void addEvent(int tick) {
            eventTicks[head] = tick;
            head = (head + 1) % RING;
            if (size < RING) size++;
        }

        public int eventsWithin(int nowTick, int windowTicks) {
            int c = 0;
            for (int i = 0; i < size; i++) {
                if (nowTick - eventTicks[i] <= windowTicks) c++;
            }
            return c;
        }

        public void clear() {
            head = 0;
            size = 0;
        }
    }

    // ------------------------------------------------------------------------------------------------------
    // Packet stalls (BlinkA, FakeLagCombat, Backtrack)
    // ------------------------------------------------------------------------------------------------------

    /**
     * Splits the tick packet stream into regular cadence, STALLS (gap of at least {@link #STALL_MS} after a regular
     * run) and the BURST that follows a stall (packets back to back).
     * <p>
     * A stall alone proves nothing: every client freeze (GC pause, chunk load, phone throttling, window drag) and every
     * network hiccup looks like that, and the vanilla client then catches up AT MOST 10 ticks per frame. What a legit
     * stall can NOT do is keep answering the server's transactions while the tick packets are missing: the pong
     * (transaction reply) is handled on the same client main thread as the tick, so after a freeze all pongs arrive
     * together right before the burst, and after a network stall everything arrives together in order.
     * A movement-only hold (Blink, FakeLag with selective delay) lets the pongs keep arriving spread across the gap.
     * That is {@link Episode#selective}.
     */
    public static final class StallTracker {
        public static final long STALL_MS = 150L;
        public static final long REGULAR_MS = 75L;
        public static final long BURST_MS = 20L;
        public static final int REGULAR_RUN_MIN = 6;

        public static final class Episode {
            public long gapMs;
            public int burstTicks;
            public boolean selective;
            /** An attack packet ARRIVED while the tick packets were missing (>= STALL_MS after the last tick). */
            public boolean attackInGap;
            /** An attack packet arrived inside the burst (after the stall). A legit network stall delivers those too. */
            public boolean attackInBurst;
        }

        private long lastTickMs;
        private int regularRun;
        private int pongsSinceTick;
        private long firstPongMs;
        private long lastPongMs;
        private boolean attackInGapPending;

        private boolean inRelease;
        private long relGap;
        private boolean relSelective;
        private boolean relAttackGap;
        private boolean relAttackBurst;
        private int relTicks;

        public void reset() {
            lastTickMs = 0L;
            regularRun = 0;
            pongsSinceTick = 0;
            firstPongMs = 0L;
            lastPongMs = 0L;
            attackInGapPending = false;
            inRelease = false;
            relTicks = 0;
        }

        public void onPong(long nowMs) {
            if (pongsSinceTick == 0) firstPongMs = nowMs;
            lastPongMs = nowMs;
            pongsSinceTick++;
        }

        public void onAttack(long nowMs) {
            if (inRelease) {
                relAttackBurst = true;
            } else if (lastTickMs != 0L && nowMs - lastTickMs >= STALL_MS && regularRun >= REGULAR_RUN_MIN) {
                attackInGapPending = true;
            }
        }

        public boolean inRelease() {
            return inRelease;
        }

        /** @return the episode that was FINISHED by this tick packet (the burst ended), else null */
        public Episode onTick(long nowMs) {
            Episode done = null;
            long gap = lastTickMs == 0L ? 0L : nowMs - lastTickMs;

            if (inRelease) {
                if (gap <= BURST_MS && relTicks < 64) {
                    relTicks++;
                } else {
                    done = finish();
                }
            }

            if (lastTickMs != 0L && gap >= STALL_MS && regularRun >= REGULAR_RUN_MIN && !inRelease) {
                boolean selective = pongsSinceTick >= 2
                        && firstPongMs - lastTickMs <= gap * 0.4
                        && lastPongMs - firstPongMs >= gap * 0.3;
                inRelease = true;
                relGap = gap;
                relSelective = selective;
                relAttackGap = attackInGapPending;
                relAttackBurst = false;
                relTicks = 1;
            }

            if (lastTickMs != 0L) {
                if (gap <= REGULAR_MS) {
                    regularRun++;
                } else if (gap >= STALL_MS) {
                    regularRun = 0;
                } else {
                    regularRun = Math.max(0, regularRun - 1);
                }
            }
            pongsSinceTick = 0;
            firstPongMs = 0L;
            lastPongMs = 0L;
            attackInGapPending = false;
            lastTickMs = nowMs;
            return done;
        }

        private Episode finish() {
            Episode e = new Episode();
            e.gapMs = relGap;
            e.burstTicks = relTicks;
            e.selective = relSelective;
            e.attackInGap = relAttackGap;
            e.attackInBurst = relAttackBurst;
            inRelease = false;
            relTicks = 0;
            return e;
        }
    }

    // ------------------------------------------------------------------------------------------------------
    // Inventory bursts (ChestStealerA)
    // ------------------------------------------------------------------------------------------------------

    /** Distinct container slots clicked inside a sliding window of client ticks. */
    public static final class SlotBurst {
        private static final int RING = 64;
        private final int[] ticks = new int[RING];
        private final int[] slots = new int[RING];
        private int head;
        private int size;

        public void add(int tick, int slot) {
            ticks[head] = tick;
            slots[head] = slot;
            head = (head + 1) % RING;
            if (size < RING) size++;
        }

        /** Number of distinct slots clicked in the last {@code windowTicks} ticks up to {@code nowTick}. */
        public int distinctSlots(int nowTick, int windowTicks) {
            int[] seen = new int[RING];
            int distinct = 0;
            for (int i = 0; i < size; i++) {
                int idx = (head - 1 - i + RING * 2) % RING;
                if (nowTick - ticks[idx] > windowTicks) break;
                boolean dup = false;
                for (int j = 0; j < distinct; j++) {
                    if (seen[j] == slots[idx]) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) seen[distinct++] = slots[idx];
            }
            return distinct;
        }

        /**
         * Length of the newest run of clicks whose tick spacing is identical and within [minDt, 3] ticks.
         * A scripted "1 slot every N ticks" stealer produces long runs, a hand does not. {@code minDt = 2} keeps a
         * constant-speed Mouse-Tweaks style drag (spacing 0 / 1 / 2 ticks around one slot per tick) out of the count.
         */
        public int regularRun(int minDt) {
            if (size < 3) return 0;
            int run = 0;
            int lastDt = -1;
            for (int i = 0; i + 1 < size; i++) {
                int newer = (head - 1 - i + RING * 2) % RING;
                int older = (head - 2 - i + RING * 2) % RING;
                int dt = ticks[newer] - ticks[older];
                if (dt < Math.max(1, minDt) || dt > 3) break;
                if (lastDt == -1 || dt == lastDt) {
                    lastDt = dt;
                    run++;
                } else {
                    break;
                }
            }
            return run;
        }

        public int regularRun() {
            return regularRun(1);
        }

        public void clear() {
            head = 0;
            size = 0;
        }
    }
}
