package ru.gml.gmlgetout.pack;

import ru.gml.gmlgetout.api.GmlApiClient;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.Executor;
import ru.gml.gmlgetout.util.HashVerifier;
import ru.gml.gmlgetout.util.Http;
import ru.gml.gmlgetout.util.IO;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;

/**
 * Installs manifest mods into the game's mods folder. This is intentionally separate from PackDownloadService:
 * only mods/*.jar are touched, the user confirms the operation, and a restart is mandatory.
 */
public final class GameInstaller {
    public record Result(int installed, List<DownloadProgress.Error> errors, Path modsDir) {
        public boolean success() {
            return errors.isEmpty();
        }
    }

    private final GmlApiClient api;

    public GameInstaller(GmlApiClient api) {
        this.api = api;
    }

    /** True when the manifest file is an installable mod that belongs in the game's mods directory. */
    public static boolean isInstallableMod(ManifestView view, GmlModels.ManifestFile file) {
        if (view == null || file == null || file.path == null) {
            return false;
        }
        String relative = view.localPath(file.path);
        if (relative == null) {
            return false;
        }
        String normalized = relative.replace('\\', '/').toLowerCase(Locale.ROOT);
        return normalized.startsWith("mods/") && normalized.endsWith(".jar");
    }

    /** Keeps only missing/mismatched mods; configs, resource packs, shader packs, etc. are intentionally skipped. */
    public static List<PackComparator.Row> installableRows(ManifestView view, List<PackComparator.Row> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows.stream()
                .filter(row -> row != null && row.file() != null && isInstallableMod(view, row.file()))
                .filter(row -> row.status() == PackComparator.Status.MISSING
                        || row.status() == PackComparator.Status.MISSING_OPTIONAL
                        || row.status() == PackComparator.Status.HASH_MISMATCH)
                .toList();
    }

    public CompletableFuture<Result> installMissing(ManifestView view, Path gameDir,
                                                    List<PackComparator.Row> rows,
                                                    CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            Path mods = gameDir.toAbsolutePath().normalize().resolve("mods");
            List<DownloadProgress.Error> errors = new ArrayList<>();
            List<PackComparator.Row> targets = installableRows(view, rows);
            if (targets.isEmpty()) {
                return new Result(0, List.of(), mods);
            }
            try {
                Files.createDirectories(mods);
            } catch (Exception e) {
                return new Result(0, List.of(new DownloadProgress.Error("", "Unable to create mods folder", 0)), mods);
            }
            ExecutorService pool = Executor.fixed("gmlgetout-install-", 4, true);
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (PackComparator.Row row : targets) {
                futures.add(CompletableFuture.runAsync(() -> {
                    token.throwIfCancelled();
                    String relative = view.localPath(row.file().path);
                    if (!isInstallableMod(view, row.file())) {
                        synchronized (errors) {
                            errors.add(new DownloadProgress.Error(row.path(), "Only mods/*.jar may be installed", 0));
                        }
                        return;
                    }
                    try {
                        installOne(view, row.file(), relative, mods, gameDir, token);
                    } catch (Exception e) {
                        synchronized (errors) {
                            errors.add(new DownloadProgress.Error(relative,
                                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), 0));
                        }
                    }
                }, pool));
            }
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
            pool.shutdownNow();
            return new Result(targets.size() - errors.size(), List.copyOf(errors), mods);
        }, Executor.api());
    }

    private void installOne(ManifestView view, GmlModels.ManifestFile file, String relative, Path mods, Path gameDir,
                            CancellationToken token) throws Exception {
        Path finalPath = PathSafety.safeResolve(gameDir, relative);
        if (!PathSafety.isInside(mods, finalPath)) {
            throw new IllegalStateException("Manifest mod path escapes mods folder");
        }
        HashVerifier verifier = HashVerifier.forAlgorithm(file.hashAlgorithm);
        Path part = finalPath.resolveSibling(finalPath.getFileName() + ".part");
        Files.deleteIfExists(part);
        try (Http.StreamResponse response = api.stream(api.endpoints().file(view.slug(), file.sourceId,
                view.manifestId()), true, token, "GET").join()) {
            if (response.status() != 200) {
                throw new IllegalStateException("HTTP " + response.status());
            }
            HashVerifier.Hasher hasher = verifier.newHasher();
            long total = 0;
            try (OutputStream output = Files.newOutputStream(part)) {
                InputStream input = response.body();
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    token.throwIfCancelled();
                    if (read == 0) {
                        continue;
                    }
                    output.write(buffer, 0, read);
                    hasher.update(buffer, 0, read);
                    total += read;
                }
            }
            if (file.size > 0 && total != file.size) {
                throw new IllegalStateException("Size mismatch");
            }
            if (file.hash != null && !file.hash.isBlank()) {
                String actual = java.util.HexFormat.of().formatHex(hasher.digest());
                if (!HashVerifier.normalize(file.hash).equalsIgnoreCase(actual)) {
                    throw new IllegalStateException("Hash mismatch");
                }
            }
            IO.atomicMove(part, finalPath);
        } finally {
            Files.deleteIfExists(part);
        }
    }
}
