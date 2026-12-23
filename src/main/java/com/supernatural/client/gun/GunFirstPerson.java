package com.supernatural.client.gun;

import com.supernatural.SupernaturalMod;
import com.supernatural.gun.GunItem;
import com.supernatural.gun.GunType;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.*;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Вигляд зброї від першої особи: рухома модель, руки гравця, анімації пострілу, перезарядки й діставання. */
public final class GunFirstPerson {
    private static final Map<String, Optional<GunModel>> MODELS = new HashMap<>();

    private static int ticks;
    private static GunItem current;
    private static int slot = -1;
    private static boolean reloading;
    private static String anim = "idle";
    private static float animStart;
    /** 1 — зброя збільшена, 0 — майже оригінальний розмір (щоб руки під час перезарядки не закривали екран). */
    private static float zoom = 1, prevZoom = 1;

    private GunFirstPerson() {
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(GunFirstPerson::tick);
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    @Override
                    public Identifier getFabricId() {
                        return SupernaturalMod.id("gun_models");
                    }

                    @Override
                    public void reload(ResourceManager manager) {
                        MODELS.clear();
                    }
                });
    }

    // ---------- стан анімації ----------
    private static void play(String name) {
        anim = name;
        animStart = ticks;
    }

    /** Сервер підтвердив постріл. */
    public static void onShot() {
        play("shoot");
    }

    private static void tick(MinecraftClient client) {
        if (client.isPaused()) return;
        ticks++;
        prevZoom = zoom;
        boolean handsBusy = anim.startsWith("reload") || anim.equals("draw");
        zoom = MathHelper.clamp(zoom + (handsBusy ? -0.25f : 0.2f), 0, 1);
        ClientPlayerEntity p = client.player;
        ItemStack stack = p == null ? ItemStack.EMPTY : p.getMainHandStack();
        if (!(stack.getItem() instanceof GunItem gun)) {
            current = null;
            reloading = false;
            return;
        }
        if (gun != current || p.getInventory().selectedSlot != slot) {
            current = gun;
            slot = p.getInventory().selectedSlot;
            reloading = false;
            play("draw");
        }
        boolean now = GunItem.isReloading(stack);
        if (now && !reloading) play(gun.gun.manualReload ? "reload_start" : "reload");
        if (!now && reloading && anim.startsWith("reload_")) play("reload_stop");
        reloading = now;
    }

    /** Час поточної анімації в секундах; наприкінці перемикає на наступну. */
    private static float advance(GunModel model, float tickDelta) {
        float now = ticks + tickDelta;
        for (int i = 0; i < 4; i++) {
            GunModel.Animation a = model.animation(anim);
            float time = Math.max(0, (now - animStart) / 20f);
            if (a == null) {
                if (anim.equals("idle")) return 0;
                anim = "idle";
                continue;
            }
            if (a.length <= 0 || time < a.length) return time;
            if (anim.equals("reload_loop") && reloading) return time % a.length;
            animStart += a.length * 20f;
            anim = anim.equals("reload_start") ? "reload_loop" : anim.equals("reload_loop") ? "reload_stop" : "idle";
        }
        return 0;
    }

    // ---------- модель ----------
    private static GunModel model(String id) {
        return MODELS.computeIfAbsent(id, k -> {
            ResourceManager rm = MinecraftClient.getInstance().getResourceManager();
            try (Reader geo = rm.openAsReader(SupernaturalMod.id("gun_models/" + k + ".geo.json"));
                 Reader an = rm.openAsReader(SupernaturalMod.id("gun_animations/" + k + ".animation.json"))) {
                return Optional.of(new GunModel(geo, an));
            } catch (Exception e) {
                System.err.println("[supernatural] Cannot load gun model " + k + ": " + e);
                return Optional.empty();
            }
        }).orElse(null);
    }

    /** Зміщення з Just Enough Guns (display.firstperson_righthand), у пікселях. */
    private static Vector3f offset(GunType gun) {
        return switch (gun) {
            case WATERPIPE_SHOTGUN -> new Vector3f(-3, 0, 2);
            case DOUBLE_BARREL_SHOTGUN -> new Vector3f(-3, -1, 2);
            case REPEATING_SHOTGUN, BOLT_ACTION_RIFLE, INFANTRY_RIFLE -> new Vector3f(-3, 0, 0);
            default -> new Vector3f(-3, 0, -3);
        };
    }

    /** Наскільки більшою за оригінал показувати зброю в руці. */
    private static float scale(GunType gun) {
        return switch (gun) {
            case REVOLVER -> 2.0f;
            case COLT -> 1.7f;
            case SEMI_AUTO_PISTOL, COMBAT_PISTOL -> 1.8f;
            case PUMP_SHOTGUN -> 1.65f;
            case HOLY_SHOTGUN -> 1.6f;
            case CUSTOM_SMG -> 1.55f;
            case INFANTRY_RIFLE -> 1.5f;
            case BOLT_ACTION_RIFLE -> 1.45f;
            case WATERPIPE_SHOTGUN, REPEATING_SHOTGUN -> 1.4f;
            case DOUBLE_BARREL_SHOTGUN -> 1.35f;
        };
    }

    // ---------- малювання ----------
    /** @return false, якщо моделі немає і зброю має намалювати сама гра */
    public static boolean render(AbstractClientPlayerEntity player, float tickDelta, float swing, ItemStack stack,
                                 float equip, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        GunItem item = (GunItem) stack.getItem();
        GunModel model = model(item.gun.id);
        if (model == null) return false;

        // поки гра ховає попередню зброю, показуємо її нерухомою
        String name = "idle";
        float time = 0;
        if (item == current) {
            time = advance(model, tickDelta);
            name = anim;
        }

        matrices.push();
        if (player.getMainArm() == Arm.LEFT) matrices.scale(-1, 1, 1);
        float root = MathHelper.sqrt(swing);
        matrices.translate(-0.4f * MathHelper.sin(root * MathHelper.PI), 0.2f * MathHelper.sin(root * MathHelper.TAU)
                - 0.6f * equip, -0.2f * MathHelper.sin(swing * MathHelper.PI));
        // лише ширина й висота: якщо збільшити й глибину, руки впираються в камеру
        float s = 1 + (scale(item.gun) - 1) * (0.3f + 0.7f * MathHelper.lerp(tickDelta, prevZoom, zoom));
        matrices.translate(0.38f, -0.34f, 0);
        matrices.scale(s, s, 1);
        matrices.translate(-0.38f, 0.34f, 0);
        Vector3f o = offset(item.gun);
        matrices.translate(0.56f + o.x / 16f, -0.51f + o.y / 16f, -0.72f + o.z / 16f);

        List<GunModel.Bone> arms = new ArrayList<>();
        List<Matrix4f> armTransforms = new ArrayList<>();
        VertexConsumer out = buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(
                SupernaturalMod.id("textures/gun/" + item.gun.id + ".png")));
        MatrixStack.Entry entry = matrices.peek();
        model.visit(model.animation(name), time, (bone, transform) -> {
            if (bone.isArm()) {
                arms.add(bone);
                armTransforms.add(transform);
                return;
            }
            Vector3f p = new Vector3f();
            for (GunModel.Quad q : bone.quads) {
                Vector3f n = transform.transformDirection(new Vector3f(q.normal)).normalize();
                for (int i = 0; i < 4; i++) {
                    transform.transformPosition(q.pos[i], p);
                    out.vertex(entry, p.x, p.y, p.z).color(255, 255, 255, 255).texture(q.u[i], q.v[i])
                            .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, n.x, n.y, n.z);
                }
            }
        });
        for (int i = 0; i < arms.size(); i++) {
            renderArm(player, arms.get(i), armTransforms.get(i), matrices, buffers, light);
        }
        matrices.pop();
        return true;
    }

    private static void renderArm(AbstractClientPlayerEntity player, GunModel.Bone bone, Matrix4f transform,
                                  MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        if (player.isInvisible() || !(MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(player)
                instanceof PlayerEntityRenderer renderer)) return;
        PlayerEntityModel<AbstractClientPlayerEntity> body = renderer.getModel();
        boolean left = bone.name.endsWith("left_arm");
        Identifier skin = player.getSkinTextures().texture();

        matrices.push();
        matrices.multiplyPositionMatrix(transform);
        matrices.peek().getNormalMatrix().rotate(transform.getNormalizedRotation(new Quaternionf()));
        matrices.scale(0.67f, 0.8f, 0.67f);
        matrices.translate(left ? -0.25f : 0.25f, -0.1f, 0.1625f);
        renderPart(left ? body.leftArm : body.rightArm, bone, matrices,
                buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(skin)), light);
        if (player.isPartVisible(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
            renderPart(left ? body.leftSleeve : body.rightSleeve, bone, matrices,
                    buffers.getBuffer(RenderLayer.getEntityTranslucent(skin)), light);
        }
        matrices.pop();
    }

    private static void renderPart(ModelPart part, GunModel.Bone bone, MatrixStack matrices, VertexConsumer out, int light) {
        ModelTransform saved = part.getTransform();
        boolean visible = part.visible;
        part.visible = true;
        part.setPivot(bone.pivotX, bone.pivotY, bone.pivotZ);
        part.setAngles(0, 0, 0);
        part.render(matrices, out, light, OverlayTexture.DEFAULT_UV);
        part.setTransform(saved);
        part.visible = visible;
    }
}
