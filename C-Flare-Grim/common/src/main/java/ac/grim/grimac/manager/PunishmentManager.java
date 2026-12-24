package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.AbstractCheck;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.api.config.ConfigReloadable;
import ac.grim.grimac.api.event.events.CommandExecuteEvent;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.events.packets.ProxyAlertMessenger;
import ac.grim.grimac.manager.resourcepack.EmbeddedPackServer;
import ac.grim.grimac.manager.resourcepack.PackIcons;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class PunishmentManager implements ConfigReloadable {
    private static final CommandExecuteEvent.Channel COMMAND_CHANNEL = GrimAPI.INSTANCE.getEventBus().get(CommandExecuteEvent.class);
    private final GrimPlayer player;
    private final List<PunishGroup> groups = new ArrayList<>();
    private String experimentalSymbol = "*";
    private String alertString;
    private boolean testMode;
    private String proxyAlertString = "";
    // C-Flare severity thresholds (violations inside the active window)
    private int severityMedium = 10;
    private int severityHigh = 30;
    private int severityCritical = 60;
    // C-Flare lag guard: punishment commands (kick/ban/...) are held back while the server or the player lags
    private double lagGuardMinTps = 15.0;
    private int lagGuardMaxPing = 0;

    public PunishmentManager(GrimPlayer player) {
        this.player = player;
    }

    @Override
    public void reload(ConfigManager config) {
        List<String> punish = config.getStringListElse("Punishments", new ArrayList<>());
        experimentalSymbol = config.getStringElse("experimental-symbol", "*");

        alertString = config.getStringElse(
                "alerts-format",
                "%prefix% &f%player% &bfailed <hover:show_text:\"&b%check_name%%experimental%\\n&8Description: &f%description%\">&f%check_name%%experimental%</hover> &f(x&c%vl%&f) &7%verbose%"
        );

        testMode = config.getBooleanElse("test-mode", false);

        severityMedium = config.getIntElse("alerts-severity.medium", 10);
        severityHigh = config.getIntElse("alerts-severity.high", 30);
        severityCritical = config.getIntElse("alerts-severity.critical", 60);
        lagGuardMinTps = config.getDoubleElse("lag-guard.min-tps", 15.0);
        lagGuardMaxPing = config.getIntElse("lag-guard.max-ping", 0);

        proxyAlertString = config.getStringElse(
                "alerts-format-proxy",
                "%prefix% &f[&cproxy&f] &f%player% &bfailed <hover:show_text:\"&b%check_name%%experimental%\\n&8Description: &f%description%\">&f%check_name%%experimental%</hover> &f(x&c%vl%&f) &7%verbose%"
        );

        try {
            groups.clear();

            // To support reloading
            for (AbstractCheck check : player.getChecks()) {
                check.setEnabled(false);
            }

            for (Object s : punish) {
                LinkedHashMap<String, Object> map = (LinkedHashMap<String, Object>) s;

                List<String> checks = (List<String>) map.getOrDefault("checks", new ArrayList<>());
                List<String> commands = (List<String>) map.getOrDefault("commands", new ArrayList<>());
                int removeViolationsAfter = (int) map.getOrDefault("remove-violations-after", 300);

                List<ParsedCommand> parsed = new ArrayList<>();
                List<AbstractCheck> checksList = new ArrayList<>();
                List<AbstractCheck> excluded = new ArrayList<>();
                for (String command : checks) {
                    command = command.toLowerCase(Locale.ROOT);
                    boolean exclude = false;
                    if (command.startsWith("!")) {
                        exclude = true;
                        command = command.substring(1);
                    }
                    for (AbstractCheck check : player.getChecks()) { // o(n) * o(n)?
                        if (check.getCheckName().toLowerCase(Locale.ROOT).contains(command)
                                || check.getAlternativeName().toLowerCase(Locale.ROOT).contains(command)) { // Some checks have equivalent names like AntiKB and AntiKnockback
                            if (exclude) {
                                excluded.add(check);
                            } else {
                                checksList.add(check);
                            }
                        }
                    }
                    for (AbstractCheck check : excluded) checksList.remove(check);
                }
                for (AbstractCheck check : checksList) {
                    check.setEnabled(true);
                }

                for (String command : commands) {
                    String firstNum = command.substring(0, command.indexOf(":"));
                    String secondNum = command.substring(command.indexOf(":"), command.indexOf(" "));

                    int threshold = Integer.parseInt(firstNum);
                    int interval = Integer.parseInt(secondNum.substring(1));
                    String commandString = command.substring(command.indexOf(" ") + 1);

                    parsed.add(new ParsedCommand(threshold, interval, commandString));
                }

                groups.add(new PunishGroup(checksList, parsed, removeViolationsAfter * 1000));
            }
        } catch (Exception e) {
            LogUtil.error("Error while loading punishments.yml! This is likely your fault!", e);
        }
    }

    private String severityIcon(int vl) {
        if (vl >= severityCritical) return PackIcons.CRIT;
        if (vl >= severityHigh) return PackIcons.HIGH;
        if (vl >= severityMedium) return PackIcons.MED;
        return PackIcons.LOW;
    }

    private String applyPackFormatting(String template) {
        if (template == null || !EmbeddedPackServer.useIcons()) return template;
        String brand = PackIcons.OWNER + " " + PackIcons.WORDMARK + " &8\u2503";
        String out = template
                .replace("%prefix%", brand)
                .replace("&#8B0000<bold>C-FLARE</bold> &8|", brand)
                .replace("C-FLARE &8|", brand);
        if (!out.contains("%check_icon%")) {
            out = out.replace("%check_name%", "%check_icon% %check_name%");
        }
        // Replace bracketed severity text with crisp icon badge only (avoid duplicate [!CRIT] [CRITICAL]).
        if (out.contains("%severity_icon%")) {
            out = out.replace("&8[%severity%&8]", "")
                    .replace("[%severity%]", "")
                    .replace("  ", " ");
        } else {
            out = out.replace("&8[%severity%&8]", "%severity_icon%")
                    .replace("[%severity%]", "%severity_icon%");
        }
        return out;
    }

    private String replaceAlertPlaceholders(String original, int vl, Check check, String verbose) {
        boolean useIcons = EmbeddedPackServer.useIcons();
        String resolvedAlert = applyPackFormatting(alertString);
        String resolvedProxy = applyPackFormatting(proxyAlertString);
        return MessageUtil.replacePlaceholders(player, original
                .replace("[alert]", resolvedAlert)
                .replace("[proxy]", resolvedProxy)
                .replace("%check_icon%", useIcons ? PackIcons.forCheck(check.getCheckName()) : "")
                .replace("%severity_icon%", useIcons ? severityIcon(vl) : "")
                .replace("%check_name%", check.getDisplayName())
                .replace("%experimental%", check.isExperimental() ? experimentalSymbol : "")
                .replace("%vl%", Integer.toString(vl))
                .replace("%severity%", useIcons ? severityIcon(vl) : severityLabel(vl))
                .replace("%vl_bar%", vlBar(vl))
                .replace("%description%", check.getDescription())
                .replace("%stable_key%", check.getStableKey())
        ).replace("%verbose%", MessageUtil.miniMessageSafe(verbose));
    }

    public boolean handleAlert(GrimPlayer player, String verbose, Check check) {
        String value = verbose == null ? "" : verbose;
        return handleAlert(player, () -> value, check);
    }

    public boolean handleAlert(GrimPlayer player, Supplier<String> verbose, Check check) {
        boolean sentDebug = false;

        // Check commands
        for (PunishGroup group : groups) {
            if (group.checks.contains(check)) {
                final int vl = getViolations(group, check);
                final int violationCount = group.violations.size();
                for (ParsedCommand command : group.commands) {
                    @Nullable Set<@Nullable PlatformPlayer> verboseListeners = null;
                    // Verbose that prints all flags: /cflare verbose subscribers get EVERY flag, not just thresholded
                    // alerts. The verbose string is only rendered (safeGet) when there are listeners, so the flag
                    // path stays lazy when nobody is subscribed.
                    if (command.command.equals("[alert]") && GrimAPI.INSTANCE.getAlertManager().hasVerboseListeners()) {
                        sentDebug = true;
                        String verboseForListeners = safeGet(verbose);
                        String listenerCmd = replaceAlertPlaceholders(command.command, vl, check, verboseForListeners);
                        verboseListeners = GrimAPI.INSTANCE.getAlertManager().sendVerbose(MessageUtil.miniMessage(listenerCmd), null);
                    }
                    if (violationCount >= command.threshold) {
                        if (lagGuardBlocks(command.command)) continue;
                        boolean shouldRun = command.interval == 0
                                ? command.executeCount == 0
                                : violationCount >= command.nextBoundary;
                        if (shouldRun) {
                            String renderedVerbose = safeGet(verbose);
                            String cmd = replaceAlertPlaceholders(command.command, vl, check, renderedVerbose);
                            boolean canceled = COMMAND_CHANNEL.fire(player, check, renderedVerbose, cmd);
                            if (command.interval == 0) {
                                command.executeCount++;
                            } else {
                                advanceBoundary(command, violationCount);
                            }
                            if (canceled) continue;

                            switch (command.command) {
                                case "[webhook]" -> GrimAPI.INSTANCE.getDiscordManager().sendAlert(player, renderedVerbose, check.getDisplayName(), vl);
                                case "[log]" -> {
                                    // handled on flag
                                }
                                case "[proxy]" -> ProxyAlertMessenger.sendPluginMessage(cmd);
                                case "[alert]" -> {
                                    sentDebug = true;
                                    Component message = MessageUtil.miniMessage(cmd);
                                    if (testMode) { // secret test mode
                                        if (verboseListeners == null || verboseListeners.contains(player.platformPlayer)) {
                                            player.sendMessage(message);
                                        }
                                    } else {
                                        GrimAPI.INSTANCE.getAlertManager().sendAlert(message, verboseListeners);
                                    }
                                }
                                default -> GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), () ->
                                        GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(
                                                GrimAPI.INSTANCE.getPlatformServer().getConsoleSender(),
                                                cmd
                                        )
                                );
                            }
                        }

                        if (command.interval > 0) command.executeCount++;
                    } else {
                        // Interval commands re-arm after the active rolling count
                        // cools below their threshold.
                        command.nextBoundary = command.threshold;
                    }
                }
            }
        }

        return sentDebug;
    }

    /** True when a real punishment command must wait because the server (TPS) or the player (ping) is lagging. */
    private boolean lagGuardBlocks(String command) {
        if (command.equals("[alert]") || command.equals("[log]") || command.equals("[webhook]") || command.equals("[proxy]")) {
            return false; // information only, never held back
        }
        if (lagGuardMinTps > 0 && GrimAPI.INSTANCE.getPlatformServer().getTPS() < lagGuardMinTps) return true;
        return lagGuardMaxPing > 0 && player.getTransactionPing() > lagGuardMaxPing;
    }

    /** Coloured severity word for the alert (maroon family, brighter = worse). */
    private String severityLabel(int vl) {
        if (vl >= severityCritical) return "&#FF4D4D<bold>CRITICAL</bold>";
        if (vl >= severityHigh) return "&#D9455C<bold>HIGH</bold>";
        if (vl >= severityMedium) return "&#B8506A<bold>MEDIUM</bold>";
        return "&#C98B9ALOW";
    }

    /** 10 segment bar, one segment per 5 violations (full at 50+). */
    private static String vlBar(int vl) {
        int filled = Math.max(0, Math.min(10, (vl + 4) / 5));
        return "&#B8506A" + "\u25A0".repeat(filled) + "&#4A4A4A" + "\u25A0".repeat(10 - filled);
    }

    private static String safeGet(Supplier<String> supplier) {
        try {
            String value = supplier.get();
            return value == null ? "" : value;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static void advanceBoundary(ParsedCommand command, int violationCount) {
        command.nextBoundary += ((violationCount - command.nextBoundary) / command.interval + 1) * command.interval;
    }

    public void handleViolation(Check check) {
        for (PunishGroup group : groups) {
            if (group.checks.contains(check)) {
                long currentTime = TimeUnit.NANOSECONDS.toMillis(System.nanoTime());

                group.violations.record(currentTime, check, group.removeViolationsAfter);
            }
        }
    }

    private int getViolations(PunishGroup group, Check check) {
        return group.violations.count(check);
    }
}

@RequiredArgsConstructor
class PunishGroup {
    public final List<AbstractCheck> checks;
    public final List<ParsedCommand> commands;
    public final ViolationHistory<AbstractCheck> violations = new ViolationHistory<>();
    public final int removeViolationsAfter; // time to remove violations after in milliseconds
}

class ParsedCommand {
    public final int threshold;
    public final int interval;
    public final String command;
    // Legacy M=0 gate: execute once for this loaded command state.
    public int executeCount;
    // For M>0, the next active violation count that should run this command.
    public int nextBoundary;

    public ParsedCommand(int threshold, int interval, String command) {
        this.threshold = threshold;
        this.interval = interval;
        this.command = command;
        this.nextBoundary = threshold;
    }
}
