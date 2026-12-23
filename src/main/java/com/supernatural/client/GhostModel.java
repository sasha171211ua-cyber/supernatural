package com.supernatural.client;

import com.supernatural.entity.GhostAnim;
import com.supernatural.entity.GhostAnim.State;
import com.supernatural.entity.GhostEntity;
import com.supernatural.ghost.GhostType;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.util.math.MatrixStack;

/**
 * Привид без ніг: каптур із заглибленим обличчям, руки з ліктями й хвіст із трьох частин.
 * Одиниця моделі = піксель текстури, справжній розмір задає GhostRenderer.
 */
public class GhostModel extends EntityModel<GhostEntity> {
    private final GhostType type;
    private final ModelPart root, torso, head, armR, armL, foreR, foreL, skirt, tail, tip;
    private final ModelPart[] parts;
    private float delta;
    private float alpha = 1;
    private float charred; // 0–1: наскільки обвуглилось тіло, поки горить

    public GhostModel(GhostType type) {
        this.type = type;
        root = build(type).createModel().getChild("root");
        torso = root.getChild("torso");
        head = torso.getChild("head");
        armR = torso.getChild("arm_r");
        armL = torso.getChild("arm_l");
        foreR = armR.getChild("fore");
        foreL = armL.getChild("fore");
        skirt = root.getChild("skirt");
        tail = skirt.getChild("tail");
        tip = tail.getChild("tip");
        parts = new ModelPart[]{root, torso, head, armR, armL, foreR, foreL, skirt, tail, tip};
    }

    private static TexturedModelData build(GhostType type) {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot().addChild("root", ModelPartBuilder.create(), ModelTransform.pivot(0, -19, 0));
        ModelPartBuilder chest = ModelPartBuilder.create().uv(150, 0).cuboid(-10, -22, -5.5f, 20, 22, 11);
        if (type == GhostType.STRONG) chest.uv(112, 68).cuboid(-20, -25, -7.5f, 40, 15, 15); // хутро на плечах
        ModelPartData torso = root.addChild("torso", chest, ModelTransform.pivot(0, 0, 0));

        ModelPartBuilder skull = ModelPartBuilder.create()
                .uv(80, 0).cuboid(-9, -19, -8.5f, 18, 18, 17)
                .uv(0, 0).cuboid(-10, -20, -10, 20, 20, 20, new Dilation(0.25f));
        if (type == GhostType.ANCIENT) { // роги
            for (float z : new float[]{-1, 0}) {
                skull.uv(186, 56).cuboid(-18, -30, z, 16, 12, 0);
                skull.uv(218, 56).cuboid(2, -30, z, 16, 12, 0);
            }
        }
        ModelPartData head = torso.addChild("head", skull, ModelTransform.pivot(0, -22, 0));
        if (type == GhostType.ANCIENT) { // морда оленячого черепа: звужується вперед, щелепа окремо
            head.addChild("snout", ModelPartBuilder.create()
                    .uv(0, 98).cuboid(-4, 0, -4, 8, 5, 4)
                    .uv(26, 98).cuboid(-3, 0.5f, -6, 6, 4, 2)
                    .uv(44, 98).cuboid(-2, 1, -8, 4, 3, 2), ModelTransform.of(0, -8.5f, -8.5f, 0.1f, 0, 0));
            head.addChild("jaw", ModelPartBuilder.create()
                    .uv(58, 98).cuboid(-2, 0, -6, 4, 1, 6), ModelTransform.of(0, -3.2f, -8.5f, 0.24f, 0, 0));
        }

        arm(torso, "arm_r", -1, 0, 28, 170);
        arm(torso, "arm_l", 1, 56, 84, 178);

        ModelPartData skirt = root.addChild("skirt", ModelPartBuilder.create()
                .uv(0, 40).cuboid(-10, 0, -5.5f, 20, 14, 11, new Dilation(0.2f)), ModelTransform.pivot(0, 0, 0));
        int w = tailWidth(type);
        ModelPartData tail = skirt.addChild("tail", ModelPartBuilder.create()
                .uv(62, 40).cuboid(-w / 2f, 0, -5, w, 16, 10), ModelTransform.pivot(0, 12, 0));
        tail.addChild("tip", ModelPartBuilder.create()
                .uv(122, 40).cuboid(-8, 0, -4, 16, 15, 8), ModelTransform.pivot(0, 15, 0));
        return TexturedModelData.of(data, 256, 128);
    }

