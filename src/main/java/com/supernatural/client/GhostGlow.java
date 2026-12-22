package com.supernatural.client;

import com.supernatural.SupernaturalMod;
import com.supernatural.entity.GhostEntity;
import com.supernatural.ghost.GhostType;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.util.math.MatrixStack;

/** Очі, жар і знаки світяться в темряві. Мирний привид не світиться. */
public class GhostGlow extends FeatureRenderer<GhostEntity, GhostModel> {
    public GhostGlow(FeatureRendererContext<GhostEntity, GhostModel> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertices, int light, GhostEntity entity, float limbAngle,
                       float limbDistance, float tickDelta, float age, float headYaw, float headPitch) {
        GhostType type = entity.getGhostType();
        if (type == GhostType.PEACEFUL || entity.isInvisible()) return;
        float pulse = 0.8f + 0.2f * (float) Math.sin(age * 0.12f);
        getContextModel().renderGlow(matrices, vertices.getBuffer(RenderLayer.getEyes(
                SupernaturalMod.id("textures/entity/ghost_" + type.id + "_glow.png"))), OverlayTexture.DEFAULT_UV, pulse);
    }
}