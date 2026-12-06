package ru.gml.gmlbridge.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import ru.gml.gmlbridge.GmlBridge;

public final class GmlBridgeClient {
    private GmlBridgeClient() {
    }

    public static void initialize(IEventBus modBus, ModContainer container) {
        modBus.addListener(GmlBridgeClient::onClientSetup);
        modBus.addListener(GmlBridgeClient::onConfigReload);
        NeoForge.EVENT_BUS.addListener(GmlMainMenuIntegration::onScreenInit);
        NeoForge.EVENT_BUS.addListener(GmlBridgeClient::onGameShuttingDown);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            GmlBridge.get().initialize();
            GmlBridgeConfigHooks.applyLanguage();
        });
    }

    private static void onConfigReload(ModConfigEvent.Reloading event) {
        GmlBridge bridge = GmlBridge.get();
        if (bridge.initialized()) {
            bridge.reload();
        }
    }

    private static void onGameShuttingDown(GameShuttingDownEvent event) {
        GmlBridge.get().shutdown();
    }

    /** Applies the UI language override without a restart when vanilla exposes a language change. */
    private static final class GmlBridgeConfigHooks {
        static void applyLanguage() {
            String configured = ru.gml.gmlbridge.config.GmlBridgeConfig.language();
            if (configured.equals("auto") || net.minecraft.client.Minecraft.getInstance() == null) {
                return;
            }
            try {
                String current = net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
                if (!current.equals(configured)) {
                    net.minecraft.client.Minecraft.getInstance().getLanguageManager().setSelected(configured);
                    net.minecraft.client.Minecraft.getInstance().reloadResourcePacks();
                }
            } catch (RuntimeException ignored) {
            }
        }
    }
}
