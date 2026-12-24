package ac.grim.grimac.manager.ban;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Platform hook that plays a cinematic pre-ban execution animation before kicking a banned player. */
public interface BanAnimationService {
    @Nullable
    static BanAnimationService get() {
        return Holder.instance;
    }

    static void install(@Nullable BanAnimationService service) {
        Holder.instance = service;
    }

    static void clear(@Nullable BanAnimationService service) {
        if (Holder.instance == service) Holder.instance = null;
    }

    /** Returns true if an animation was started and will kick the player upon completion. */
    boolean playAndKick(@NotNull UUID targetUuid, @NotNull String banScreen, @NotNull String reason, @NotNull String banId);

    final class Holder {
        private static volatile BanAnimationService instance;
    }
}
