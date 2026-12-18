package ru.gml.gmlgetout.util;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.Set;

/** Best-effort owner-only permissions for secrets. Windows uses an ACL; POSIX uses chmod semantics. */
public final class SecureFiles {
    private SecureFiles() {
    }

    public static void restrictToOwner(Path path) {
        restrict(path, false);
    }

    public static void restrictDirectory(Path path) {
        restrict(path, true);
    }

    private static void restrict(Path path, boolean directory) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try {
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                // A directory without the execute bit cannot be traversed, so 0700 vs 0600 matters on Linux/macOS.
                Set<PosixFilePermission> permissions = PosixFilePermissions.fromString(
                        directory ? "rwx------" : "rw-------");
                Files.setPosixFilePermissions(path, permissions);
                return;
            }
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("acl")) {
                AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class);
                if (view == null) {
                    return;
                }
                UserPrincipal owner = view.getOwner();
                AclEntry entry = AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(owner)
                        .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                        .build();
                view.setAcl(java.util.List.of(entry));
            }
        } catch (IOException | SecurityException ignored) {
            // Permissions are a hardening measure; refusing to start because of a filesystem limitation is worse.
        }
    }

    public static void createPrivateDirectory(Path directory) throws IOException {
        IO.ensureDirectory(directory);
        restrictDirectory(directory);
    }
}
