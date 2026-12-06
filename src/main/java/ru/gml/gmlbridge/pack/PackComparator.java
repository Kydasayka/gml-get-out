package ru.gml.gmlbridge.pack;

import ru.gml.gmlbridge.api.GmlModels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Pure manifest-vs-local comparison; used by the pack screen and by unit tests. */
public final class PackComparator {
    public enum Status {
        OK,
        HASH_MISMATCH,
        MISSING,
        OPTIONAL_DISABLED,
        MISSING_OPTIONAL,
        EXTRA,
        PLATFORM_OTHER
    }

    public record CatalogInfo(String name, String description, String projectUrl, String optionalComponentId) {
        public static final CatalogInfo EMPTY = new CatalogInfo("", "", "", "");
    }

    public record Row(
            GmlModels.ManifestFile file,
            LocalPackScanner.LocalFile local,
            Status status,
            GmlModels.OptionalComponent optionalComponent,
            CatalogInfo catalog
    ) {
        public String path() {
            return file == null ? (local == null ? "" : local.relativePath()) : file.path;
        }

        public String name() {
            if (catalog != null && catalog.name() != null && !catalog.name().isBlank()) {
                return catalog.name();
            }
            if (local != null && local.info() != null && !local.info().name().isBlank()) {
                return local.info().name();
            }
            if (file != null && file.path != null) {
                String path = file.path.replace('\\', '/');
                int slash = path.lastIndexOf('/');
                return slash >= 0 ? path.substring(slash + 1) : path;
            }
            return local == null ? "" : local.relativePath();
        }

        public String description() {
            return catalog == null ? "" : catalog.description();
        }

        public String projectUrl() {
            return catalog == null ? "" : catalog.projectUrl();
        }
    }

    public interface CatalogLookup {
        CatalogInfo lookup(GmlModels.ManifestFile file, GmlModels.OptionalComponent component);

        static CatalogLookup empty() {
            return (file, component) -> CatalogInfo.EMPTY;
        }
    }

    public record Summary(int ok, int missing, int mismatch, int extras, int optionalDisabled, int platformOther) {
        public int totalProblems() {
            return missing + mismatch + extras + optionalDisabled;
        }
    }

    public record Result(List<Row> rows, Summary summary) {
    }

    private PackComparator() {
    }

    public static Result compare(ManifestView view, List<LocalPackScanner.LocalFile> localFiles,
                                 Set<String> enabledOptionalIds, boolean includePlatformOther,
                                 boolean verifyHashes, CatalogLookup lookup) {
        Map<String, LocalPackScanner.LocalFile> local = new LinkedHashMap<>();
        for (LocalPackScanner.LocalFile file : localFiles) {
            local.put(normalize(file.relativePath()), file);
        }
        Set<String> enabled = enabledOptionalIds == null ? Set.of() : enabledOptionalIds;
        Map<String, GmlModels.ManifestFile> declared = new HashMap<>();
        List<Row> rows = new ArrayList<>();
        int ok = 0, missing = 0, mismatch = 0, optionalDisabled = 0, platformOther = 0;

        for (GmlModels.ManifestFile file : view.allFiles()) {
            if (file.path == null) {
                continue;
            }
            declared.put(normalize(view.localPath(file.path)), file);
            GmlModels.OptionalComponent component = file.optionalId == null ? null : view.optional(file.optionalId);
            if (view.isPlatformOther(file)) {
                if (includePlatformOther) {
                    rows.add(new Row(file, local.get(normalize(view.localPath(file.path))), Status.PLATFORM_OTHER,
                            component, lookup.lookup(file, component)));
                }
                platformOther++;
                continue;
            }
            boolean optional = file.optionalId != null && !file.optionalId.isBlank();
            if (optional && !enabled.contains(file.optionalId)) {
                optionalDisabled++;
                rows.add(new Row(file, local.get(normalize(view.localPath(file.path))), Status.OPTIONAL_DISABLED,
                        component, lookup.lookup(file, component)));
                continue;
            }
            LocalPackScanner.LocalFile found = local.get(normalize(view.localPath(file.path)));
            if (found == null || found.disabled()) {
                missing++;
                rows.add(new Row(file, found, optional ? Status.MISSING_OPTIONAL : Status.MISSING, component,
                        lookup.lookup(file, component)));
                continue;
            }
            boolean hashMismatch = false;
            if (file.size >= 0 && found.size() != file.size) {
                hashMismatch = true;
            }
            if (verifyHashes && !hashMismatch && file.hash != null && !file.hash.isBlank()
                    && found.hash() != null && !found.hash().isBlank()) {
                hashMismatch = !normalizeHash(file.hash).equals(normalizeHash(found.hash()));
            }
            if (hashMismatch) {
                mismatch++;
                rows.add(new Row(file, found, Status.HASH_MISMATCH, component, lookup.lookup(file, component)));
            } else {
                ok++;
                rows.add(new Row(file, found, Status.OK, component, lookup.lookup(file, component)));
            }
        }

        for (LocalPackScanner.LocalFile file : localFiles) {
            String relative = normalize(file.relativePath());
            if (!relative.toLowerCase(Locale.ROOT).startsWith("mods/")
                    || !relative.toLowerCase(Locale.ROOT).endsWith(".jar")
                    || file.disabled()) {
                continue;
            }
            GmlModels.ManifestFile manifestFile = declared.get(relative);
            if (manifestFile == null) {
                rows.add(new Row(null, file, Status.EXTRA, null, CatalogInfo.EMPTY));
            }
        }
        rows.sort(Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(row -> row.path() == null ? "" : row.path()));
        return new Result(List.copyOf(rows), new Summary(ok, missing, mismatch,
                (int) rows.stream().filter(row -> row.status() == Status.EXTRA).count(),
                optionalDisabled, platformOther));
    }

    private static String normalize(String path) {
        String value = path == null ? "" : path.replace('\\', '/');
        while (value.startsWith("./")) {
            value = value.substring(2);
        }
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        return value;
    }

    private static String normalizeHash(String hash) {
        String value = hash.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("b3:")) {
            value = value.substring(3);
        }
        return value;
    }
}
