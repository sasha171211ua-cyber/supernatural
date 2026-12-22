package com.supernatural.client;

import com.supernatural.SupernaturalMod;
import com.supernatural.workshop.ModWorkshop;
import com.supernatural.workshop.RecyclerScreenHandler;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Екран переробника. Записка зліва нагадує: граніт -> збройовий метал. */
public class RecyclerScreen extends HandledScreen<RecyclerScreenHandler> {
    private static final Identifier TEXTURE = SupernaturalMod.id("textures/gui/recycler.png");

    public RecyclerScreen(RecyclerScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
    }

    @Override
    protected void init() {
        super.init();
        titleX = (backgroundWidth - textRenderer.getWidth(title)) / 2;
    }

    @Override
    protected void drawBackground(DrawContext ctx, float delta, int mouseX, int mouseY) {
        ctx.drawTexture(TEXTURE, x, y, 0, 0, backgroundWidth, backgroundHeight);
        if (handler.isLit()) {
            int k = handler.litProgress();
            ctx.drawTexture(TEXTURE, x + 56, y + 48 - k, 176, 12 - k, 14, k + 1);
        }
        ctx.drawTexture(TEXTURE, x + 79, y + 34, 176, 14, handler.progress() + 1, 16);
        ctx.drawTexture(TEXTURE, x + 5, y + 8, 176, 31, 46, 51);
        ctx.drawItem(new ItemStack(Items.GRANITE), x + 22, y + 16);
        ctx.drawItem(new ItemStack(ModWorkshop.GUNMETAL_INGOT), x + 20, y + 39);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        drawMouseoverTooltip(ctx, mouseX, mouseY);
    }
}
