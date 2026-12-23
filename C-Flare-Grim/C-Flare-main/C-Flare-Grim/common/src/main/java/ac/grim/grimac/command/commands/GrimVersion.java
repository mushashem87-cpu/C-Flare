package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /cflare version}
 * <p>
 * The upstream update checker compared the running build with the official GrimAC release server, which is
 * meaningless for a C-Flare build (it would always report a wrong "outdated/ahead" state and link to the wrong download),
 * so C-Flare only reports its own version. New versions are published on the C-Flare GitHub releases page.
 */
public class GrimVersion implements BuildableCommand {
    private static final TextColor ACCENT = TextColor.color(0xA02030);

    public static void checkForUpdatesAsync(Sender sender) {
        String current = GrimAPI.INSTANCE.getExternalAPI().getGrimVersion();
        sender.sendMessage(Component.text()
                .append(MessageUtil.miniMessage("%prefix% "))
                .append(Component.text("Version ", NamedTextColor.GRAY))
                .append(Component.text(current, ACCENT))
                .build());
    }

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("version")
                        .permission("cflare.version")
                        .handler(this::handleVersion)
        );
    }

    private void handleVersion(@NotNull CommandContext<Sender> context) {
        checkForUpdatesAsync(context.sender());
    }
}
