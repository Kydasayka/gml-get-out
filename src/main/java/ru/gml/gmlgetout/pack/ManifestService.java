package ru.gml.gmlgetout.pack;

import com.google.gson.JsonElement;
import com.google.gson.reflect.TypeToken;
import ru.gml.gmlgetout.api.GmlApiClient;
import ru.gml.gmlgetout.api.GmlApiException;
import ru.gml.gmlgetout.api.GmlEndpoints;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.Executor;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.Platform;
import ru.gml.gmlgetout.util.TimeFormat;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Catalog/manifest loader with revision/expiry-aware memory and disk caches. */
public final class ManifestService {
    public record Loaded<T>(T value, boolean fromCache, Instant fetchedAt) {
    }

    private static final Type CATALOG_TYPE = TypeToken.getParameterized(
            GmlModels.Envelope.class, TypeToken.getParameterized(
                    GmlModels.SignedData.class, GmlModels.CatalogPayload.class).getType()).getType();
    private static final Type MANIFEST_TYPE = TypeToken.getParameterized(
            GmlModels.Envelope.class, TypeToken.getParameterized(
                    GmlModels.SignedData.class, GmlModels.ManifestPayload.class).getType()).getType();
    private static final Type RUNTIME_TYPE = TypeToken.getParameterized(
            GmlModels.Envelope.class, TypeToken.getParameterized(
                    GmlModels.SignedData.class, GmlModels.JavaRuntimeManifestPayload.class).getType()).getType();

    private final GmlApiClient api;
    private final Path cacheDir;
    private final boolean cacheEnabled;
    private final int maxCacheAgeMinutes;
    private volatile Loaded<GmlModels.CatalogPayload> catalog;
    private final Map<String, Loaded<GmlModels.ManifestPayload>> manifests = new LinkedHashMap<>();
    private volatile Instant lastCatalogFetch = Instant.EPOCH;

    public ManifestService(GmlApiClient api, Path cacheDir, boolean cacheEnabled, int maxCacheAgeMinutes) {
        this.api = api;
        this.cacheDir = cacheDir;
        this.cacheEnabled = cacheEnabled;
        this.maxCacheAgeMinutes = Math.max(1, maxCacheAgeMinutes);
    }

