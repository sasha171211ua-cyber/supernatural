package com.supernatural.client;

import com.supernatural.SupernaturalMod;
import com.supernatural.entity.GhostAnim;
import com.supernatural.entity.GhostEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.util.math.MatrixStack;

/** Полум'я на всьому тілі, поки привид згоряє: язики біжать угору по каптуру, руках і хвосту. */
public class GhostFire extends FeatureRenderer<GhostEntity, GhostModel> {
    public GhostFire(FeatureRendererContext<GhostEntity, GhostModel> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertices, int light, GhostEntity entity, float limbAngle,
                       float limbDistance, float tickDelta, float age, float headYaw, float headPitch) {
        GhostAnim anim = entity.anim;
        if (anim.state() != GhostAnim.State.DYING) return;
        getContextModel().renderFire(matrices, vertices.getBuffer(RenderLayer.getEyes(
                        SupernaturalMod.id("textures/entity/ghost_" + entity.getGhostType().id + "_fire.png"))),
                OverlayTexture.DEFAULT_UV, power(anim.progress(GhostAnim.DYING_TICKS, tickDelta)), (int) (age / 2) % GhostModel.FIRE_FRAMES);
    }

    /** Швидко охоплює тіло й згасає наприкінці. */
    public static float power(float p) {
        return Math.min(1, p / 0.12f) * (1 - Math.max(0, (p - 0.86f) / 0.14f));
    }
}