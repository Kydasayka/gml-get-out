package ru.gml.gmlbridge.pack;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

public record DownloadResult(
        boolean success,
        boolean cancelled,
        Path stagingDir,
        Path zipPath,
        int files,
        long bytes,
        List<DownloadProgress.Error> errors,
        String message,
        Duration duration
) {
    public static DownloadResult failure(Path stagingDir, String message, List<DownloadProgress.Error> errors,
                                         Duration duration) {
        return new DownloadResult(false, false, stagingDir, null, 0, 0,
                errors == null ? List.of() : errors, message, duration);
    }
}
