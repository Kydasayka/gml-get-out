package ru.gml.gmlgetout.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.TimeFormat;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongConsumer;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Atomic ZIP writer with explicit ZIP-slip protection. It never extracts, only packages. */
public final class ZipPackager {
    public record Options(
            String profile,
            String revision,
            String platform,
            boolean deflate,
            boolean includeManifest,
            boolean includeReport,
            boolean includeReadme,
            JsonElement manifest,
            JsonObject report
    ) {
    }

    public record Result(Path zip, int entries, long bytes) {
    }

    private ZipPackager() {
    }

    public static Result create(Path stagingDir, Path zipTarget, Options options, CancellationToken token,
                                LongConsumer progress) throws IOException {
        if (stagingDir == null || !Files.isDirectory(stagingDir, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Staging directory does not exist");
        }
        Path staging = stagingDir.toAbsolutePath().normalize();
        Path target = zipTarget.toAbsolutePath().normalize();
        Path part = target.resolveSibling(target.getFileName() + ".part");
        IO.ensureDirectory(target.getParent());
        Files.deleteIfExists(part);

        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(staging)) {
            stream.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> !path.toAbsolutePath().normalize().equals(target))
                    .filter(path -> !path.toAbsolutePath().normalize().equals(part))
                    .filter(path -> !Files.isSymbolicLink(path))
                    .sorted()
                    .forEach(files::add);
        }

        Set<String> added = new HashSet<>();
        long totalBytes = 0;
        int entries = 0;
        try {
            try (OutputStream fileOut = Files.newOutputStream(part, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
                 ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(fileOut))) {
                zip.setLevel(options.deflate() ? Deflater.DEFAULT_COMPRESSION : Deflater.NO_COMPRESSION);
                for (Path file : files) {
                    token.throwIfCancelled();
                    String relative = staging.relativize(file).toString().replace('\\', '/');
                    String entryName = PathSafety.sanitizeZipEntry(relative);
                    if (!added.add(entryName.toLowerCase(Locale.ROOT))) {
                        continue;
                    }
                    entries++;
                    totalBytes += writeFile(zip, entryName, file, options.deflate());
                    if (progress != null) {
                        progress.accept(totalBytes);
                    }
                }
                if (options.includeManifest() && options.manifest() != null
                        && added.add("manifest.json")) {
                    byte[] bytes = Json.PRETTY.toJson(options.manifest()).getBytes(StandardCharsets.UTF_8);
                    entries++;
                    totalBytes += writeBytes(zip, "manifest.json", bytes, options.deflate());
                }
                if (options.includeReport() && options.report() != null && added.add("download-report.json")) {
                    byte[] bytes = Json.PRETTY.toJson(options.report()).getBytes(StandardCharsets.UTF_8);
                    entries++;
                    totalBytes += writeBytes(zip, "download-report.json", bytes, options.deflate());
                }
                if (options.includeReadme() && added.add("readme.txt")) {
                    byte[] bytes = readme(options).getBytes(StandardCharsets.UTF_8);
                    entries++;
                    totalBytes += writeBytes(zip, "README.txt", bytes, options.deflate());
                }
                zip.finish();
            }
            IO.atomicMove(part, target);
            return new Result(target, entries, totalBytes);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(part);
            throw e;
        }
    }

    private static long writeFile(ZipOutputStream zip, String name, Path file, boolean deflate) throws IOException {
        long size = Files.size(file);
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(Files.getLastModifiedTime(file).toMillis());
        if (deflate) {
            entry.setMethod(ZipEntry.DEFLATED);
        } else {
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(size);
            entry.setCompressedSize(size);
            entry.setCrc(crc(file));
        }
        zip.putNextEntry(entry);
        long written = 0;
        try (InputStream input = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                zip.write(buffer, 0, read);
                written += read;
            }
        }
        zip.closeEntry();
        return written;
    }

    private static long writeBytes(ZipOutputStream zip, String name, byte[] bytes, boolean deflate) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(Instant.now().toEpochMilli());
        if (deflate) {
            entry.setMethod(ZipEntry.DEFLATED);
        } else {
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(bytes.length);
            entry.setCompressedSize(bytes.length);
            CRC32 crc = new CRC32();
            crc.update(bytes);
            entry.setCrc(crc.getValue());
        }
        zip.putNextEntry(entry);
        zip.write(bytes);
        zip.closeEntry();
        return bytes.length;
    }

    private static long crc(Path file) throws IOException {
        CRC32 crc = new CRC32();
        try (InputStream input = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read > 0) {
                    crc.update(buffer, 0, read);
                }
            }
        }
        return crc.getValue();
    }

    private static String readme(Options options) {
        return """
                GML: Get Out! server pack
                ======================
                Profile:  %s
                Revision: %s
                Platform: %s
                Created:  %s

                This archive was produced by GML: Get Out! from the server profile manifest.
                Extract it next to your Minecraft installation, or use it as a clean
                profile folder. Do not copy it over saves, options.txt or personal configs.

                The archive contains a manifest and a download report when enabled.
                Mods are not loaded by GML: Get Out! itself; restart Minecraft after
                installing or enabling files.

                Only use GML: Get Out! on servers whose owner explicitly allows an
                alternative client.
                """.formatted(options.profile(), options.revision(), options.platform(), TimeFormat.nowIso());
    }
}