    private static void arm(ModelPartData torso, String name, int side, int uUpper, int uFore, int uFringe) {
        ModelPartData upper = torso.addChild(name, ModelPartBuilder.create()
                .uv(uUpper, 68).cuboid(-3.5f, -2, -3.5f, 7, 20, 7), ModelTransform.pivot(13.5f * side, -20, 0));
        upper.addChild("fore", ModelPartBuilder.create()
                .uv(uFore, 68).cuboid(-3.5f, 0, -3.5f, 7, 20, 7)
                .uv(uFringe, 40).cuboid(side < 0 ? -7.5f : 3.5f, 0, 0, 4, 20, 0), ModelTransform.pivot(0, 18, 0));
    }

    private static int tailWidth(GhostType type) {
        return switch (type) {
            case NORMAL -> 16;
            case PEACEFUL -> 20;
            default -> 18;
        };
    }

    @Override
    public void animateModel(GhostEntity entity, float limbAngle, float limbDistance, float tickDelta) {
        delta = tickDelta;
    }

    @Override
    public void setAngles(GhostEntity entity, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        pose(entity.anim, delta, age + entity.getId() * 37 % 400, headYaw, headPitch);
    }

    /** Поза на цей кадр. Кути в радіанах: нахил уперед — додатний, рука вперед — від'ємна. */
    public void pose(GhostAnim a, float delta, float t, float headYaw, float headPitch) {
        for (ModelPart p : parts) {
            p.resetTransform();
            p.xScale = p.yScale = p.zScale = 1;
            p.visible = true;
        }
        float chase = a.weight(State.CHASE, delta), dash = a.weight(State.DASH, delta), windup = a.weight(State.WINDUP, delta);
        float retreat = a.weight(State.RETREAT, delta), blow = a.weight(State.BLOW, delta);
        float calm = 1 - Math.min(1, chase + dash + windup + retreat);
        alpha = (type == GhostType.PEACEFUL ? 0.82f : 0.92f) * (1 - 0.5f * retreat);

        // тулуб: ширяння, нахил у погоні, ривок
        root.pivotY += sin(t * 0.09f) * 1.6f;
        root.roll = sin(t * 0.05f) * 0.03f;
        torso.pitch = 0.04f + sin(t * 0.07f) * 0.02f + chase * 0.34f + dash * 0.75f - windup * 0.4f + retreat * 0.7f;
        head.pitch = clamp(headPitch, -40, 40) * 0.0105f - torso.pitch * 0.8f + retreat * 0.9f;
        head.yaw = clamp(headYaw, -60, 60) * 0.0175f;
        head.roll = sin(t * 0.06f) * 0.05f + chase * sin(t * 0.21f) * 0.07f;

        // руки
        for (int side = -1; side <= 1; side += 2) {
            ModelPart arm = side < 0 ? armR : armL, fore = side < 0 ? foreR : foreL;
            float wave = sin(t * 0.13f + side * 1.1f);
            arm.pitch = calm * sin(t * 0.07f + side) * 0.08f - chase * (1.55f + wave * 0.16f) - dash * 2.25f
                    + windup * 0.7f - retreat * 0.95f;
            arm.roll = -side * (calm * (0.08f + sin(t * 0.06f) * 0.03f) + windup * 0.55f + dash * 0.12f);
            arm.yaw = side * (chase * 0.06f + retreat * 0.45f);
            fore.pitch = -calm * (0.18f + wave * 0.05f) - chase * (0.22f - wave * 0.14f) - windup * 0.7f - retreat * 1.25f;
        }

        // хвіст відстає від тулуба хвилею
        float speed = 0.1f, sway = 1 + chase * 0.8f + dash;
        skirt.pitch = sin(t * speed - 0.5f) * 0.04f * sway + chase * 0.3f + dash * 0.85f - windup * 0.3f - retreat * 0.8f;
        tail.pitch = sin(t * speed - 1.4f) * 0.09f * sway + chase * 0.28f + dash * 0.35f - windup * 0.25f - retreat * 0.55f;
        tip.pitch = sin(t * speed - 2.4f) * 0.14f * sway + chase * 0.22f + dash * 0.2f - windup * 0.3f - retreat * 0.5f;
        skirt.roll = sin(t * 0.08f - 0.6f) * 0.03f;
        tail.roll = sin(t * 0.08f - 1.5f) * 0.07f * sway;
        tip.roll = sin(t * 0.08f - 2.6f) * 0.12f * sway;

        slash(a.slash(delta), a.leftArm());
        breathe(blow * a.progress(GhostAnim.BLOW_TICKS, delta), a.exhale(delta));
        float hurt = a.hurt(delta);
        if (hurt < 1) {
            float k = (1 - hurt) * (1 - hurt);
            torso.pitch -= 0.45f * k;
            head.pitch -= 0.3f * k;
            root.roll += sin(t * 2.6f) * 0.12f * k;
        }
        float tp = a.teleport(delta);
        if (tp < 1) { // проявляється на новому місці: з тонкої смуги
            float k = smooth(tp);
            root.xScale = root.zScale = 0.15f + 0.85f * k;
            root.yScale = 1.35f - 0.35f * k;
            alpha *= tp;
        }
        if (a.state() == State.APPEAR) rise(a.progress(GhostAnim.APPEAR_TICKS, delta));
        charred = 0;
        if (a.state() == State.DYING) {
            charred = smooth(a.progress(GhostAnim.DYING_TICKS, delta) / 0.18f);
            float p = a.progress(GhostAnim.DYING_TICKS, delta);
            if (type == GhostType.PEACEFUL) ascend(p); else dissolve(p, t);
        }
    }

