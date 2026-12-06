package ru.gml.gmlbridge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.api.distmarker.Dist;

@Mod(GmlBridgeMod.MOD_ID)
public final class GmlBridgeMod {
    public static final String MOD_ID = "gmlbridge";
    public static final String MOD_NAME = "GML Bridge";
    public static final String VERSION = "1.0.0";

    public GmlBridgeMod(IEventBus modBus, ModContainer container) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            container.registerConfig(ModConfig.Type.CLIENT, ru.gml.gmlbridge.config.GmlBridgeConfig.SPEC);
            ru.gml.gmlbridge.client.GmlBridgeClient.initialize(modBus, container);
        }
    }
}
