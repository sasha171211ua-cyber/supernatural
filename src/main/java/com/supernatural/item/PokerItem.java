package com.supernatural.item;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterials;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;

import java.util.List;

/** Кочерга: єдина зброя ближнього бою, що діє на привидів. power — скільком ударам дорівнює один влучний. */
public class PokerItem extends SwordItem {
    public final float power;

    // Урон 5 (1 база + 4), швидкість атаки 1.25/с (відкат 0.8 с), міцність 250 (залізо)
    public PokerItem(float power, Item.Settings settings) {
        super(ToolMaterials.IRON, settings.attributeModifiers(SwordItem.createAttributeModifiers(ToolMaterials.IRON, 2, -2.75f)));
        this.power = power;
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        if (power > 1) tooltip.add(Text.translatable("tooltip.supernatural.poker.power", String.valueOf(power)));
        tooltip.add(Text.translatable("tooltip.supernatural.poker.cooldown"));
        super.appendTooltip(stack, context, tooltip, type);
    }
}
