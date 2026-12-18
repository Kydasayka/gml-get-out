package ru.gml.gmlgetout.pack;

import com.google.gson.JsonObject;
import ru.gml.gmlgetout.api.GmlApiClient;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.HashVerifier;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.TimeFormat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Resolves mod names/descriptions/project links and caches catalog icons on disk. */
public final class ModCatalogService {
    private final GmlApiClient api;
    private final Path iconDir;
    private final int cacheMinutes;
    private volatile Map<String, GmlModels.ModCatalogEntry> bySourceId = Map.of();
    private volatile Map<String, GmlModels.ModCatalogEntry> byOptionalId = Map.of();

    public ModCatalogService(GmlApiClient api, Path iconDir, int cacheMinutes) {
        this.api = api;
        this.iconDir = iconDir;
        this.cacheMinutes = Math.max(1, cacheMinutes);
    }

    public void index(ManifestView view) {
        Map<String, GmlModels.ModCatalogEntry> sources = new LinkedHashMap<>();
        Map<String, GmlModels.ModCatalogEntry> optional = new LinkedHashMap<>();
        if (view != null && view.manifest() != null && view.manifest().modCatalog != null
                && view.manifest().modCatalog.entries != null) {
            for (GmlModels.ModCatalogEntry entry : view.manifest().modCatalog.entries) {
                if (entry == null) {
                    continue;
                }
                if (entry.icon != null && entry.icon.sourceId != null) {
                    sources.put(entry.icon.sourceId, entry);
                }
                if (entry.optionalComponentId != null) {
                    optional.put(entry.optionalComponentId, entry);
                }
            }
        }
        this.bySourceId = Map.copyOf(sources);
        this.byOptionalId = Map.copyOf(optional);
    }

    public PackComparator.CatalogInfo lookup(GmlModels.ManifestFile file, GmlModels.OptionalComponent component) {
        GmlModels.ModCatalogEntry entry = null;
        if (file != null) {
            entry = bySourceId.get(file.sourceId);
        }
        if (entry == null && component != null) {
            entry = byOptionalId.get(component.optionalId);
        }
        if (entry == null) {
            return PackComparator.CatalogInfo.EMPTY;
        }
        return new PackComparator.CatalogInfo(entry.name, entry.description, entry.projectUrl,
                entry.optionalComponentId);
    }

    public String displayName(String sourceId) {
        GmlModels.ModCatalogEntry entry = bySourceId.get(sourceId);
        return entry == null || entry.name == null ? "" : entry.name;
    }

    public String projectUrl(String sourceId) {
        GmlModels.ModCatalogEntry entry = bySourceId.get(sourceId);
        return entry == null || entry.projectUrl == null ? "" : entry.projectUrl;
    }

    public GmlModels.ModCatalogEntry entry(String sourceId) {
        return bySourceId.get(sourceId);
    }

    public CompletableFuture<byte[]> icon(ManifestView view, String sourceId, CancellationToken token) {
        if (api.endpoints().vestalisCatalog() || view == null || sourceId == null || sourceId.isBlank()) {
            return CompletableFuture.completedFuture(new byte[0]);
        }
        String key = HashVerifier.blake3().hex((view.manifestId() + "|" + sourceId)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Path file = iconDir.resolve(key + ".png");
        if (Files.isRegularFile(file)) {
            try {
                Instant modified = Files.getLastModifiedTime(file).toInstant();
                if (modified.plus(Duration.ofMinutes(cacheMinutes)).isAfter(Instant.now())) {
                    return CompletableFuture.completedFuture(Files.readAllBytes(file));
                }
            } catch (IOException ignored) {
            }
        }
        return api.getBytes(api.endpoints().modIcon(view.slug(), sourceId, view.manifestId()), true, token)
                .thenApply(bytes -> {
                    if (bytes != null && bytes.length > 0 && bytes.length < 4 * 1024 * 1024) {
                        try {
                            IO.ensureDirectory(iconDir);
                            IO.atomicWrite(file, bytes);
                        } catch (IOException ignored) {
                        }
                    }
                    return bytes == null ? new byte[0] : bytes;
                });
    }

    public java.util.List<GmlModels.ModCatalogEntry> entries() {
        return java.util.List.copyOf(bySourceId.values());
    }
}
