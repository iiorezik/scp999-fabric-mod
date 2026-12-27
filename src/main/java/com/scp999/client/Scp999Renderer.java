package com.scp999.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.scp999.Scp999Entity;
import com.scp999.Scp999Mod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Рисует настоящую модель из FBX и качает её вершины, как желе. */
public class Scp999Renderer extends EntityRenderer<Scp999Entity, Scp999RenderState> {
    private static final ResourceLocation BODY = Scp999Mod.id("textures/entity/body.png");
    private static final ResourceLocation EYE = Scp999Mod.id("textures/entity/eye.png");
    private static final ResourceLocation MESH = Scp999Mod.id("mesh/scp999.mesh");
    private static final float HEIGHT = 0.86F;
    private static final int STRIDE = 8; // x y z nx ny nz u v

    private float[] body;
    private float[] eyes;

    public Scp999Renderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.5F;
    }

    private void loadMesh() {
        if (body != null) return;
        try (InputStream stream = Minecraft.getInstance().getResourceManager().open(MESH);
             DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(stream))) {
            int bodyTriangles = in.readInt();
            int eyeTriangles = in.readInt();
            float[] b = read(in, bodyTriangles * 3 * STRIDE);
            eyes = read(in, eyeTriangles * 3 * STRIDE);
            body = b;
        } catch (IOException e) {
            throw new IllegalStateException("SCP-999: cannot load mesh", e);
        }
    }

    private static float[] read(DataInputStream in, int count) throws IOException {
        float[] data = new float[count];
        for (int i = 0; i < count; i++) data[i] = in.readFloat();
        return data;
    }

    @Override
    public Scp999RenderState createRenderState() {
        return new Scp999RenderState();
    }

    @Override
    public void extractRenderState(Scp999Entity entity, Scp999RenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.bodyRot = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        state.walk = Math.min(1.0F, entity.walkAnimation.speed(partialTick) * 2.0F);
        state.excite = Math.max(0.0F, entity.wiggleTicks - partialTick) / 30.0F;
        state.carried = entity.isCarried();
        state.hurt = entity.hurtTime > 0;
    }

    @Override
    public void render(Scp999RenderState state, PoseStack pose, MultiBufferSource buffers, int light) {
        loadMesh();
        float time = state.ageInTicks;
        float walk = state.walk;
        float excite = state.excite;

        // дыхание + подпрыгивание при ходьбе + тряска, когда гладят или щекочет
        float pulse = Mth.sin(time * 0.12F) * 0.035F
                + Mth.sin(time * 0.65F) * 0.07F * walk
                + Mth.sin(time * 1.1F) * 0.11F * excite;
        float sway = 0.025F + 0.025F * walk + 0.08F * excite;

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-state.bodyRot));
        if (state.carried) pose.scale(0.75F, 0.75F, 0.75F);

        int overlay = OverlayTexture.pack(OverlayTexture.u(0.0F), OverlayTexture.v(state.hurt));
        draw(body, buffers.getBuffer(RenderType.entityCutoutNoCull(BODY)), pose, light, overlay, time, pulse, sway);
        draw(eyes, buffers.getBuffer(RenderType.entityCutoutNoCull(EYE)), pose, light, overlay, time, pulse, sway);

        pose.popPose();
        super.render(state, pose, buffers, light);
    }

    private static void draw(float[] mesh, VertexConsumer out, PoseStack pose, int light, int overlay,
                             float time, float pulse, float sway) {
        PoseStack.Pose last = pose.last();
        float scaleY = 1.0F + pulse;
        float scaleXZ = 1.0F - pulse * 0.6F;
        for (int i = 0; i < mesh.length; i += STRIDE * 3) {
            // буфер ждёт четырёхугольники, поэтому третью вершину повторяем
            for (int corner = 0; corner < 4; corner++) {
                int o = i + Math.min(corner, 2) * STRIDE;
                float y = mesh[o + 1];
                float h = y / HEIGHT; // низ стоит на месте, верх качается сильнее
                float x = mesh[o] * scaleXZ + Mth.sin(time * 0.17F + h * 2.5F) * sway * h * h;
                float z = mesh[o + 2] * scaleXZ + Mth.cos(time * 0.13F + h * 2.0F) * sway * h * h;
                out.addVertex(last, x, y * scaleY, z)
                        .setColor(255, 255, 255, 255)
                        .setUv(mesh[o + 6], mesh[o + 7])
                        .setOverlay(overlay)
                        .setLight(light)
                        .setNormal(last, mesh[o + 3], mesh[o + 4], mesh[o + 5]);
            }
        }
    }
}
