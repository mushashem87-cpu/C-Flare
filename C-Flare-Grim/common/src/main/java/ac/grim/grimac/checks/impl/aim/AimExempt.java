package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.player.GrimPlayer;

/** Situations where the client's rotation is changed by the server or the game, not by the mouse. */
final class AimExempt {
    private AimExempt() {
    }

    static boolean isExempt(GrimPlayer player) {
        return player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.packetStateData.horseInteractCausedForcedRotation
                || player.vehicleData.wasVehicleSwitch
                || player.compensatedEntities.self.getRiding() != null;
    }
}
