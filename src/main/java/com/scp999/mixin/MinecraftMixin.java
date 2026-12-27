package com.scp999.mixin;

import com.scp999.client.Scp999Client;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void scp999$release(CallbackInfo ci) {
        if (Scp999Client.tryRelease((Minecraft) (Object) this)) {
            ci.cancel();
        }
    }
}
