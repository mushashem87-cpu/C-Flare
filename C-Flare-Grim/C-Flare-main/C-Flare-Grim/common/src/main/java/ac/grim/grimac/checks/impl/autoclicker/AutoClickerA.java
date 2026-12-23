package ac.grim.grimac.checks.impl.autoclicker;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.player.GrimPlayer;

/**
 * Clicks per second. Three 1-second windows in a row must ALL be above the limit, so a short drag click / butterfly
 * burst (which can touch 30 CPS for a moment) is never flagged, only sustained machine speed is.
 */
@CheckData(name = "AutoClickerA", stableKey = "cflare.autoclicker.cps",
        description = "Clicked faster than a human can keep up", decay = 0.05)
public class AutoClickerA extends Check {
    private static final int WINDOW = 20;           // ticks per window
    private static final int WINDOWS = 3;           // windows that must all be too fast
    private static final int MAX_PER_WINDOW = 21;   // more than this inside one window counts as too fast

    private final int[] ring = new int[WINDOW * WINDOWS];
    private int pos = 0;
    private int filled = 0;

    public AutoClickerA(GrimPlayer player) {
        super(player);
    }

    /** Called once per client tick with the number of real clicks of that tick (0 when none / ignored). */
    public void onTick(int clicks) {
        ring[pos] = clicks;
        pos = (pos + 1) % ring.length;
        if (filled < ring.length) {
            filled++;
            return;
        }

        int min = Integer.MAX_VALUE;
        int total = 0;
        for (int w = 0; w < WINDOWS; w++) {
            int sum = 0;
            for (int i = 0; i < WINDOW; i++) {
                sum += ring[Math.floorMod(pos + w * WINDOW + i, ring.length)];
            }
            total += sum;
            min = Math.min(min, sum);
        }

        if (min > MAX_PER_WINDOW) {
            flag("cps=" + Math.round(ClickStats.cps(total, ring.length) * 10.0) / 10.0);
            filled = 0; // measure again from scratch: one flag per 3 seconds
        } else {
            reward();
        }
    }
}
