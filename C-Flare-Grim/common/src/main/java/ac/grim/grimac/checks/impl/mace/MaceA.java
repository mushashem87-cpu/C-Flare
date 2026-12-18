package ac.grim.grimac.checks.impl.mace;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PositionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PositionUpdate;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;

/**
 * Fall distance farming with a mace in hand.
 * <p>
 * The server adds the length of every downward move to the fall distance and never subtracts an upward one. A client
 * that sends "up 4, down 4, up 4, down 4..." grows the fall distance by 4 blocks per tick without ever falling,
 * which turns the first hit of a mace into a smash attack with huge damage.
 * <p>
 * Real movement cannot change direction by 0.8+ blocks on four moves in a row (jumping, bouncing on slime and
 * bubble columns all change direction over several ticks). Teleports are ignored.
 */
@CheckData(name = "MaceA", stableKey = "cflare.mace.fall_farming",
        description = "Moved up and down repeatedly in single ticks while holding a mace", decay = 0.05)
public class MaceA extends Check implements PositionListener {
    private static final double BIG_MOVE = 0.8;
    private static final int FLIPS_TO_FLAG = 3;

    private double lastDy = 0.0;
    private int flips = 0;

    public MaceA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPositionUpdate(PositionUpdate update) {
        if (update.isTeleport() || player.disableGrim || player.inVehicle()) {
            reset();
            return;
        }

        double dy = update.getTo().getY() - update.getFrom().getY();
        if (Math.abs(dy) < BIG_MOVE) {
            reset();
            return;
        }

        if (lastDy != 0.0 && Math.signum(dy) != Math.signum(lastDy)) {
            flips++;
        } else {
            flips = 0;
        }
        lastDy = dy;

        if (flips >= FLIPS_TO_FLAG) {
            flips = 0;
            if (player.inventory.getHeldItem().getType() == ItemTypes.MACE) {
                flag("dy=" + Math.round(dy * 100.0) / 100.0);
            }
        }
    }

    private void reset() {
        lastDy = 0.0;
        flips = 0;
    }
}
