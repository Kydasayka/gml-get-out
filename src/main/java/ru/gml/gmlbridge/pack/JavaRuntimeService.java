package ru.gml.gmlbridge.pack;

import ru.gml.gmlbridge.api.GmlApiClient;
import ru.gml.gmlbridge.api.GmlModels;
import ru.gml.gmlbridge.util.CancellationToken;
import ru.gml.gmlbridge.util.HashVerifier;
import ru.gml.gmlbridge.util.Http;
import ru.gml.gmlbridge.util.IO;
import ru.gml.gmlbridge.util.Platform;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Optional Java runtime inspection/download. The running client already has Java; this is for prep/verification. */
public final class JavaRuntimeService {
    private final GmlApiClient api;
    private final ManifestService manifests;
    private final Path runtimeRoot;

    public JavaRuntimeService(GmlApiClient api, ManifestService manifests, Path runtimeRoot) {
        this.api = api;
        this.manifests = manifests;
        this.runtimeRoot = runtimeRoot;
    }

    public CompletableFuture<GmlModels.JavaRuntimeManifestPayload> fetch(ManifestView view, Platform platform,
                                                                          CancellationToken token) {
        return manifests.javaRuntimes(view.slug(), view.manifestId(), platform, token)
                .thenApply(ManifestService.Loaded::value);
    }

    public Optional<Path> installed(GmlModels.JavaRuntimeOption option) {
        if (option == null || option.packageInfo == null) {
            return Optional.empty();
        }
        Path root = runtimeRoot.resolve(IO.safeFileName(option.runtimeKey + "-" + option.version));
        Path executable = root.resolve(option.packageInfo.executableRelativePath == null ? "bin/java"
                : option.packageInfo.executableRelativePath).normalize();
        if (!executable.startsWith(root.normalize())) {
            return Optional.empty();
        }
        return Files.isRegularFile(executable) ? Optional.of(executable) : Optional.empty();
    }

    public CompletableFuture<Path> download(GmlModels.JavaRuntimeOption option, CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            if (option == null || option.packageInfo == null) {
                throw new IllegalArgumentException("Runtime option is missing package information");
            }
            String url = option.packageInfo.downloadSources == null ? null : option.packageInfo.downloadSources.stream()
                    .filter(source -> source.url != null && !source.url.isBlank())
                    .map(source -> source.url).findFirst().orElse(null);
            if (url == null) {
                throw new IllegalArgumentException("Runtime has no download source");
            }
            Path root = runtimeRoot.resolve(IO.safeFileName(option.runtimeKey + "-" + option.version));
            Path part = runtimeRoot.resolve(IO.safeFileName(option.runtimeKey + "-" + option.version) + ".zip.part");
            Path zip = runtimeRoot.resolve(IO.safeFileName(option.runtimeKey + "-" + option.version) + ".zip");
            try {
                IO.ensureDirectory(runtimeRoot);
                Files.deleteIfExists(part);
                try (Http.StreamResponse response = api.stream(api.endpoints().configured(url), true, token, "GET").join()) {
                    if (response.status() != 200) {
                        throw new IllegalStateException("Runtime download failed with HTTP " + response.status());
                    }
                    HashVerifier.Hasher hasher = HashVerifier.forAlgorithm(option.packageInfo.hashAlgorithm).newHasher();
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
                    if (option.packageInfo.size > 0 && total != option.packageInfo.size) {
                        throw new IllegalStateException("Runtime size mismatch");
                    }
                    if (option.packageInfo.hash != null && !option.packageInfo.hash.isBlank()) {
                        String actual = java.util.HexFormat.of().formatHex(hasher.digest());
                        if (!HashVerifier.normalize(option.packageInfo.hash).equalsIgnoreCase(actual)) {
                            throw new IllegalStateException("Runtime hash mismatch");
                        }
                    }
                    IO.atomicMove(part, zip);
                }
                extract(zip, root, token);
                if (option.packageInfo.executableRelativePath != null) {
                    Path executable = root.resolve(option.packageInfo.executableRelativePath).normalize();
                    if (executable.startsWith(root.normalize()) && Files.isRegularFile(executable)) {
                        executable.toFile().setExecutable(true, true);
                    }
                }
                return root;
            } catch (Exception e) {
                throw new IllegalStateException(e.getMessage() == null ? "Runtime download failed" : e.getMessage(), e);
            }
        }, ru.gml.gmlbridge.util.Executor.api());
    }

    private void extract(Path zip, Path root, CancellationToken token) throws Exception {
        Files.createDirectories(root);
        try (ZipInputStream input = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                token.throwIfCancelled();
                String name = PathSafety.sanitizeZipEntry(entry.getName());
                Path target = PathSafety.safeResolve(root, name);
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    IO.ensureDirectory(target.getParent());
                    try (OutputStream output = Files.newOutputStream(target)) {
                        byte[] buffer = new byte[64 * 1024];
                        int read;
                        while ((read = input.read(buffer)) >= 0) {
                            if (read > 0) {
                                output.write(buffer, 0, read);
                            }
                        }
                    }
                }
                input.closeEntry();
            }
        }
    }
}
