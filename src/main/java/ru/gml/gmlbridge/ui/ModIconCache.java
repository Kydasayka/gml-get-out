package ru.gml.gmlbridge.ui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import ru.gml.gmlbridge.GmlBridge;
import ru.gml.gmlbridge.pack.ManifestView;
import ru.gml.gmlbridge.util.CancellationToken;
import ru.gml.gmlbridge.util.HashVerifier;

import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Small LRU of catalog icons registered as dynamic textures. */
public final class ModIconCache {
    private final Map<String, ResourceLocation> textures = new LinkedHashMap<>(32, 0.75f, true);
    private final Map<String, Boolean> loading = new java.util.HashMap<>();
    private final int maxEntries;

    public ModIconCache(int maxEntries) {
        this.maxEntries = Math.max(4, maxEntries);
    }

    public ResourceLocation get(String sourceId, ManifestView view) {
        if (sourceId == null || sourceId.isBlank() || view == null) {
            return null;
        }
        ResourceLocation existing = textures.get(sourceId);
        if (existing != null) {
            return existing;
        }
        if (loading.putIfAbsent(sourceId, true) == null) {
            GmlBridge.get().catalog().icon(view, sourceId, CancellationToken.none()).whenComplete((bytes, error) ->
                    Minecraft.getInstance().execute(() -> {
                        loading.remove(sourceId);
                        if (error != null || bytes == null || bytes.length == 0) {
                            return;
                        }
                        try {
                            NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
                            DynamicTexture texture = new DynamicTexture(image);
                            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("gmlbridge",
                                    "icons/" + HashVerifier.blake3().hex(sourceId.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                            Minecraft.getInstance().getTextureManager().register(id, texture);
                            textures.put(sourceId, id);
                            while (textures.size() > maxEntries) {
                                String eldest = textures.keySet().iterator().next();
                                ResourceLocation removed = textures.remove(eldest);
                                if (removed != null) {
                                    Minecraft.getInstance().getTextureManager().release(removed);
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }));
        }
        return null;
    }
}
