package com.supernatural.client;

import com.supernatural.block.UrnBlock;
import com.supernatural.entity.CrumbleEntity;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import org.joml.Quaternionf;

/** Малює блок, що зникає: тремтіння, обвуглення, осідання й танення. */
public class CrumbleRenderer extends EntityRenderer<CrumbleEntity> {
    private final BlockRenderManager blocks;
    private final Random random = Random.create();

    public CrumbleRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        blocks = ctx.getBlockRenderManager();
    }

    @Override
    public Identifier getTexture(CrumbleEntity entity) {
        return SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE;
    }

    @Override
    public void render(CrumbleEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertices, int light) {
        BlockState state = entity.getState();
        if (state.isAir()) return;
        float t = entity.age + tickDelta;
        float shake = 0, tilt = 0, width = 1, height = 1, bright = 1, alpha = 1;
        switch (entity.getKind()) {
            case URN, SHATTER -> {
                if (entity.getKind() == CrumbleEntity.Kind.SHATTER) t += CrumbleEntity.BREAK;
                float k = Math.min(1, t / CrumbleEntity.BREAK);
                boolean broken = t >= CrumbleEntity.BREAK;
                if (broken) {
                    height = 1 - 0.8f * step(t, 30, 50);
                    alpha = 1 - step(t, 38, 50);
                } else {
                    shake = k;
                }
                if (state.contains(UrnBlock.CRACK)) state = state.with(UrnBlock.CRACK, broken ? 2 : t >= 12 ? 1 : 0);
            }
            case REMAINS -> {
                shake = 0.25f * (1 - step(t, 20, 40));
                bright = 1 - 0.85f * step(t, 2, 34);
                height = 1 - 0.75f * step(t, 14, 58);
                width = 1 - 0.1f * step(t, 14, 58);
                alpha = 1 - step(t, 44, 60);
                int fire = Math.round(14 * (1 - step(t, 24, 50)));
                light = LightmapTextureManager.pack(Math.max(LightmapTextureManager.getBlockLightCoordinates(light), fire),
                        LightmapTextureManager.getSkyLightCoordinates(light));
            }
            case TOMBSTONE -> {
                shake = 0.5f * (1 - step(t, 18, 30));
                tilt = 0.28f * step(t, 10, 36);
                height = 1 - 0.85f * step(t, 20, 48);
                alpha = 1 - step(t, 38, 50);
            }
        }
        if (alpha <= 0.02f) return;

        matrices.push();
        matrices.translate(Math.sin(t * 2.9) * 0.025 * shake, 0, Math.cos(t * 3.7) * 0.025 * shake);
        matrices.multiply(new Quaternionf().rotationZ((float) Math.sin(t * 2.3) * 0.09f * shake).rotateX(tilt));
        matrices.scale(width, height, width);
        matrices.translate(-0.5f, 0f, -0.5f);
        BakedModel model = blocks.getModel(state);
        VertexConsumer out = vertices.getBuffer(RenderLayer.getEntityTranslucentCull(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE));
        long seed = state.getRenderingSeed(entity.getBlockPos()); // той самий поворот, що був у блока
        for (int i = 0; i <= 6; i++) {
            Direction side = i == 6 ? null : Direction.values()[i];
            random.setSeed(seed);
            for (BakedQuad quad : model.getQuads(state, side, random)) {
                out.quad(matrices.peek(), quad, bright, bright, bright, alpha, light, OverlayTexture.DEFAULT_UV);
            }
        }
        matrices.pop();
    }

    private static float step(float t, float from, float to) {
        float k = Math.max(0, Math.min(1, (t - from) / (to - from)));
        return k * k * (3 - 2 * k);
    }
}