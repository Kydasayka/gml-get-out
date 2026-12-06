package ru.gml.gmlgetout.pack;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Immutable progress snapshot for the download screen. */
public final class DownloadProgress {
    public enum Phase {
        PREPARING,
        DOWNLOADING,
        VERIFYING,
        ZIPPING,
        CLEANING,
        DONE,
        CANCELLED,
        FAILED
    }

    public record Error(String path, String message, int status) {
    }

    public final Phase phase;
    public final int filesTotal;
    public final int filesDone;
    public final int filesFailed;
    public final long bytesTotal;
    public final long bytesDownloaded;
    public final String currentFile;
    public final double bytesPerSecond;
    public final long etaSeconds;
    public final Path stagingDir;
    public final Path zipPath;
    public final List<Error> errors;
    public final long startedAtMs;

    public DownloadProgress(Phase phase, int filesTotal, int filesDone, int filesFailed, long bytesTotal,
                            long bytesDownloaded, String currentFile, double bytesPerSecond, long etaSeconds,
                            Path stagingDir, Path zipPath, List<Error> errors, long startedAtMs) {
        this.phase = phase;
        this.filesTotal = filesTotal;
        this.filesDone = filesDone;
        this.filesFailed = filesFailed;
        this.bytesTotal = bytesTotal;
        this.bytesDownloaded = bytesDownloaded;
        this.currentFile = currentFile;
        this.bytesPerSecond = bytesPerSecond;
        this.etaSeconds = etaSeconds;
        this.stagingDir = stagingDir;
        this.zipPath = zipPath;
        this.errors = errors == null ? List.of() : List.copyOf(errors);
        this.startedAtMs = startedAtMs;
    }

    public static DownloadProgress initial(Path stagingDir) {
        return new DownloadProgress(Phase.PREPARING, 0, 0, 0, 0, 0, "", 0, -1,
                stagingDir, null, List.of(), System.currentTimeMillis());
    }

    public DownloadProgress with(Phase phase, int total, int done, int failed, long totalBytes, long downloaded,
                                 String current, double speed, long eta, Path zip, List<Error> errors) {
        return new DownloadProgress(phase, total, done, failed, totalBytes, downloaded, current, speed, eta,
                stagingDir, zip, errors, startedAtMs);
    }

    public double fraction() {
        return bytesTotal <= 0 ? 0 : Math.min(1.0, bytesDownloaded / (double) bytesTotal);
    }

    public boolean finished() {
        return phase == Phase.DONE || phase == Phase.CANCELLED || phase == Phase.FAILED;
    }

    public List<Error> copyErrors() {
        return new ArrayList<>(errors);
    }
}
