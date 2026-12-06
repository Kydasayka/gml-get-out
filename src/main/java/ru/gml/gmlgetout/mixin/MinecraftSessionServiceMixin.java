package ru.gml.gmlgetout.mixin;

import com.mojang.authlib.minecraft.UserApiService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.main.GameConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * We do not proxy Mojang's user-attribute service. Returning the offline profile keeps multiplayer allowed and
 * avoids leaking the GML token to unrelated endpoints. The session service itself still uses the GML bridge.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftSessionServiceMixin {
    @Inject(method = "createUserApiService", at = @At("HEAD"), cancellable = true)
    private void gmlgetout$offlineUserApi(com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService service,
                                           GameConfig config, CallbackInfoReturnable<UserApiService> cir) {
        if (BridgeState.available()) {
            BridgeState.markMixinApplied();
            System.setProperty("gmlgetout.authlib.mixinApplied", "true");
            cir.setReturnValue(UserApiService.OFFLINE);
        }
    }
}
