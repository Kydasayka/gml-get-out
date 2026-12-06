package ru.gml.gmlbridge.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import ru.gml.gmlbridge.api.GmlApiClient;
import ru.gml.gmlbridge.api.GmlApiException;
import ru.gml.gmlbridge.api.GmlModels;
import ru.gml.gmlbridge.util.CancellationToken;
import ru.gml.gmlbridge.util.Executor;
import ru.gml.gmlbridge.util.HashVerifier;
import ru.gml.gmlbridge.util.Http;
import ru.gml.gmlbridge.util.IO;
import ru.gml.gmlbridge.util.Json;
import ru.gml.gmlbridge.util.TimeFormat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;

/**
 * Concurrent, resumable file downloader plus atomic ZIP packaging. All writes are constrained to the configured
 * download root; the game directory is never modified by this service.
 */
public final class PackDownloadService {
    public interface Listener {
        void onProgress(DownloadProgress progress);
    }

    private final GmlApiClient api;
    private final LocalPackScanner scanner;

    public PackDownloadService(GmlApiClient api, LocalPackScanner scanner) {
        this.api = api;
        this.scanner = scanner;
    }

    public CompletableFuture<DownloadResult> download(DownloadRequest request, CancellationToken token, Listener listener) {
        return CompletableFuture.supplyAsync(() -> run(request, token == null ? CancellationToken.none() : token, listener),
                Executor.api());
    }

    private DownloadResult run(DownloadRequest request, CancellationToken token, Listener listener) {
        long started = System.nanoTime();
        Path staging = request.targetDir.toAbsolutePath().normalize();
        try {
            validateRequest(request);
            Files.createDirectories(staging);
            if (Files.isSymbolicLink(staging)) {
                throw new IOException("Staging directory must not be a symbolic link");
            }
            List<DownloadProgress.Error> errors = new ArrayList<>();
            List<Selected> selected = select(request, errors);
            if (selected.isEmpty()) {
                return new DownloadResult(true, false, staging, null, 0, 0, errors,
                        "Nothing to download for the selected mode.", Duration.ofNanos(System.nanoTime() - started));
            }
            for (Selected item : selected) {
                if (request.maxFileSizeBytes > 0 && item.file.size > request.maxFileSizeBytes) {
                    errors.add(new DownloadProgress.Error(item.file.path, "File exceeds the configured size limit", 0));
                }
            }
            if (!errors.isEmpty()) {
                return DownloadResult.failure(staging, "Some files exceed the configured limits", errors,
                        Duration.ofNanos(System.nanoTime() - started));
            }
            long totalBytes = selected.stream().mapToLong(item -> Math.max(0, item.file.size)).sum();
            checkFreeSpace(request, staging, totalBytes);

            ProgressTracker tracker = new ProgressTracker(request, staging, selected.size(), totalBytes, listener);
            tracker.emit(DownloadProgress.Phase.PREPARING, null);
            ExecutorService pool = Executor.fixed("gmlbridge-download-", Math.min(request.concurrency, selected.size()),
                    true);
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            try {
                for (Selected item : selected) {
                    futures.add(CompletableFuture.runAsync(() -> {
                        if (token.isCancelled()) {
                            return;
                        }
                        tracker.current(item.outputPath);
                        try {
                            downloadOne(request, item, token, tracker, errors);
                            tracker.fileDone(0);
                        } catch (java.util.concurrent.CancellationException e) {
                            // Cancellation is reported once at the end of the run.
                        } catch (Exception e) {
                            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                            synchronized (errors) {
                                errors.add(new DownloadProgress.Error(item.outputPath, message, statusOf(e)));
                            }
                            tracker.fileDone(1);
                        }
                    }, pool));
                }
                CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
            } finally {
                pool.shutdownNow();
            }

            if (token.isCancelled()) {
                tracker.emit(DownloadProgress.Phase.CANCELLED, null);
                return new DownloadResult(false, true, staging, null, tracker.doneCount(), tracker.downloadedBytes(),
                        List.copyOf(errors), "Download cancelled.", Duration.ofNanos(System.nanoTime() - started));
            }
            if (!errors.isEmpty()) {
                tracker.emit(DownloadProgress.Phase.FAILED, null);
                return new DownloadResult(false, false, staging, null, tracker.doneCount(), tracker.downloadedBytes(),
                        List.copyOf(errors), "Download finished with errors; staging was kept for resume.",
                        Duration.ofNanos(System.nanoTime() - started));
            }

            JsonObject report = buildReport(request, selected, errors, staging, null);
            Path zipPath = null;
            if (request.zipEnabled) {
                tracker.emit(DownloadProgress.Phase.ZIPPING, null);
                zipPath = request.zipPath().toAbsolutePath().normalize();
                if (PathSafety.isInside(staging, zipPath)) {
                    zipPath = staging.getParent().resolve(zipPath.getFileName()).normalize();
                }
                if (!PathSafety.isInside(request.downloadRoot.toAbsolutePath().normalize(), zipPath)) {
                    throw new IOException("ZIP target escapes download root");
                }
                ZipPackager.Options options = new ZipPackager.Options(
                        request.view.slug(), request.view.revision(), request.platform.platformId(),
                        !"store".equalsIgnoreCase(request.zipCompression),
                        request.zipKeepManifest, request.zipKeepReport, request.zipKeepReadme,
                        Json.COMPACT.toJsonTree(request.view.manifest()), report);
                ZipPackager.Result result = ZipPackager.create(staging, zipPath, options, token,
                        bytes -> tracker.zipBytes(bytes, totalBytes));
                report.addProperty("zipPath", result.zip().toString());
                report.addProperty("zipEntries", result.entries());
                writeReport(zipPath, report);
                if (request.deleteStagingAfterZip) {
                    tracker.emit(DownloadProgress.Phase.CLEANING, null);
                    Set<Path> keep = new LinkedHashSet<>();
                    keep.add(zipPath.toAbsolutePath().normalize());
                    IO.deleteContents(staging, keep);
                }
                if (!request.keepZip) {
                    Files.deleteIfExists(zipPath);
                    zipPath = null;
                }
            } else {
                writeReport(staging.resolve("download-report.json"), report);
            }
            tracker.emit(DownloadProgress.Phase.DONE, zipPath);
            return new DownloadResult(true, false, staging, zipPath, selected.size(), tracker.downloadedBytes(),
                    List.of(), "Download complete.", Duration.ofNanos(System.nanoTime() - started));
        } catch (java.util.concurrent.CancellationException e) {
            return new DownloadResult(false, true, staging, null, 0, 0, List.of(), "Download cancelled.",
                    Duration.ofNanos(System.nanoTime() - started));
        } catch (Exception e) {
            return new DownloadResult(false, false, staging, null, 0, 0,
                    List.of(new DownloadProgress.Error("", e.getMessage() == null ? e.getClass().getSimpleName()
                            : e.getMessage(), statusOf(e))),
                    "Download failed.", Duration.ofNanos(System.nanoTime() - started));
        }
    }

