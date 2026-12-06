package ru.gml.gmlgetout.mixin;

import com.mojang.authlib.yggdrasil.TextureUrlChecker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows GML (and local bridge) skin hosts in addition to Mojang's domains. Authlib rejects texture payloads from
 * unknown domains, and on 1.21.1 a rejected texture means the player gets the default skin.
 */
@Mixin(TextureUrlChecker.class)
public abstract class TextureUrlCheckerMixin {
    @Inject(method = "isAllowedTextureDomain", at = @At("HEAD"), cancellable = true)
    private static void gmlgetout$allowGmlSkinDomains(String url, CallbackInfoReturnable<Boolean> cir) {
        Boolean decision = SkinDomainPolicy.check(url);
        if (decision != null) {
            BridgeState.markMixinApplied();
            System.setProperty("gmlgetout.authlib.mixinApplied", "true");
            cir.setReturnValue(decision);
        }
    }
}