    /** Удар: замах угору й різкий помах навскіс. */
    private void slash(float s, boolean left) {
        if (s >= 1) return;
        int side = left ? 1 : -1;
        ModelPart arm = left ? armL : armR, fore = left ? foreL : foreR;
        float in = smooth(s / 0.25f), out = smooth((s - 0.6f) / 0.4f), k = in * (1 - out);
        float hit = smooth((s - 0.25f) / 0.25f);
        arm.pitch += (lerp(hit, -3.0f, -1.0f) - arm.pitch) * k;
        arm.yaw += (lerp(hit, 0.0f, side * 0.75f) - arm.yaw) * k;
        fore.pitch += (lerp(hit, -0.7f, -0.05f) - fore.pitch) * k;
        torso.yaw += lerp(hit, side * -0.3f, side * 0.4f) * k;
        torso.pitch += lerp(hit, -0.12f, 0.22f) * k;
        head.yaw -= torso.yaw * 0.8f;
    }

    /** Давній набирає подих (груди роздуваються), потім видихає на сіль. */
    private void breathe(float in, float out) {
        if (in > 0) {
            float k = smooth(in);
            torso.pitch -= 0.38f * k;
            head.pitch -= 0.35f * k;
            torso.xScale = 1 + 0.1f * k;
            torso.zScale = 1 + 0.3f * k;
            armR.roll += 0.6f * k;
            armL.roll -= 0.6f * k;
        }
        if (out < 1) {
            float k = sin(out * (float) Math.PI);
            torso.pitch += 0.5f * k;
            head.pitch -= 0.25f * k;
            armR.pitch += 1.6f * k;
            armL.pitch += 1.6f * k;
        }
    }

    /** Поява: піднімається із землі з витягнутими вгору руками. */
    private void rise(float p) {
        float k = smooth(p), up = 1 - smooth((p - 0.45f) / 0.55f);
        root.pivotY += (1 - k) * 74;
        armR.pitch -= 2.7f * up;
        armL.pitch -= 2.7f * up;
        head.pitch -= 0.4f * up;
        alpha *= Math.min(1, p * 1.6f);
    }

