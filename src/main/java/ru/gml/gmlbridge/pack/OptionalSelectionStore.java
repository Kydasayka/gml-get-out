package ru.gml.gmlbridge.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ru.gml.gmlbridge.api.GmlModels;
import ru.gml.gmlbridge.util.IO;
import ru.gml.gmlbridge.util.Json;
import ru.gml.gmlbridge.util.TimeFormat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Optional component selection and safe .disabled file renaming. Only files inside <gameDir>/mods are touched;
 * nothing is hot-loaded. A restart is always required after a toggle.
 */
public final class OptionalSelectionStore {
    public record ToggleResult(boolean success, Set<String> enabled, List<String> warnings, List<Path> changedFiles) {
        public static ToggleResult failure(List<String> warnings, Set<String> enabled) {
            return new ToggleResult(false, enabled, warnings, List.of());
        }
    }

    private final Path gameDir;

    public OptionalSelectionStore(Path gameDir) {
        this.gameDir = gameDir.toAbsolutePath().normalize();
    }

    public Path selectionFile(ManifestView view) {
        return gameDir.resolve(".gml").resolve("profiles").resolve(IO.safeFileName(view.slug()))
                .resolve("optional-selection.v2.json");
    }

    public Set<String> enabled(ManifestView view) {
        Path file = selectionFile(view);
        if (!Files.isRegularFile(file)) {
            return new LinkedHashSet<>(view.defaultOptionalIds());
        }
        try {
            JsonObject object = Json.object(Files.readString(file));
            JsonArray array = object.has("enabled") && object.get("enabled").isJsonArray()
                    ? object.getAsJsonArray("enabled") : new JsonArray();
            Set<String> result = new LinkedHashSet<>();
            for (var element : array) {
                if (element.isJsonPrimitive()) {
                    result.add(element.getAsString());
                }
            }
            return result;
        } catch (Exception e) {
            return new LinkedHashSet<>(view.defaultOptionalIds());
        }
    }

    public void saveSelection(ManifestView view, Set<String> enabled) {
        JsonObject object = new JsonObject();
        object.addProperty("schemaVersion", 2);
        object.addProperty("profileSlug", view.slug());
        JsonArray array = new JsonArray();
        enabled.stream().sorted().forEach(array::add);
        object.add("enabled", array);
        object.addProperty("updatedAt", TimeFormat.nowIso());
        try {
            IO.atomicWriteString(selectionFile(view), Json.PRETTY.toJson(object));
        } catch (IOException e) {
            throw new IllegalStateException("Unable to save optional selection", e);
        }
    }

    public ToggleResult setEnabled(ManifestView view, Set<String> current, String optionalId, boolean enabled,
                                   boolean force) {
        GmlModels.OptionalComponent component = view.optional(optionalId);
        if (component == null) {
            return ToggleResult.failure(List.of("Unknown optional component: " + optionalId), current);
        }
        Set<String> desired = new LinkedHashSet<>(current);
        List<String> warnings = new ArrayList<>();
        if (enabled) {
            Set<String> closure = view.optionalClosure(Set.of(optionalId), true);
            for (String id : closure) {
                if (!desired.contains(id)) {
                    GmlModels.OptionalComponent dep = view.optional(id);
                    if (dep != null) {
                        warnings.add("Enabling dependency: " + safeName(dep));
                    }
                    desired.add(id);
                }
            }
            for (String id : desired) {
                GmlModels.OptionalComponent candidate = view.optional(id);
                if (candidate == null || candidate.optionalId.equals(optionalId)) {
                    continue;
                }
                if (conflicts(component, candidate) && !force) {
                    return ToggleResult.failure(List.of("Conflicts with enabled component: " + safeName(candidate)),
                            current);
                }
            }
        } else {
            for (String id : desired) {
                GmlModels.OptionalComponent candidate = view.optional(id);
                if (candidate == null) {
                    continue;
                }
                if (candidate.requires != null && candidate.requires.contains(optionalId)) {
                    return ToggleResult.failure(List.of("Required by enabled component: " + safeName(candidate)),
                            current);
                }
            }
            desired.remove(optionalId);
        }
        try {
            List<Path> changed = applyToDisk(view, current, desired);
            saveSelection(view, desired);
            warnings.add("Restart Minecraft to apply optional mod changes. Hot-loading is not supported.");
            return new ToggleResult(true, desired, List.copyOf(warnings), List.copyOf(changed));
        } catch (Exception e) {
            return ToggleResult.failure(List.of(e.getMessage() == null ? "Unable to apply optional selection" : e.getMessage()),
                    current);
        }
    }

    private List<Path> applyToDisk(ManifestView view, Set<String> current, Set<String> desired) throws IOException {
        List<Path> changed = new ArrayList<>();
        for (GmlModels.OptionalComponent component : view.optionalComponents()) {
            if (component.optionalId == null || component.filePaths == null) {
                continue;
            }
            boolean was = current.contains(component.optionalId);
            boolean now = desired.contains(component.optionalId);
            if (was == now) {
                continue;
            }
            for (String manifestPath : component.filePaths) {
                String relative = view.localPath(manifestPath);
                if (relative == null || !relative.toLowerCase(Locale.ROOT).startsWith("mods/")) {
                    continue;
                }
                Path enabledPath;
                try {
                    enabledPath = PathSafety.safeResolve(gameDir, relative);
                } catch (IOException e) {
                    throw new IOException("Unsafe optional component path: " + relative, e);
                }
                Path disabledPath = enabledPath.resolveSibling(enabledPath.getFileName() + ".disabled");
                if (now) {
                    if (Files.isRegularFile(disabledPath) && !Files.exists(enabledPath)) {
                        IO.atomicMove(disabledPath, enabledPath);
                        changed.add(enabledPath);
                    }
                } else {
                    if (Files.isRegularFile(enabledPath)) {
                        if (Files.exists(disabledPath)) {
                            throw new IOException("Cannot disable " + relative + ": .disabled file already exists");
                        }
                        IO.atomicMove(enabledPath, disabledPath);
                        changed.add(disabledPath);
                    }
                }
            }
        }
        return changed;
    }

    private static boolean conflicts(GmlModels.OptionalComponent a, GmlModels.OptionalComponent b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.conflictsWith != null && a.conflictsWith.contains(b.optionalId)) {
            return true;
        }
        if (a.conflictGroups == null || b.conflictGroups == null) {
            return false;
        }
        for (String group : a.conflictGroups) {
            if (b.conflictGroups.contains(group)) {
                return true;
            }
        }
        return false;
    }

    private static String safeName(GmlModels.OptionalComponent component) {
        return component.displayName == null || component.displayName.isBlank()
                ? component.optionalId : component.displayName;
    }
}
