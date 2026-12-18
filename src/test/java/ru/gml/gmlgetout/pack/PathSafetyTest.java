package ru.gml.gmlgetout.pack;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PathSafetyTest {
    @Test
    void rejectsTraversalAndAbsolutePaths() {
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("../secret"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("a/../../secret"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("/etc/passwd"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("C:\\Windows\\win.ini"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("\\\\server\\share"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("a/./b"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("a\0b"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("mods/CON.jar"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.validateRelative("mods/a:b"));
    }

    @Test
    void safeResolveStaysInsideRoot() throws Exception {
        Path root = Files.createTempDirectory("gmlgetout-path");
        Path target = null;
        try {
            target = PathSafety.safeResolve(root, "mods/example.jar");
            assertTrue(target.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize()));
            assertEquals("example.jar", target.getFileName().toString());
        } finally {
            if (target != null) {
                Files.deleteIfExists(target);
            }
            ru.gml.gmlgetout.util.IO.deleteRecursively(root);
        }
    }

    @Test
    void zipSlipIsRejected() {
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.sanitizeZipEntry("../../etc/passwd"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.sanitizeZipEntry("/absolute"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.sanitizeZipEntry("C:\\windows\\file"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.sanitizeZipEntry("a/../b"));
        assertThrows(PathSafety.UnsafePathException.class, () -> PathSafety.sanitizeZipEntry("a//b"));
        assertEquals("mods/example.jar", assertDoesNotThrow(() -> PathSafety.sanitizeZipEntry("mods\\example.jar")));
    }

    @Test
    void isInsideUsesNormalizedPaths() {
        Path root = Path.of("downloads").toAbsolutePath().normalize();
        assertTrue(PathSafety.isInside(root, root.resolve("pack").resolve("a.jar")));
        assertFalse(PathSafety.isInside(root, root.resolveSibling("downloads-evil").resolve("a.jar")));
        assertFalse(PathSafety.isInside(root, root.resolveSibling("other").resolve("a.jar")));
    }
}
