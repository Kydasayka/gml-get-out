package ru.gml.gmlgetout.pack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Path and ZIP entry validation. Every write below a download root goes through safeResolve; symlinks/junctions that
 * escape the root are rejected by real-path checks.
 */
public final class PathSafety {
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "con", "prn", "aux", "nul",
            "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9"
    );

    private PathSafety() {
    }

    public static final class UnsafePathException extends IOException {
        public UnsafePathException(String message) {
            super(message);
        }
    }

    public static Path safeResolve(Path root, String relative) throws IOException {
        if (root == null) {
            throw new UnsafePathException("Root directory is null");
        }
        String clean = validateRelative(relative);
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Files.createDirectories(normalizedRoot);
        Path realRoot = normalizedRoot.toRealPath(LinkOption.NOFOLLOW_LINKS);
        Path target = normalizedRoot.resolve(clean).normalize();
        if (!target.startsWith(normalizedRoot)) {
            throw new UnsafePathException("Path escapes root: " + relative);
        }
        rejectExistingSymlinks(realRoot, target);
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
            Path realParent = parent.toRealPath();
            if (!realParent.startsWith(realRoot)) {
                throw new UnsafePathException("Parent resolves outside root: " + relative);
            }
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(target)) {
            throw new UnsafePathException("Symlink targets are not allowed: " + relative);
        }
        return target;
    }

    public static String validateRelative(String relative) throws UnsafePathException {
        if (relative == null || relative.isBlank()) {
            throw new UnsafePathException("Empty path");
        }
        String value = relative.replace('\\', '/');
        if (value.indexOf('\0') >= 0) {
            throw new UnsafePathException("NUL byte in path");
        }
        if (value.startsWith("/") || value.startsWith("//")) {
            throw new UnsafePathException("Absolute path is not allowed: " + relative);
        }
        if (value.matches("^[A-Za-z]:.*")) {
            throw new UnsafePathException("Drive-qualified path is not allowed: " + relative);
        }
        Set<String> seen = new HashSet<>();
        String[] parts = value.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".")) {
                throw new UnsafePathException("Empty or dot path segment: " + relative);
            }
            if (part.equals("..")) {
                throw new UnsafePathException("Parent traversal is not allowed: " + relative);
            }
            if (part.indexOf('\0') >= 0 || part.indexOf(':') >= 0) {
                throw new UnsafePathException("Invalid path segment: " + part);
            }
            if (part.endsWith(".") || part.endsWith(" ")) {
                throw new UnsafePathException("Trailing dot/space is not allowed: " + part);
            }
            if (part.length() > 255) {
                throw new UnsafePathException("Path segment is too long");
            }
            String lower = part.toLowerCase(Locale.ROOT);
            if (WINDOWS_RESERVED.contains(lower) || WINDOWS_RESERVED.contains(lower.replaceFirst("\\..*$", ""))) {
                throw new UnsafePathException("Reserved Windows name: " + part);
            }
            if (!seen.add(lower)) {
                // Duplicate segments are legal, but keeping this check documents Windows case folding.
                seen.add(lower);
            }
        }
        return String.join("/", parts);
    }

    public static String sanitizeZipEntry(String name) throws UnsafePathException {
        if (name == null) {
            throw new UnsafePathException("Empty ZIP entry");
        }
        String value = name.replace('\\', '/');
        while (value.startsWith("./")) {
            value = value.substring(2);
        }
        if (value.isBlank()) {
            throw new UnsafePathException("Empty ZIP entry");
        }
        if (value.startsWith("/") || value.startsWith("//") || value.matches("^[A-Za-z]:.*")) {
            throw new UnsafePathException("Absolute ZIP entry: " + name);
        }
        String[] parts = value.split("/", -1);
        StringBuilder result = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".")) {
                throw new UnsafePathException("Invalid ZIP entry: " + name);
            }
            if (part.equals("..") || part.indexOf(':') >= 0 || part.indexOf('\0') >= 0) {
                throw new UnsafePathException("ZIP slip attempt: " + name);
            }
            if (part.endsWith(".") || part.endsWith(" ") || part.length() > 255) {
                throw new UnsafePathException("Invalid ZIP entry segment: " + part);
            }
            String lower = part.toLowerCase(Locale.ROOT);
            if (WINDOWS_RESERVED.contains(lower)) {
                throw new UnsafePathException("Reserved ZIP entry name: " + part);
            }
            if (!result.isEmpty()) {
                result.append('/');
            }
            result.append(part);
        }
        return result.toString();
    }

    public static boolean isInside(Path root, Path candidate) {
        if (root == null || candidate == null) {
            return false;
        }
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Path normalizedCandidate = candidate.toAbsolutePath().normalize();
        return normalizedCandidate.startsWith(normalizedRoot);
    }

    public static boolean isInsideReal(Path root, Path candidate) throws IOException {
        if (root == null || candidate == null) {
            return false;
        }
        Path realRoot = root.toAbsolutePath().normalize().toRealPath();
        Path realCandidate = candidate.toAbsolutePath().normalize();
        if (Files.exists(realCandidate)) {
            realCandidate = realCandidate.toRealPath();
        } else {
            Path parent = realCandidate.getParent();
            if (parent != null && Files.exists(parent)) {
                realCandidate = parent.toRealPath().resolve(realCandidate.getFileName());
            }
        }
        return realCandidate.startsWith(realRoot);
    }

    public static Path safeGameFile(Path gameDir, String relative) throws IOException {
        return safeResolve(gameDir, relative);
    }

    private static void rejectExistingSymlinks(Path realRoot, Path target) throws IOException {
        Path current = realRoot;
        Path relative = realRoot.relativize(target.toAbsolutePath().normalize());
        for (Path part : relative) {
            current = current.resolve(part);
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isSymbolicLink(current)) {
                    throw new UnsafePathException("Symlink in path: " + relative);
                }
                Path real = current.toRealPath();
                if (!real.startsWith(realRoot)) {
                    throw new UnsafePathException("Path resolves outside root: " + relative);
                }
            }
        }
    }
}
