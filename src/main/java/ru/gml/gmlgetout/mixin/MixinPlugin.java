package ru.gml.gmlgetout.mixin;

import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;

import java.util.List;
import java.util.Set;

/**
 * Mixin config plugin. It starts the early authlib bridge and can disable the redirect on the next launch when
 * config/authlib/useMixinAuthlibRedirect=false (mirrored into gmlgetout-bootstrap.properties).
 */
public final class MixinPlugin implements IMixinConfigPlugin {
    private boolean enabled;

    @Override
    public void onLoad(String mixinPackage) {
        try {
            if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) {
                enabled = false;
                return;
            }
        } catch (Throwable ignored) {
            // If FML is not available yet, the client-only mixin list still protects a dedicated server.
        }
        BridgeBootstrap.startEarly();
        enabled = BridgeBootstrap.started();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!enabled) {
            return false;
        }
        return mixinClassName.endsWith("YggdrasilEnvironmentMixin")
                || mixinClassName.endsWith("MinecraftSessionServiceMixin")
                || mixinClassName.endsWith("TextureUrlCheckerMixin");
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
