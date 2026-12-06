package ru.gml.gmlbridge.mixin;

import com.mojang.authlib.Environment;
import com.mojang.authlib.yggdrasil.YggdrasilEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Redirects authlib's resolved Environment to the local bridge without touching vanilla files. */
@Mixin(YggdrasilEnvironment.class)
public abstract class YggdrasilEnvironmentMixin {
    @Inject(method = "getEnvironment", at = @At("HEAD"), cancellable = true)
    private void gmlbridge$environment(CallbackInfoReturnable<Environment> cir) {
        String session = BridgeState.sessionHost();
        String services = BridgeState.servicesHost();
        if (session != null && services != null) {
            BridgeState.markMixinApplied();
            System.setProperty("gmlbridge.authlib.mixinApplied", "true");
            cir.setReturnValue(new Environment(session, services, "gmlbridge"));
        }
    }
}
