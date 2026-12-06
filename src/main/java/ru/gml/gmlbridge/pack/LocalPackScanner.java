package ru.gml.gmlbridge.pack;

import ru.gml.gmlbridge.util.CancellationToken;
import ru.gml.gmlbridge.util.Executor;
import ru.gml.gmlbridge.util.HashVerifier;
import ru.gml.gmlbridge.util.IO;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Scans the local mods/resourcepack folders without following symlinks. */
public final class LocalPackScanner {
    public record LocalFile(
            String relativePath,
            Path absolutePath,
            long size,
            long modifiedAt,
            boolean disabled,
            String hash,
            ModMetadataReader.ModInfo info
    ) {
    }

    private static final Set<String> INSTALL_DIRS = Set.of("mods", "resourcepacks", "shaderpacks");

    public CompletableFuture<List<LocalFile>> scan(Path gameDir, boolean includeHashes, CancellationToken token,
                                                   HashVerifier verifier) {
        return CompletableFuture.supplyAsync(() -> {
            List<LocalFile> files = new ArrayList<>();
            Path root = gameDir.toAbsolutePath().normalize();
            for (String dir : INSTALL_DIRS) {
                Path directory = root.resolve(dir);
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                try {
                    Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                            token.throwIfCancelled();
                            if (!attrs.isRegularFile() || Files.isSymbolicLink(file)) {
                                return FileVisitResult.CONTINUE;
                            }
                            String relative = root.relativize(file).toString().replace('\\', '/');
                            boolean disabled = relative.toLowerCase(Locale.ROOT).endsWith(".disabled");
                            String effective = disabled ? relative.substring(0, relative.length() - 9) : relative;
                            if (!effective.toLowerCase(Locale.ROOT).endsWith(".jar")
                                    && !dir.equals("resourcepacks") && !dir.equals("shaderpacks")) {
                                return FileVisitResult.CONTINUE;
                            }
                            String hash = null;
                            if (includeHashes && verifier != null && !verifier.isDisabled()) {
                                try (InputStream input = Files.newInputStream(file)) {
                                    hash = verifier.hex(input, 2L * 1024 * 1024 * 1024);
                                } catch (IOException ignored) {
                                }
                            }
                            ModMetadataReader.ModInfo info = effective.toLowerCase(Locale.ROOT).endsWith(".jar")
                                    ? ModMetadataReader.read(file) : ModMetadataReader.ModInfo.empty();
                            files.add(new LocalFile(effective, file, attrs.size(), attrs.lastModifiedTime().toMillis(),
                                    disabled, hash, info));
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult visitFileFailed(Path file, IOException exc) {
                            return FileVisitResult.CONTINUE;
                        }
                    });
                } catch (IOException ignored) {
                }
            }
            files.sort(java.util.Comparator.comparing(LocalFile::relativePath, String.CASE_INSENSITIVE_ORDER));
            return List.copyOf(files);
        }, Executor.api());
    }

    public CompletableFuture<List<LocalFile>> scanMods(Path gameDir, boolean includeHashes, CancellationToken token,
                                                       HashVerifier verifier) {
        return scan(gameDir, includeHashes, token, verifier).thenApply(files -> files.stream()
                .filter(file -> file.relativePath().toLowerCase(Locale.ROOT).startsWith("mods/"))
                .filter(file -> file.relativePath().toLowerCase(Locale.ROOT).endsWith(".jar"))
                .toList());
    }

    public static String localPathForManifest(ManifestView view, String manifestPath) {
        return view.localPath(manifestPath);
    }

    public static Path resolveGameFile(Path gameDir, String relative) throws IOException {
        return PathSafety.safeResolve(gameDir, relative);
    }
}
