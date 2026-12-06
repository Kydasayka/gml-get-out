package ru.gml.gmlgetout.preset;

import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.config.ConfigIO;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.util.Executor;
import ru.gml.gmlgetout.util.Http;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Applies presets, exports the current configuration and coordinates remote update checks. */
public final class PresetService {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/presets");

    public record ApplyResult(boolean success, List<String> errors, List<String> warnings) {
        public static ApplyResult ok() {
            return new ApplyResult(true, List.of(), List.of());
        }

        public static ApplyResult failed(List<String> errors) {
            return new ApplyResult(false, List.copyOf(errors), List.of());
        }

        public static ApplyResult failed(String error) {
            return failed(List.of(error));
        }
    }

    private final PresetStore store;
    private final Supplier<Http> http;
    private final Runnable reloadHook;
    private final Runnable serverChangedHook;

    public PresetService(PresetStore store, Supplier<Http> http, Runnable reloadHook) {
        this(store, http, reloadHook, null);
    }

    public PresetService(PresetStore store, Supplier<Http> http, Runnable reloadHook, Runnable serverChangedHook) {
        this.store = store;
        this.http = http;
        this.reloadHook = reloadHook;
        this.serverChangedHook = serverChangedHook;
    }

    public PresetStore store() {
        return store;
    }

    public PresetStore.LoadResult loadAll() {
        return store.loadAll(GmlBridgeConfig.PRESETS_INCLUDE_BUILTIN.get());
    }

    public PresetStore.ActiveState activeState() {
        return store.readActive();
    }

    public Preset activePreset() {
        PresetStore.ActiveState active = store.readActive();
        if (!active.valid()) {
            return null;
        }
        for (Preset preset : loadAll().presets()) {
            if (preset.id().equals(active.id())) {
                return preset;
            }
        }
        return null;
    }

    public boolean updateAvailable(Preset preset) {
        if (preset == null) {
            return false;
        }
        PresetStore.ActiveState active = store.readActive();
        return active.valid() && active.id().equals(preset.id())
                && active.version() != null && !active.version().isBlank()
                && !active.version().equals(preset.version());
    }

    /**
     * Applies a preset atomically from the user's perspective: packet rules are validated first, the previous config
     * is snapshotted, and it is restored if any value fails validation.
     */
    public synchronized ApplyResult apply(Preset preset) {
        if (preset == null) {
            return ApplyResult.failed("No preset selected");
        }
        List<String> warnings = new ArrayList<>();
        List<String> unknown = unknownKeys(preset.values());
        if (!unknown.isEmpty()) {
            return ApplyResult.failed(unknown);
        }
        PacketRules packets;
        try {
            packets = preset.hasPackets() ? PacketRules.fromJson(preset.packets()) : PacketRules.defaults();
        } catch (RuntimeException e) {
            return ApplyResult.failed("Packet rules are invalid: " + e.getMessage());
        }
        List<String> packetErrors = packets.validate();
        if (!packetErrors.isEmpty()) {
            return ApplyResult.failed(packetErrors);
        }
        if (packets.enabled() && packets.signature().enabled()) {
            warnings.add("Preset uses request signing: " + packets.signatureSummary());
        }
        if (preset.sourceUrl() != null && !preset.sourceUrl().isBlank()
                && preset.sourceUrl().startsWith("http://")) {
            warnings.add("The preset source is HTTP, not HTTPS");
        }
        var baseUrlElement = preset.values().get("backend.baseUrl");
        String baseUrl = baseUrlElement != null && baseUrlElement.isJsonPrimitive()
                ? baseUrlElement.getAsString() : "";
        if (!baseUrl.isBlank() && baseUrl.startsWith("http://")) {
            warnings.add("The preset backend uses HTTP, not HTTPS");
        }
        if ("insecure".equalsIgnoreCase(stringValue(preset.values(), "backend.tlsMode"))) {
            warnings.add("The preset disables TLS verification (backend.tlsMode=insecure)");
        }
        if ("custom".equalsIgnoreCase(stringValue(preset.values(), "backend.proxyMode"))) {
            warnings.add("The preset uses a custom HTTP proxy");
        }

        String oldBaseUrl = GmlBridgeConfig.baseUrl();
        JsonObject snapshot = ConfigIO.valuesObject(true);
        try {
            if (preset.reset()) {
                ConfigIO.resetAll();
            }
            ConfigIO.ImportResult result = ConfigIO.applyValues(preset.values());
            if (!result.success()) {
                ConfigIO.applyValues(snapshot);
                return new ApplyResult(false, result.errors(), List.copyOf(warnings));
            }
            packets.save(GmlBridgeConfig.packetsFile());
            GmlBridgeConfig.SPEC.save();
            GmlBridgeConfig.writeBootstrap();
            store.writeActive(preset);
        } catch (IOException | RuntimeException e) {
            ConfigIO.applyValues(snapshot);
            return ApplyResult.failed("Unable to apply the preset: " + e.getMessage());
        }
        if (!oldBaseUrl.equalsIgnoreCase(GmlBridgeConfig.baseUrl()) && serverChangedHook != null) {
            serverChangedHook.run();
        }
        if (reloadHook != null) {
            reloadHook.run();
        }
        return new ApplyResult(true, List.of(), List.copyOf(warnings));
    }