    private void validateRequest(DownloadRequest request) throws IOException {
        if (request == null || request.view == null) {
            throw new IOException("No manifest is loaded");
        }
        if (request.downloadRoot == null || request.targetDir == null) {
            throw new IOException("Download root/target is missing");
        }
        Path root = request.downloadRoot.toAbsolutePath().normalize();
        Path target = request.targetDir.toAbsolutePath().normalize();
        Files.createDirectories(root);
        if (target.equals(root) || !PathSafety.isInside(root, target)) {
            throw new IOException("Target folder must be a child of downloadRoot");
        }
        if (request.gameDir != null) {
            Path gameDir = request.gameDir.toAbsolutePath().normalize();
            if (PathSafety.isInside(gameDir, target)) {
                throw new IOException("Refusing to download into the game directory; choose an external folder");
            }
            try {
                Path realRoot = root.toRealPath();
                Path realGame = gameDir.toRealPath();
                if (realRoot.startsWith(realGame)) {
                    throw new IOException("downloadRoot resolves inside the game directory");
                }
            } catch (java.nio.file.NoSuchFileException ignored) {
                // Directories are created above; a missing real path is handled by the normalized check.
            }
        }
        if (target.getFileName() != null && (target.getFileName().toString().equalsIgnoreCase(".minecraft"))) {
            throw new IOException("Refusing to download into .minecraft");
        }
        if (request.concurrency < 1 || request.concurrency > 32) {
            throw new IOException("Concurrency must be between 1 and 32");
        }
        if (request.partSuffix == null || request.partSuffix.isBlank() || request.partSuffix.contains("/")
                || request.partSuffix.contains("\\")) {
            request.partSuffix = ".part";
        }
    }

