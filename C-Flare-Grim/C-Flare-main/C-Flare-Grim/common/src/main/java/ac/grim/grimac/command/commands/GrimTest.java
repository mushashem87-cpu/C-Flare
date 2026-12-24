package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.checks.impl.aim.AimPredictMath;
import ac.grim.grimac.checks.impl.combat.CombatMath;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.LogUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipInputStream;

/** Offline synthetic regression harness. It never connects clients or issues punishments. */
public final class GrimTest implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(commandManager.commandBuilder("cflare", "cf", "cflareac")
                .literal("test").literal("run")
                .permission("cflare.test")
                .handler(this::run));
    }

    private void run(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        List<String> lines = new ArrayList<>();
        int[] passed = {0};
        int[] failed = {0};
        lines.add("C-Flare synthetic protection diagnostics");
        lines.add("This is an offline deterministic test suite; no player is simulated online and no punishment is possible.");
        lines.add("AimAssistLock / AimAssistTracker / AimConsistency / TriggerBot / TriggerBotA / Simulation / Hitboxes: coverage reviewed separately; packet-level live behaviour is not emulated.");

        check(lines, passed, failed, "resource-pack-present-and-zip-valid", () -> {
            try (InputStream in = GrimTest.class.getClassLoader().getResourceAsStream("cflare-pack.zip")) {
                if (in == null) throw new IllegalStateException("cflare-pack.zip missing from runtime classpath");
                byte[] bytes = in.readAllBytes();
                if (bytes.length == 0) throw new IllegalStateException("pack is empty");
                boolean font = false;
                try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
                    java.util.zip.ZipEntry entry;
                    while ((entry = zip.getNextEntry()) != null) {
                        if ("assets/minecraft/font/default.json".equals(entry.getName())) font = true;
                    }
                }
                if (!font) throw new IllegalStateException("font/default.json missing inside pack");
                String sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
                return "bytes=" + bytes.length + " sha1=" + sha1;
            }
        });

        check(lines, passed, failed, "combat-check-classes-present", () -> {
            String[] checks = {
                    "ac/grim/grimac/checks/impl/aim/AimAssistLock.class",
                    "ac/grim/grimac/checks/impl/aim/AimAssistTracker.class",
                    "ac/grim/grimac/checks/impl/aim/AimConsistency.class",
                    "ac/grim/grimac/checks/impl/combat/TriggerBot.class",
                    "ac/grim/grimac/checks/impl/combat/TriggerBotA.class",
                    "ac/grim/grimac/checks/impl/combat/Reach.class",
                    "ac/grim/grimac/checks/impl/combat/Hitboxes.class",
                    "ac/grim/grimac/manager/shield/ThreatShield.class",
                    "ac/grim/grimac/manager/shield/ConfidenceEngine.class",
                    "ac/grim/grimac/manager/shield/BehavioralMitigator.class",
                    "ac/grim/grimac/manager/shield/CheckTaxonomy.class"
            };
            for (String check : checks) {
                if (GrimTest.class.getClassLoader().getResource(check) == null) {
                    throw new IllegalStateException("check class missing: " + check);
                }
            }
            return "AimAssist, TriggerBot, Reach, Hitboxes and ThreatShield classes found";
        });

        check(lines, passed, failed, "aimassist-punishment-shadow-mode", () -> {
            try (InputStream in = GrimTest.class.getClassLoader().getResourceAsStream("punishments/en.yml")) {
                if (in == null) throw new IllegalStateException("punishments/en.yml missing");
                String yaml = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                int start = yaml.indexOf("  AimAssistGuard:");
                int end = yaml.indexOf("\n  ", start + 4);
                String section = start >= 0 ? yaml.substring(start, end > start ? end : yaml.length()) : "";
                if (section.isBlank() || section.contains("cflare tempban")) {
                    throw new IllegalStateException("AimAssistGuard is missing or contains an active tempban command");
                }
                return "AimAssistGuard has no automatic tempban";
            }
        });

        check(lines, passed, failed, "aimassist-math-smooth-easing-fixture", () -> {
            float[] easing = {8.0f, 6.7f, 5.5f, 4.4f, 3.4f, 2.5f, 1.7f, 1.0f, 0.5f, 0.2f, 0.1f, 0.08f};
            double jerk = AimPredictMath.meanAbsJerk(easing);
            double decel = AimPredictMath.monotonicDecreaseRatio(easing);
            if (jerk > 0.78 || decel < 0.48) throw new IllegalStateException("fixture no longer reaches smooth-assist math thresholds: jerk=" + jerk + " decel=" + decel);
            return "jerk=" + round(jerk) + " decel=" + round(decel * 100) + "%";
        });

        check(lines, passed, failed, "aimassist-math-jitter-fixture", () -> {
            float[] jitter = {8.0f, 4.0f, 7.2f, 2.1f, 6.8f, 3.4f, 8.1f, 2.8f, 5.9f, 1.7f, 4.8f, 2.2f};
            double jerk = AimPredictMath.meanAbsJerk(jitter);
            double decel = AimPredictMath.monotonicDecreaseRatio(jitter);
            if (jerk <= 0.78 && decel >= 0.48) throw new IllegalStateException("jitter fixture incorrectly resembles smooth easing");
            return "jerk=" + round(jerk) + " decel=" + round(decel * 100) + "%";
        });

        check(lines, passed, failed, "triggerbot-cooldown-lock-robotic-fixture", () -> {
            CombatMath.CooldownLock lock = new CombatMath.CooldownLock();
            int full = CombatMath.fullStrengthTicks(4.0);
            boolean detected = false;
            for (int i = 0; i < CombatMath.CooldownLock.WINDOW; i++) detected |= lock.addHit(full, full, 0);
            if (!detected || lock.lastShare() < 0.90) throw new IllegalStateException("robotic cooldown fixture not detected");
            return "fullTicks=" + full + " share=" + round(lock.lastShare() * 100) + "%";
        });

        check(lines, passed, failed, "triggerbot-cooldown-lock-human-jitter-fixture", () -> {
            CombatMath.CooldownLock lock = new CombatMath.CooldownLock();
            int full = CombatMath.fullStrengthTicks(4.0);
            int[] offsets = {-1, 0, 1, 2, 0, 3, -1, 4, 1, 5, 0, 2, -1, 3, 1, 4};
            boolean detected = false;
            for (int offset : offsets) detected |= lock.addHit(full + offset, full, 0);
            if (detected) throw new IllegalStateException("human jitter fixture was classified as robotic cooldown lock");
            return "share=" + round(lock.lastShare() * 100) + "%";
        });

        lines.add("RESULT: passed=" + passed[0] + " failed=" + failed[0]);
        check(lines, passed, failed, "resource-pack-diagnostics-callable", () -> {
            String summary = ac.grim.grimac.manager.resourcepack.EmbeddedPackServer.diagnosticSummary();
            if (summary == null || summary.isBlank()) {
                throw new IllegalStateException("EmbeddedPackServer.diagnosticSummary() returned blank");
            }
            return summary;
        });

        lines.add("NOTE: PASS means pure-math/resource fixtures passed, not that live packet detection or Minecraft 1.21.11 was validated.");
        Path report = GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().resolve("diagnostics").resolve("latest.log");
        try {
            Files.createDirectories(report.getParent());
            lines.add("REPORT: " + report.toAbsolutePath());
            Files.write(report, lines);
        } catch (Exception exception) {
            lines.add("REPORT_WRITE_ERROR: " + exception.getClass().getSimpleName() + ": " + exception.getMessage());
            failed[0]++;
        }
        for (String line : lines) {
            LogUtil.info("[C-Flare-Test] " + line);
            sender.sendMessage(Component.text(line, line.startsWith("FAIL") || line.contains("ERROR") ? NamedTextColor.RED : NamedTextColor.GRAY));
        }
        sender.sendMessage(Component.text("Test complete: " + passed[0] + " passed, " + failed[0] + " failed.", failed[0] == 0 ? NamedTextColor.GREEN : NamedTextColor.RED));
    }

    private static void check(List<String> lines, int[] passed, int[] failed, String name, Test test) {
        try {
            lines.add("PASS " + name + " :: " + test.run());
            passed[0]++;
        } catch (Throwable throwable) {
            lines.add("FAIL " + name + " :: " + throwable.getClass().getSimpleName() + ": " + throwable.getMessage());
            failed[0]++;
        }
    }

    private static String round(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }

    @FunctionalInterface
    private interface Test { String run() throws Exception; }
}