    public Path exportCurrent(String id, String name, String description, boolean includeSecrets)
            throws IOException {
        String presetId = Preset.sanitizeId(id);
        if (presetId.isBlank()) {
            presetId = "my-preset";
        }
        String presetName = name == null || name.isBlank() ? presetId : name.trim();
        PacketRules packets;
        try {
            packets = PacketRules.load(GmlBridgeConfig.packetsFile());
        } catch (Exception e) {
            throw new IOException("Unable to read packets.json: " + e.getMessage(), e);
        }
        Preset preset = new Preset(Preset.SCHEMA_VERSION, presetId, presetName,
                description == null ? "" : description, "1", "GML: Get Out!", "",
                List.of(), true, false, "", ConfigIO.valuesObject(includeSecrets), packets.toJson(),
                false, false, "local", Instant.now().toEpochMilli(), null);
        return preset.write(store.presetsDir(), includeSecrets);
    }

    public PacketRules currentPacketRules() {
        try {
            return PacketRules.load(GmlBridgeConfig.packetsFile());
        } catch (RuntimeException | IOException e) {
            return PacketRules.defaults();
        }
    }

    public PacketRules savePacketRules(JsonObject json) throws IOException {
        if (json == null) {
            throw new IllegalArgumentException("Packet rules JSON is empty");
        }
        PacketRules rules = PacketRules.fromJson(json);
        List<String> errors = rules.validate();
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", errors));
        }
        rules.save(GmlBridgeConfig.packetsFile());
        if (reloadHook != null) {
            reloadHook.run();
        }
        return rules;
    }

    public PacketRules resetPacketRules() throws IOException {
        PacketRules defaults = PacketRules.defaults();
        defaults.save(GmlBridgeConfig.packetsFile());
        if (reloadHook != null) {
            reloadHook.run();
        }
        return defaults;
    }

    public PresetStore.RefreshResult refresh(boolean manual) {
        Http client = http == null ? null : http.get();
        PresetStore.RefreshResult result = store.refresh(client, manual);
        if (!manual && GmlBridgeConfig.PRESETS_AUTO_APPLY_UPDATES.get()) {
            PresetStore.ActiveState active = store.readActive();
            if (active.valid()) {
                for (Preset preset : loadAll().presets()) {
                    if (preset.id().equals(active.id())
                            && preset.version() != null && !preset.version().equals(active.version())) {
                        ApplyResult applied = apply(preset);
                        if (!applied.success()) {
                            List<String> errors = new ArrayList<>(result.errors());
                            errors.add("Auto-apply " + preset.id() + ": " + String.join("; ", applied.errors()));
                            return new PresetStore.RefreshResult(result.sourcesChecked(), result.presetsUpdated(),
                                    List.copyOf(errors));
                        }
                        break;
                    }
                }
            }
        }
        return result;
    }

    public CompletableFuture<PresetStore.RefreshResult> refreshAsync(boolean manual) {
        return CompletableFuture.supplyAsync(() -> refresh(manual), Executor.api());
    }

    public void autoCheckIfDue() {
        if (!GmlBridgeConfig.PRESETS_AUTO_UPDATE.get()) {
            return;
        }
        refreshAsync(false).thenAccept(result -> {
            if (!result.errors().isEmpty()) {
                LOG.debug("Preset update check: {}", String.join("; ", result.errors()));
            }
        }).exceptionally(error -> {
            LOG.debug("Automatic preset update check failed: {}", error.getClass().getSimpleName());
            return null;
        });
    }

    private static String stringValue(JsonObject values, String key) {
        var element = values == null ? null : values.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    private static List<String> unknownKeys(JsonObject values) {
        Set<String> known = new HashSet<>();
        GmlBridgeConfig.entries().forEach(entry -> known.add(entry.fullKey()));
        List<String> unknown = new ArrayList<>();
        if (values != null) {
            for (String key : values.keySet()) {
                if (!key.startsWith("_") && !known.contains(key)) {
                    unknown.add("Unknown config key in preset: " + key);
                }
            }
        }
        return unknown;
    }

    public Path packetsFile() {
        return GmlBridgeConfig.packetsFile();
    }

    public boolean packetsFileExists() {
        return Files.isRegularFile(GmlBridgeConfig.packetsFile());
    }
}
