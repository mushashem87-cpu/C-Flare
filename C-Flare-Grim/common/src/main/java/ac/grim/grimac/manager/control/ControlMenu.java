package ac.grim.grimac.manager.control;

import ac.grim.grimac.platform.api.sender.Sender;

import java.util.concurrent.atomic.AtomicReference;

/** Small platform bridge: common commands never depend directly on Bukkit or Fabric APIs. */
public final class ControlMenu {
    private static final AtomicReference<ControlMenuService> SERVICE = new AtomicReference<>();

    private ControlMenu() {
    }

    public static void install(ControlMenuService service) {
        SERVICE.set(service);
    }

    public static void clear(ControlMenuService service) {
        SERVICE.compareAndSet(service, null);
    }

    public static boolean open(Sender sender, String section) {
        ControlMenuService service = SERVICE.get();
        return service != null && service.open(sender, section);
    }
}
