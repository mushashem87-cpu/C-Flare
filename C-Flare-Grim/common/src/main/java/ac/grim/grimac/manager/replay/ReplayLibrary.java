package ac.grim.grimac.manager.replay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/** Bounded, read-only index for replay JSON files; never follows symlinks or accepts arbitrary paths. */
public final class ReplayLibrary {
    private ReplayLibrary() {
    }

    public record ReplayFileInfo(String fileName, long sizeBytes, long modifiedAtMs) {
    }

    public static List<ReplayFileInfo> list(Path replayDirectory, int requestedLimit) {
        if (replayDirectory == null) return List.of();
        int limit = Math.max(1, Math.min(100, requestedLimit));
        Path directory = replayDirectory.toAbsolutePath().normalize();
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return List.of();
        try (Stream<Path> stream = Files.list(directory)) {
            return stream
                    .filter(path -> path.getParent() != null && path.getParent().equals(directory))
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .map(ReplayLibrary::metadataOrNull)
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparingLong(ReplayFileInfo::modifiedAtMs).reversed()
                            .thenComparing(ReplayFileInfo::fileName))
                    .limit(limit)
                    .toList();
        } catch (IOException | SecurityException ignored) {
            return List.of();
        }
    }

    public static ReplayFileInfo find(Path replayDirectory, String fileName) {
        if (replayDirectory == null || fileName == null || fileName.length() > 180
                || !fileName.matches("[A-Za-z0-9._-]+\\.json") || fileName.contains("..")) return null;
        Path directory = replayDirectory.toAbsolutePath().normalize();
        Path candidate = directory.resolve(fileName).normalize();
        if (!directory.equals(candidate.getParent()) || !Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) return null;
        return metadataOrNull(candidate);
    }

    private static ReplayFileInfo metadataOrNull(Path path) {
        try {
            return new ReplayFileInfo(path.getFileName().toString(), Files.size(path),
                    Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis());
        } catch (IOException | SecurityException ignored) {
            return null;
        }
    }
}