    /** Поразка: вигинається й розсипається знизу вгору. */
    private void dissolve(float p, float t) {
        float k = smooth(p / 0.22f), shake = sin(t * 2.7f) * 0.05f * k;
        torso.pitch = lerp(k, torso.pitch, -0.5f);
        head.pitch = lerp(k, head.pitch, -0.6f);
        head.roll += shake;
        root.roll += shake * 0.5f;
        root.pivotY -= smooth(p) * 9;
        for (int side = -1; side <= 1; side += 2) {
            ModelPart arm = side < 0 ? armR : armL, fore = side < 0 ? foreR : foreL;
            arm.pitch = lerp(k, arm.pitch, 0.35f);
            arm.roll = lerp(k, arm.roll, -side * 1.25f);
            fore.pitch = lerp(k, fore.pitch, -0.35f + shake * 2);
        }
        fade(tip, p, 0.22f, 0.42f);
        fade(tail, p, 0.34f, 0.54f);
        fade(skirt, p, 0.46f, 0.66f);
        fade(foreR, p, 0.5f, 0.68f);
        fade(foreL, p, 0.54f, 0.72f);
        fade(armR, p, 0.62f, 0.78f);
        fade(armL, p, 0.66f, 0.82f);
        fade(torso, p, 0.8f, 1.0f);
        alpha *= 1 - 0.35f * p;
    }

    /** Мирний: розводить руки, підноситься й тане у світлі. */
    private void ascend(float p) {
        float k = smooth(p / 0.3f);
        root.pivotY -= smooth(p) * 44;
        head.pitch = lerp(k, head.pitch, -0.35f);
        armR.roll = lerp(k, armR.roll, 0.95f);
        armL.roll = lerp(k, armL.roll, -0.95f);
        armR.pitch = lerp(k, armR.pitch, -0.45f);
        armL.pitch = lerp(k, armL.pitch, -0.45f);
        alpha *= 1 - smooth((p - 0.35f) / 0.62f);
    }

    private static void fade(ModelPart part, float p, float from, float to) {
        float k = 1 - smooth((p - from) / (to - from));
        part.visible = k > 0.03f;
        part.yScale = k;
        part.xScale = part.zScale = 0.35f + 0.65f * k;
    }

    private static float sin(float v) {
        return (float) Math.sin(v);
    }

    private static float smooth(float v) {
        float k = clamp(v, 0, 1);
        return k * k * (3 - 2 * k);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float lerp(float k, float from, float to) {
        return from + (to - from) * k;
    }

    public float alpha() {
        return alpha;
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, int color) {
        int a = Math.round((color >>> 24) * alpha);
        float k = 1 - 0.68f * charred;
        int r = Math.round((color >> 16 & 255) * k), g = Math.round((color >> 8 & 255) * k * k), b = Math.round((color & 255) * k * k);
        root.render(matrices, vertices, light, overlay, a << 24 | r << 16 | g << 8 | b);
    }

    /** Шар світіння складається з кольором під ним, тому прозорість тут — це яскравість. */
    public void renderGlow(MatrixStack matrices, VertexConsumer vertices, int overlay, float power) {
        int c = Math.round(255 * clamp(alpha * power, 0, 1));
        root.render(matrices, vertices, 0xF000F0, overlay, 0xFF000000 | c << 16 | c << 8 | c);
    }

    public static final int FIRE_FRAMES = 8;

    /** Полум'я на тілі: кадри лежать у текстурі один під одним. */
    public void renderFire(MatrixStack matrices, VertexConsumer vertices, int overlay, float power, int frame) {
        renderGlow(matrices, new Frame(vertices, frame, FIRE_FRAMES), overlay, power);
    }

    /** Переносить координати текстури на потрібний кадр. */
    private record Frame(VertexConsumer to, int frame, int frames) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(float x, float y, float z) {
            to.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            to.color(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer texture(float u, float v) {
            to.texture(u, (v + frame) / frames);
            return this;
        }

        @Override
        public VertexConsumer overlay(int u, int v) {
            to.overlay(u, v);
            return this;
        }

        @Override
        public VertexConsumer light(int u, int v) {
            to.light(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            to.normal(x, y, z);
            return this;
        }
    }
}