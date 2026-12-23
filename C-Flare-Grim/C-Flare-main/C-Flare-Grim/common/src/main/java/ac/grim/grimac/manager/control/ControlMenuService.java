package ac.grim.grimac.manager.control;

import ac.grim.grimac.platform.api.sender.Sender;

/** Platform-owned implementation of the optional in-game C-Flare control menu. */
public interface ControlMenuService {
    /** Opens the menu for a sender. Returns false when the sender cannot open a platform GUI. */
    boolean open(Sender sender, String section);
}
