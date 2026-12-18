package ac.grim.grimac.checks.impl.autoclicker;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.player.GrimPlayer;

/**
 * Click rhythm. A hand always wobbles; an auto clicker with a fixed delay does not. Delays between clicks (in ticks)
 * are collected in batches; a batch where nearly every delay is the same value is "machine like".
 * Two bad batches (buffer) are needed, one good batch removes one point. A pause of more than 8 ticks (under 2.5 CPS)
 * throws the batch away, because slow single clicks say nothing about the rhythm.
 */
@CheckData(name = "AutoClickerB", stableKey = "cflare.autoclicker.rhythm",
        description = "Click rhythm is far too regular for a human hand", experimental = true, decay = 0.02)
public class AutoClickerB extends Check {
    private static final int BATCH = 70;
    private static final int PAUSE_TICKS = 8;
    private static final double MAX_STD = 0.28;
    private static final double MAX_MEAN = 6.0;
    private static final int MAX_DISTINCT = 2;

    private final int[] delays = new int[BATCH];
    private int count = 0;
    private double buffer = 0.0;

    public AutoClickerB(GrimPlayer player) {
        super(player);
    }

    /** Called with the number of ticks between two consecutive real clicks. */
    public void onClickDelay(int delayTicks) {
        if (delayTicks > PAUSE_TICKS) {
            count = 0;
            return;
        }
        delays[count++] = delayTicks;
        if (count < BATCH) return;
        count = 0;

        double std = ClickStats.standardDeviation(delays, BATCH);
        double mean = ClickStats.mean(delays, BATCH);
        int distinct = ClickStats.distinct(delays, BATCH);

        if (std < MAX_STD && mean <= MAX_MEAN && distinct <= MAX_DISTINCT) {
            buffer += 1.0;
            if (buffer >= 2.0) {
                flag("std=" + Math.round(std * 100.0) / 100.0 + " mean=" + Math.round(mean * 100.0) / 100.0
                        + "t distinct=" + distinct);
                buffer = 1.0;
            }
        } else {
            buffer = Math.max(0.0, buffer - 1.0);
            reward();
        }
    }
}
