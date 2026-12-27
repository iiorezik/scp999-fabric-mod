package com.scp999.client;

import com.scp999.ReleasePacket;
import com.scp999.Scp999Entity;
import com.scp999.Scp999Mod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

public class Scp999Client implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Scp999Mod.SCP999, Scp999Renderer::new);
    }

    public static boolean tryRelease(Minecraft mc) {
        if (mc.player == null || mc.level == null || !mc.player.isShiftKeyDown()) return false;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Scp999Entity scp && scp.getCarrierId() == mc.player.getId()) {
                ClientPlayNetworking.send(new ReleasePacket(entity.getId()));
                return true;
            }
        }
        return false;
    }
}
