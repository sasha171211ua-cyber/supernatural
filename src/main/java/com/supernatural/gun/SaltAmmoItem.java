package com.supernatural.gun;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;

import java.util.List;

/** Сольовий набій: б'є привидів як кочерга, а звичайним істотам майже не шкодить. */
public class SaltAmmoItem extends Item {
    public SaltAmmoItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.supernatural.salt_ammo.ghosts"));
        tooltip.add(Text.translatable("tooltip.supernatural.salt_ammo.mobs"));
    }
}