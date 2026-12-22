package com.supernatural.mixin.client;

import com.supernatural.gun.GunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Після кожного ПКМ гра «дістає» предмет знизу екрана. Для зброї це вимикаємо, інакше під час стрільби її не видно. */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @Inject(method = "resetEquipProgress", at = @At("HEAD"), cancellable = true)
    private void supernatural$keepGunVisible(Hand hand, CallbackInfo ci) {
        var player = MinecraftClient.getInstance().player;
        if (player != null && player.getStackInHand(hand).getItem() instanceof GunItem) ci.cancel();
    }
}
