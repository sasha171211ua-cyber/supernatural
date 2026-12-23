package com.supernatural.client;

import com.supernatural.SupernaturalMod;
import com.supernatural.entity.GhostEntity;
import com.supernatural.ghost.GhostType;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

import java.util.EnumMap;
import java.util.Map;

public class GhostRenderer extends MobEntityRenderer<GhostEntity, GhostModel> {
    private final Map<GhostType, GhostModel> models = new EnumMap<>(GhostType.class);

    public GhostRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new GhostModel(GhostType.NORMAL), 0.4f);
        for (GhostType t : GhostType.values()) models.put(t, new GhostModel(t));
        addFeature(new GhostGlow(this));
        addFeature(new GhostFire(this));
    }

    @Override
    public void render(GhostEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertices, int light) {
        model = models.get(entity.getGhostType());
        super.render(entity, yaw, tickDelta, matrices, vertices, light);
    }

    @Override
    protected void scale(GhostEntity entity, MatrixStack matrices, float amount) {
        float s = switch (entity.getGhostType()) {
            case STRONG -> 0.41f;
            case ANCIENT -> 0.42f;
            case PEACEFUL -> 0.37f;
            default -> 0.39f;
        };
        matrices.scale(s, s, s);
    }

    @Override
    public Identifier getTexture(GhostEntity entity) {
        return SupernaturalMod.id("textures/entity/ghost_" + entity.getGhostType().id + ".png");
    }

    @Override
    protected RenderLayer getRenderLayer(GhostEntity entity, boolean showBody, boolean translucent, boolean showOutline) {
        if (!showBody || showOutline) return super.getRenderLayer(entity, showBody, translucent, showOutline);
        return RenderLayer.getEntityTranslucent(getTexture(entity));
    }
}