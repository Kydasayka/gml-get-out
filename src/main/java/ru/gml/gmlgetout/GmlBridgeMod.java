package ru.gml.gmlgetout;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.api.distmarker.Dist;

@Mod(GmlBridgeMod.MOD_ID)
public final class GmlBridgeMod {
    public static final String MOD_ID = "gmlgetout";
    public static final String MOD_NAME = "GML: Get Out!";
    public static final String VERSION = "1.1.0";

    public GmlBridgeMod(IEventBus modBus, ModContainer container) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            container.registerConfig(ModConfig.Type.CLIENT, ru.gml.gmlgetout.config.GmlBridgeConfig.SPEC);
            ru.gml.gmlgetout.client.GmlBridgeClient.initialize(modBus, container);
        }
    }
}
