package com.supernatural.mixin.client;

import com.supernatural.client.gun.GunFirstPerson;
import com.supernatural.gun.GunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    /** Після кожного ПКМ гра «дістає» предмет знизу екрана. Для зброї це вимикаємо, інакше під час стрільби її не видно. */
    @Inject(method = "resetEquipProgress", at = @At("HEAD"), cancellable = true)
    private void supernatural$keepGunVisible(Hand hand, CallbackInfo ci) {
        var player = MinecraftClient.getInstance().player;
        if (player != null && player.getStackInHand(hand).getItem() instanceof GunItem) ci.cancel();
    }

    /** Зброю в основній руці малюємо самі: з руками й анімаціями. */
    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
    private void supernatural$renderGun(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                                        float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                                        VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        if (hand == Hand.MAIN_HAND && item.getItem() instanceof GunItem && !player.isUsingSpyglass()
                && GunFirstPerson.render(player, tickDelta, swingProgress, item, equipProgress, matrices,
                vertexConsumers, light)) {
            ci.cancel();
        }
    }
}
