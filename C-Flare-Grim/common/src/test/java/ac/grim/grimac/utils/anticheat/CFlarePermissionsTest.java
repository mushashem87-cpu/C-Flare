package ac.grim.grimac.utils.anticheat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CFlarePermissionsTest {
    @Test
    void cflareNodeMapsToLegacyGrimNode() {
        assertEquals("grim.alerts", CFlarePermissions.legacyTwin("cflare.alerts"));
        assertEquals("grim.exempt.reach", CFlarePermissions.legacyTwin("cflare.exempt.reach"));
        assertEquals("grim.alerts.enable-on-join.silent", CFlarePermissions.legacyTwin("cflare.alerts.enable-on-join.silent"));
    }

    @Test
    void foreignNodesHaveNoTwin() {
        assertNull(CFlarePermissions.legacyTwin("grim.alerts"));
        assertNull(CFlarePermissions.legacyTwin("minecraft.command.op"));
        assertNull(CFlarePermissions.legacyTwin(null));
    }
}