    private List<Selected> select(DownloadRequest request, List<DownloadProgress.Error> errors) throws IOException {
        ManifestView view = request.view;
        Set<String> enabled = new LinkedHashSet<>(request.enabledOptionalIds);
        if (enabled.isEmpty()) {
            enabled = new LinkedHashSet<>(view.defaultOptionalIds());
        }
        Set<String> optional = request.includeOptionalDependencies
                ? view.optionalClosure(enabled, true) : enabled;
        List<GmlModels.ManifestFile> candidates;
        switch (request.mode) {
            case FULL_MANIFEST -> candidates = view.allFiles();
            case PROFILE_ONLY -> candidates = view.profileOnlyFiles();
            case MISSING_ONLY -> candidates = view.platformFiles();
            case SELECTED_FILES -> candidates = view.allFiles();
            case MODS_ONLY -> candidates = view.modsOnlyFiles();
            default -> candidates = view.platformFiles();
        }
        Set<String> selectedPaths = request.selectedPaths == null ? Set.of() : request.selectedPaths;
        if (request.mode == DownloadMode.SELECTED_FILES && selectedPaths.isEmpty()) {
            errors.add(new DownloadProgress.Error("", "No files are selected", 0));
            return List.of();
        }
        Map<String, Selected> unique = new LinkedHashMap<>();
        for (GmlModels.ManifestFile file : candidates) {
            if (file.path == null) {
                continue;
            }
            if (request.mode == DownloadMode.SELECTED_FILES
                    && !selectedPaths.contains(file.path) && !selectedPaths.contains(view.localPath(file.path))) {
                continue;
            }
            boolean isOptional = file.optionalId != null && !file.optionalId.isBlank();
            if (isOptional && (!request.includeOptional || !optional.contains(file.optionalId))) {
                continue;
            }
            if (request.mode == DownloadMode.MISSING_ONLY && isPresentLocal(request, view, file)) {
                continue;
            }
            String local = request.stripProfilePrefix ? view.localPath(file.path) : stripLeading(file.path);
            if (local == null || local.isBlank()) {
                continue;
            }
            if (!matchesFilters(local, file.path, request.includeGlobs, request.excludeGlobs)) {
                continue;
            }
            String key = local.toLowerCase(Locale.ROOT);
            if (unique.containsKey(key)) {
                continue;
            }
            unique.put(key, new Selected(file, local));
        }
        List<Selected> result = new ArrayList<>(unique.values());
        result.sort(Comparator.comparing(selected -> selected.outputPath, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private boolean isPresentLocal(DownloadRequest request, ManifestView view, GmlModels.ManifestFile file) {
        if (request.gameDir == null) {
            return false;
        }
        String local = view.localPath(file.path);
        if (local == null) {
            return false;
        }
        try {
            Path target = PathSafety.safeResolve(request.gameDir, local);
            return Files.isRegularFile(target);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean matchesFilters(String local, String manifest, List<String> includes, List<String> excludes) {
        if (includes != null && !includes.isEmpty() && !matchesAny(includes, local, manifest)) {
            return false;
        }
        return excludes == null || excludes.isEmpty() || !matchesAny(excludes, local, manifest);
    }

    private static boolean matchesAny(List<String> globs, String... values) {
        for (String glob : globs) {
            if (glob == null || glob.isBlank()) {
                continue;
            }
            java.util.regex.Pattern pattern = GlobPattern.compile(glob);
            for (String value : values) {
                if (value != null && pattern.matcher(value.replace('\\', '/')).matches()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void checkFreeSpace(DownloadRequest request, Path staging, long bytes) throws IOException {
        long reserve = Math.max(0, request.freeSpaceReservePercent);
        long required = bytes + (bytes * reserve / 100);
        long usable;
        try {
            usable = Files.getFileStore(staging).getUsableSpace();
        } catch (IOException e) {
            return;
        }
        if (usable > 0 && usable < required) {
            throw new IOException("Not enough free space: need " + IO.formatBytes(required)
                    + ", available " + IO.formatBytes(usable));
        }
    }

    private void downloadOne(DownloadRequest request, Selected item, CancellationToken token, ProgressTracker tracker,
                             List<DownloadProgress.Error> errors) throws Exception {
        HashVerifier verifier = request.verifyHashes
                ? HashVerifier.forAlgorithm(item.file.hashAlgorithm == null ? request.hashAlgorithm : item.file.hashAlgorithm)
                : HashVerifier.disabled();
        Path finalPath = PathSafety.safeResolve(request.targetDir, item.outputPath);
        if (Files.isSymbolicLink(finalPath)) {
            throw new IOException("Symlink target is not allowed: " + item.outputPath);
        }
        IO.ensureDirectory(finalPath.getParent());
        if (Files.isRegularFile(finalPath)) {
            if (!request.verifyHashes) {
                long existing = Files.size(finalPath);
                tracker.addBytes(existing);
                return;
            }
            String existingHash = hashFile(finalPath, verifier);
            if (expectedHashMatches(item.file, existingHash) && (item.file.size <= 0
                    || Files.size(finalPath) == item.file.size)) {
                tracker.addBytes(Files.size(finalPath));
                return;
            }
            Files.deleteIfExists(finalPath);
        }

        Path part = finalPath.resolveSibling(finalPath.getFileName() + request.partSuffix);
        int attempts = 3;
        Exception last = null;
        for (int attempt = 0; attempt < attempts; attempt++) {
            token.throwIfCancelled();
            try {
                downloadAttempt(request, item, verifier, part, finalPath, token, tracker);
                return;
            } catch (java.util.concurrent.CancellationException e) {
                throw e;
            } catch (GmlApiException e) {
                if (e.statusCode() == 416) {
                    if (Files.isRegularFile(part) && item.file.size > 0 && Files.size(part) == item.file.size) {
                        verifyAndMove(item, part, finalPath, verifier);
                        return;
                    }
                    Files.deleteIfExists(part);
                }
                last = e;
            } catch (Exception e) {
                last = e;
                if (e instanceof java.io.InterruptedIOException) {
                    throw e;
                }
            }
            if (attempt + 1 < attempts) {
                sleep(token, 500L << Math.min(attempt, 5));
            }
        }
        if (last != null) {
            throw last;
        }
    }

    private void downloadAttempt(DownloadRequest request, Selected item, HashVerifier verifier, Path part, Path finalPath,
                                 CancellationToken token, ProgressTracker tracker) throws Exception {
        long expectedSize = item.file.size;
        long existing = request.resume && Files.isRegularFile(part) ? Files.size(part) : 0;
        if (existing > 0 && expectedSize > 0 && existing > expectedSize) {
            Files.deleteIfExists(part);
            existing = 0;
        }
        if (!request.resume) {
            Files.deleteIfExists(part);
            existing = 0;
        }
        HashVerifier.Hasher hasher = verifier.newHasher();
        if (existing > 0) {
            try (InputStream input = Files.newInputStream(part)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    if (read > 0) {
                        hasher.update(buffer, 0, read);
                    }
                }
            }
        }
        Map<String, String> headers = new LinkedHashMap<>();
        if (existing > 0) {
            headers.put("Range", "bytes=" + existing + "-");
            if (item.file.eTag != null && !item.file.eTag.isBlank()) {
                headers.put("If-Range", item.file.eTag);
            }
        }
        Http.StreamResponse response;
        try {
            response = api.stream(api.endpoints().file(request.view.slug(), item.file.sourceId,
                    request.view.manifestId()), true, token, "GET", headers).join();
        } catch (CompletionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof Exception exception) {
                throw exception;
            }
            throw e;
        }
        boolean append;
        try (response) {
            token.onCancel(response::close);
            int status = response.status();
            if (status == 416) {
                throw new GmlApiException(416, "range_not_satisfiable", "Range not satisfiable");
            }
            if (status == 206) {
                long start = contentRangeStart(response.header("Content-Range"));
                if (existing == 0 || start != existing) {
                    Files.deleteIfExists(part);
                    throw new IOException("Server returned an unexpected Content-Range");
                }
                append = true;
            } else if (status == 200) {
                if (existing > 0 && expectedSize > 0 && existing == expectedSize) {
                    Files.deleteIfExists(part);
                }
                append = false;
                hasher = verifier.newHasher();
            } else {
                throw new GmlApiException(status, "download_failed", "Unexpected HTTP status " + status);
            }
            String contentLength = response.header("Content-Length");
            if (request.verifyContentLength && contentLength != null && expectedSize > 0) {
                try {
                    long length = Long.parseLong(contentLength);
                    long expectedRemaining = append ? expectedSize - existing : expectedSize;
                    if (length != expectedRemaining) {
                        throw new IOException("Content-Length " + length + " does not match manifest size "
                                + expectedRemaining);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            if (item.file.sourceId == null || item.file.sourceId.isBlank()) {
                throw new IOException("Manifest file has no sourceId: " + item.file.path);
            }
            java.nio.file.OpenOption[] openOptions = append
                    ? new java.nio.file.OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.APPEND}
                    : new java.nio.file.OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE};
            try (OutputStream output = Files.newOutputStream(part, openOptions)) {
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
                    tracker.addBytes(read);
                }
            }
        }
        long actualSize = Files.size(part);
        if (expectedSize > 0 && actualSize != expectedSize) {
            Files.deleteIfExists(part);
            throw new IOException("Size mismatch: expected " + expectedSize + ", got " + actualSize);
        }
        String expectedHash = item.file.hash;
        if (request.verifyHashes && expectedHash != null && !expectedHash.isBlank()) {
            String actual = java.util.HexFormat.of().formatHex(hasher.digest());
            if (!HashVerifier.normalize(expectedHash).equalsIgnoreCase(actual)) {
                Files.deleteIfExists(part);
                throw new IOException("Hash mismatch for " + item.outputPath);
            }
        }
        IO.atomicMove(part, finalPath);
    }

    private void verifyAndMove(Selected item, Path part, Path finalPath, HashVerifier verifier) throws IOException {
        if (item.file.hash != null && !item.file.hash.isBlank() && !verifier.isDisabled()) {
            String hash = hashFile(part, verifier);
            if (!HashVerifier.normalize(item.file.hash).equalsIgnoreCase(hash)) {
                Files.deleteIfExists(part);
                throw new IOException("Hash mismatch for " + item.outputPath);
            }
        }
        IO.atomicMove(part, finalPath);
    }

    private static String hashFile(Path file, HashVerifier verifier) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            return verifier.hex(input, 0);
        }
    }

    private static boolean expectedHashMatches(GmlModels.ManifestFile file, String hash) {
        return file.hash != null && !file.hash.isBlank() && hash != null
                && HashVerifier.normalize(file.hash).equalsIgnoreCase(hash);
    }

    private static void sleep(CancellationToken token, long millis) throws InterruptedException {
        long remaining = millis;
        while (remaining > 0) {
            token.throwIfCancelled();
            long step = Math.min(remaining, 100);
            Thread.sleep(step);
            remaining -= step;
        }
    }

    private static long contentRangeStart(String value) {
        if (value == null) {
            return -1;
        }
        // bytes 123-456/789
        String trimmed = value.trim();
        if (!trimmed.startsWith("bytes ")) {
            return -1;
        }
        String range = trimmed.substring(6);
        int dash = range.indexOf('-');
        if (dash <= 0) {
            return -1;
        }
        try {
            return Long.parseLong(range.substring(0, dash));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private JsonObject buildReport(DownloadRequest request, List<Selected> selected,
                                   List<DownloadProgress.Error> errors, Path staging, Path zipPath) {
        JsonObject report = new JsonObject();
        report.addProperty("schemaVersion", 1);
        report.addProperty("generatedAt", TimeFormat.nowIso());
        report.addProperty("profileSlug", request.view.slug());
        report.addProperty("revision", request.view.revision());
        report.addProperty("manifestId", request.view.manifestId());
        report.addProperty("platform", request.platform.platformId());
        report.addProperty("mode", request.mode.id());
        report.addProperty("stagingDir", staging.toString());
        report.addProperty("downloadedFiles", selected.size());
        JsonArray files = new JsonArray();
        for (Selected item : selected) {
            JsonObject file = new JsonObject();
            file.addProperty("path", item.file.path);
            file.addProperty("output", item.outputPath);
            file.addProperty("size", item.file.size);
            file.addProperty("hash", item.file.hash);
            file.addProperty("hashAlgorithm", item.file.hashAlgorithm);
            file.addProperty("sourceId", item.file.sourceId);
            files.add(file);
        }
        report.add("files", files);
        JsonArray failures = new JsonArray();
        for (DownloadProgress.Error error : errors) {
            JsonObject failure = new JsonObject();
            failure.addProperty("path", error.path());
            failure.addProperty("message", error.message());
            failure.addProperty("status", error.status());
            failures.add(failure);
        }
        report.add("errors", failures);
        JsonObject summary = new JsonObject();
        summary.addProperty("files", selected.size());
        summary.addProperty("failed", errors.size());
        report.add("summary", summary);
        return report;
    }

    private void writeReport(Path zipPath, JsonObject report) {
        try {
            Path reportPath = zipPath.resolveSibling(zipPath.getFileName() + ".report.json");
            IO.atomicWriteString(reportPath, Json.PRETTY.toJson(report));
        } catch (IOException ignored) {
        }
    }

    private static int statusOf(Throwable throwable) {
        if (throwable instanceof GmlApiException apiException) {
            return apiException.statusCode();
        }
        return 0;
    }

    private static String stripLeading(String path) {
        String value = path == null ? "" : path.replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        return value;
    }

    private record Selected(GmlModels.ManifestFile file, String outputPath) {
    }

    private static final class ProgressTracker {
        private final DownloadRequest request;
        private final Path staging;
        private final int totalFiles;
        private final long totalBytes;
        private final Listener listener;
        private final AtomicLong bytes = new AtomicLong();
        private final AtomicInteger done = new AtomicInteger();
        private final AtomicInteger failed = new AtomicInteger();
        private final AtomicLong startNs = new AtomicLong(System.nanoTime());
        private final AtomicLong lastEmit = new AtomicLong();
        private volatile String currentFile = "";
        private volatile Path zipPath;
        private final long startedAt = System.currentTimeMillis();

        ProgressTracker(DownloadRequest request, Path staging, int totalFiles, long totalBytes, Listener listener) {
            this.request = request;
            this.staging = staging;
            this.totalFiles = totalFiles;
            this.totalBytes = totalBytes;
            this.listener = listener;
        }

        void current(String file) {
            currentFile = file;
            emit(DownloadProgress.Phase.DOWNLOADING, zipPath);
        }

        void addBytes(long added) {
            bytes.addAndGet(added);
            long now = System.nanoTime();
            if (now - lastEmit.get() > 200_000_000L) {
                lastEmit.set(now);
                emit(DownloadProgress.Phase.DOWNLOADING, zipPath);
            }
        }

        void zipBytes(long value, long total) {
            bytes.set(value);
            emit(DownloadProgress.Phase.ZIPPING, zipPath);
        }

        void fileDone(int failedIncrement) {
            done.incrementAndGet();
            if (failedIncrement > 0) {
                failed.incrementAndGet();
            }
            emit(DownloadProgress.Phase.DOWNLOADING, zipPath);
        }

        long done() {
            return done.get();
        }

        int doneCount() {
            return done.get();
        }

        long downloadedBytes() {
            return bytes.get();
        }

        void emit(DownloadProgress.Phase phase, Path zip) {
            zipPath = zip;
            if (listener == null) {
                return;
            }
            long elapsedNs = Math.max(1, System.nanoTime() - startNs.get());
            double speed = bytes.get() / (elapsedNs / 1_000_000_000.0);
            long remaining = Math.max(0, totalBytes - bytes.get());
            long eta = speed > 1 ? (long) (remaining / speed) : -1;
            DownloadProgress progress = new DownloadProgress(phase, totalFiles, done.get(), failed.get(), totalBytes,
                    bytes.get(), currentFile, speed, eta, staging, zip, List.of(), startedAt);
            try {
                listener.onProgress(progress);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Tiny glob-to-regex conversion supporting *, ** and ?. */
    private static final class GlobPattern {
        private static final Map<String, java.util.regex.Pattern> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

        static java.util.regex.Pattern compile(String glob) {
            return CACHE.computeIfAbsent(glob, key -> {
                String normalized = key.replace('\\', '/');
                boolean basename = !normalized.contains("/");
                StringBuilder regex = new StringBuilder();
                if (basename) {
                    regex.append("(?:.*/)?");
                }
                for (int i = 0; i < normalized.length(); i++) {
                    char c = normalized.charAt(i);
                    if (c == '*') {
                        if (i + 1 < normalized.length() && normalized.charAt(i + 1) == '*') {
                            regex.append(".*");
                            i++;
                        } else {
                            regex.append("[^/]*");
                        }
                    } else if (c == '?') {
                        regex.append("[^/]");
                    } else {
                        regex.append(java.util.regex.Pattern.quote(String.valueOf(c)));
                    }
                }
                return java.util.regex.Pattern.compile(regex.toString(),
                        java.util.regex.Pattern.CASE_INSENSITIVE);
            });
        }
    }
}