    public CompletableFuture<Loaded<GmlModels.CatalogPayload>> catalog(boolean force, CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            Loaded<GmlModels.CatalogPayload> current = catalog;
            if (!force && current != null && fresh(current)) {
                return current;
            }
            if (!force) {
                Loaded<GmlModels.CatalogPayload> disk = readCatalogCache();
                if (disk != null && fresh(disk)) {
                    catalog = disk;
                    return disk;
                }
            }
            try {
                GmlModels.Envelope<GmlModels.SignedData<GmlModels.CatalogPayload>> envelope = api
                        .<GmlModels.Envelope<GmlModels.SignedData<GmlModels.CatalogPayload>>>get(
                                api.endpoints().catalog(), CATALOG_TYPE, true, token).join();
                GmlModels.CatalogPayload payload = payload(envelope);
                if (payload == null) {
                    throw new GmlApiException(502, "catalog_empty", "The GML backend returned an empty profile catalog");
                }
                Loaded<GmlModels.CatalogPayload> loaded = new Loaded<>(payload, false, Instant.now());
                catalog = loaded;
                lastCatalogFetch = Instant.now();
                writeCache("catalog.json", envelope);
                return loaded;
            } catch (RuntimeException e) {
                Loaded<GmlModels.CatalogPayload> stale = readCatalogCache();
                if (stale != null && withinFallbackWindow(stale)) {
                    catalog = stale;
                    return stale;
                }
                throw propagate(e);
            }
        }, Executor.api());
    }

    public CompletableFuture<Loaded<GmlModels.ManifestPayload>> manifest(String slug, boolean force, CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            String key = slug == null ? "" : slug;
            Loaded<GmlModels.ManifestPayload> current = manifests.get(key);
            if (!force && current != null && fresh(current)) {
                return current;
            }
            if (!force) {
                Loaded<GmlModels.ManifestPayload> disk = readManifestCache(key);
                if (disk != null && fresh(disk)) {
                    manifests.put(key, disk);
                    return disk;
                }
            }
            try {
                GmlModels.Envelope<GmlModels.SignedData<GmlModels.ManifestPayload>> envelope = api
                        .<GmlModels.Envelope<GmlModels.SignedData<GmlModels.ManifestPayload>>>get(
                                api.endpoints().manifest(slug), MANIFEST_TYPE, true, token).join();
                GmlModels.ManifestPayload payload = payload(envelope);
                if (payload == null) {
                    throw new GmlApiException(502, "manifest_empty", "The GML backend returned an empty manifest");
                }
                if (payload.profileSlug == null) {
                    payload.profileSlug = slug;
                }
                Loaded<GmlModels.ManifestPayload> loaded = new Loaded<>(payload, false, Instant.now());
                manifests.put(key, loaded);
                writeCache("manifest-" + IO.safeFileName(key) + ".json", envelope);
                return loaded;
            } catch (RuntimeException e) {
                Loaded<GmlModels.ManifestPayload> stale = readManifestCache(key);
                if (stale != null && withinFallbackWindow(stale)) {
                    manifests.put(key, stale);
                    return stale;
                }
                throw propagate(e);
            }
        }, Executor.api());
    }

    public CompletableFuture<Loaded<GmlModels.JavaRuntimeManifestPayload>> javaRuntimes(String slug, String manifestId,
                                                                                         Platform platform,
                                                                                         CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            GmlModels.Envelope<GmlModels.SignedData<GmlModels.JavaRuntimeManifestPayload>> envelope = api
                    .<GmlModels.Envelope<GmlModels.SignedData<GmlModels.JavaRuntimeManifestPayload>>>get(
                            api.endpoints().javaRuntimes(slug, manifestId, platform), RUNTIME_TYPE, true, token).join();
            GmlModels.JavaRuntimeManifestPayload payload = payload(envelope);
            if (payload == null) {
                throw new GmlApiException(502, "runtime_manifest_empty", "The GML backend returned an empty runtime manifest");
            }
            return new Loaded<>(payload, false, Instant.now());
        }, Executor.api());
    }

    public CompletableFuture<ManifestView> resolveView(boolean force, CancellationToken token) {
        return catalog(force, token).thenCompose(loaded -> {
            GmlModels.ProfileEntry profile = preferredProfile(loaded.value());
            if (profile == null) {
                throw new CompletionException(new GmlApiException(404, "profile_not_found",
                        "No enabled GML profile is available"));
            }
            return manifest(profile.profileSlug, force, token)
                    .thenApply(manifest -> new ManifestView(profile, manifest.value(), Platform.parse(
                            GmlBridgeConfig.DOWNLOAD_PLATFORM.get())));
        });
    }

    public GmlModels.ProfileEntry preferredProfile(GmlModels.CatalogPayload payload) {
        if (payload == null || payload.profiles == null || payload.profiles.isEmpty()) {
            return null;
        }
        String configured = GmlBridgeConfig.GAME_SESSION_PROFILE.get();
        if (configured != null && !configured.isBlank()) {
            for (GmlModels.ProfileEntry profile : payload.profiles) {
                if (configured.equalsIgnoreCase(profile.profileSlug)) {
                    return profile;
                }
            }
        }
        for (GmlModels.ProfileEntry profile : payload.profiles) {
            if (profile.enabled) {
                return profile;
            }
        }
        return payload.profiles.get(0);
    }

    public GmlModels.ProfileEntry findProfile(String slug) {
        Loaded<GmlModels.CatalogPayload> loaded = catalog;
        if (loaded == null || loaded.value().profiles == null) {
            return null;
        }
        for (GmlModels.ProfileEntry profile : loaded.value().profiles) {
            if (profile.profileSlug != null && profile.profileSlug.equalsIgnoreCase(slug)) {
                return profile;
            }
        }
        return null;
    }

    public void invalidate() {
        catalog = null;
        manifests.clear();
    }

    public List<GmlModels.ProfileEntry> profileCache() {
        Loaded<GmlModels.CatalogPayload> loaded = catalog;
        if (loaded == null || loaded.value() == null || loaded.value().profiles == null) {
            return List.of();
        }
        return List.copyOf(loaded.value().profiles);
    }

    public void invalidateManifest(String slug) {
        manifests.remove(slug == null ? "" : slug);
    }

    private static <T> T payload(GmlModels.Envelope<GmlModels.SignedData<T>> envelope) {
        if (envelope == null) {
            return null;
        }
        if (envelope.errors != null && !envelope.errors.isEmpty()) {
            GmlModels.ApiError error = envelope.errors.get(0);
            throw new GmlApiException(envelope.statusCode <= 0 ? 502 : envelope.statusCode,
                    error.errorCode, error.message, error.retryAfterSeconds, error.traceId, error.details);
        }
        if (envelope.status != null && !envelope.status.equalsIgnoreCase("OK")
                && !envelope.status.equalsIgnoreCase("SUCCESS")) {
            throw new GmlApiException(envelope.statusCode <= 0 ? 502 : envelope.statusCode,
                    "envelope_" + envelope.status.toLowerCase(java.util.Locale.ROOT),
                    envelope.message == null || envelope.message.isBlank() ? "GML envelope rejected" : envelope.message);
        }
        return envelope.data == null ? null : envelope.data.payload;
    }

    private static boolean fresh(Loaded<?> loaded) {
        if (loaded == null || loaded.fetchedAt() == null) {
            return false;
        }
        String expiry = expiry(loaded.value());
        if (expiry == null) {
            return Duration.between(loaded.fetchedAt(), Instant.now()).toMinutes() < 5;
        }
        Instant expiresAt = TimeFormat.parseInstant(expiry);
        return expiresAt != null && expiresAt.isAfter(Instant.now().plusSeconds(30));
    }

    private boolean withinFallbackWindow(Loaded<?> loaded) {
        return loaded != null && loaded.fetchedAt() != null
                && Duration.between(loaded.fetchedAt(), Instant.now()).toMinutes() <= maxCacheAgeMinutes;
    }

    private static String expiry(Object value) {
        if (value instanceof GmlModels.CatalogPayload catalogPayload) {
            return catalogPayload.expiresAt;
        }
        if (value instanceof GmlModels.ManifestPayload manifestPayload) {
            return manifestPayload.expiresAt;
        }
        return null;
    }

    private Loaded<GmlModels.CatalogPayload> readCatalogCache() {
        if (!cacheEnabled) {
            return null;
        }
        Path file = cacheDir.resolve("catalog.json");
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            GmlModels.Envelope<GmlModels.SignedData<GmlModels.CatalogPayload>> envelope = Json.fromJson(text, CATALOG_TYPE);
            GmlModels.CatalogPayload payload = envelope == null || envelope.data == null ? null : envelope.data.payload;
            if (payload == null) {
                return null;
            }
            return new Loaded<>(payload, true, Files.getLastModifiedTime(file).toInstant());
        } catch (Exception e) {
            return null;
        }
    }

    private Loaded<GmlModels.ManifestPayload> readManifestCache(String slug) {
        if (!cacheEnabled) {
            return null;
        }
        Path file = cacheDir.resolve("manifest-" + IO.safeFileName(slug) + ".json");
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            GmlModels.Envelope<GmlModels.SignedData<GmlModels.ManifestPayload>> envelope = Json.fromJson(text, MANIFEST_TYPE);
            GmlModels.ManifestPayload payload = envelope == null || envelope.data == null ? null : envelope.data.payload;
            if (payload == null) {
                return null;
            }
            return new Loaded<>(payload, true, Files.getLastModifiedTime(file).toInstant());
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String name, Object envelope) {
        if (!cacheEnabled) {
            return;
        }
        try {
            IO.atomicWriteString(cacheDir.resolve(name), Json.PRETTY.toJson(envelope));
        } catch (IOException ignored) {
            // Cache failures must not break a successful network response.
        }
    }

    private static RuntimeException propagate(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        if (current instanceof RuntimeException runtime) {
            return runtime;
        }
        return new GmlApiException(502, "manifest_failed", current.getMessage() == null ? "Manifest request failed" : current.getMessage());
    }

    public GmlEndpoints endpoints() {
        return api.endpoints();
    }
}
