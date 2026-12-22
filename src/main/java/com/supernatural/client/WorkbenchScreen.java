package com.supernatural.client;

import com.supernatural.SupernaturalMod;
import com.supernatural.gun.GunItem;
import com.supernatural.gun.SaltAmmoItem;
import com.supernatural.workshop.CraftPayload;
import com.supernatural.workshop.ModWorkshop;
import com.supernatural.workshop.Station;
import com.supernatural.workshop.WorkbenchRecipe;
import com.supernatural.workshop.WorkbenchScreenHandler;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Екран верстата: вкладки, перегляд предмета і список матеріалів (розкладка з Just Enough Guns). */
public class WorkbenchScreen extends HandledScreen<WorkbenchScreenHandler> {
    private static final Identifier TEXTURE = SupernaturalMod.id("textures/gui/workbench.png");
    private static final Set<String> AMMO =
            Set.of("pistol_ammo", "shotgun_shell", "handmade_shell", "rifle_ammo", "spectre_round");

    private static final class Tab {
        final String key;
        final List<RecipeEntry<WorkbenchRecipe>> recipes = new ArrayList<>();
        int index;

        Tab(String key) {
            this.key = key;
        }
    }

    private final List<Tab> tabs = new ArrayList<>();
    private Tab current;
    private ButtonWidget craftButton;

    public WorkbenchScreen(WorkbenchScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        backgroundWidth = 275;
        backgroundHeight = 184 + 28;
        Tab weapons = new Tab("weapons"), ammo = new Tab("ammo"), stations = new Tab("stations"), misc = new Tab("misc");
        for (RecipeEntry<WorkbenchRecipe> e : WorkbenchScreenHandler.recipes(inventory.player.getWorld(), handler.station)) {
            ItemStack out = e.value().result();
            Tab t;
            if (out.getItem() instanceof GunItem) t = weapons;
            else if (out.getItem() instanceof SaltAmmoItem || AMMO.contains(Registries.ITEM.getId(out.getItem()).getPath())) t = ammo;
            else if (out.getItem() instanceof BlockItem) t = stations;
            else t = misc;
            t.recipes.add(e);
        }
        for (Tab t : List.of(weapons, ammo, stations, misc)) {
            if (!t.recipes.isEmpty()) tabs.add(t);
        }
        if (!tabs.isEmpty()) current = tabs.get(0);
    }

    private RecipeEntry<WorkbenchRecipe> selected() {
        return current == null ? null : current.recipes.get(current.index);
    }

    private ItemStack icon(Tab t) {
        return switch (t.key) {
            case "stations" -> new ItemStack(ModWorkshop.WORKBENCHES.get(Station.SCRAP));
            case "misc" -> new ItemStack(ModWorkshop.SCRAP);
            default -> t.recipes.get(0).value().result();
        };
    }

    @Override
    protected void init() {
        super.init();
        y += 28;
        titleX = 8;
        titleY = 6;
        playerInventoryTitleX = 8;
        playerInventoryTitleY = 91;
        addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> step(-1)).dimensions(x + 9, y + 18, 15, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> step(1)).dimensions(x + 153, y + 18, 15, 20).build());
        craftButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.supernatural.workbench.assemble"), b -> {
            RecipeEntry<WorkbenchRecipe> r = selected();
            if (r != null) ClientPlayNetworking.send(new CraftPayload(r.id()));
        }).dimensions(x + 175, y + 18, 90, 20).build());
        updateButton();
    }

    private void step(int d) {
        if (current != null) current.index = Math.floorMod(current.index + d, current.recipes.size());
        updateButton();
    }

    private void updateButton() {
        RecipeEntry<WorkbenchRecipe> r = selected();
        craftButton.active = r != null && client != null && client.player != null
                && r.value().hasMaterials(client.player);
    }

    @Override
    protected void handledScreenTick() {
        super.handledScreenTick();
        updateButton();
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (int i = 0; i < tabs.size(); i++) {
            if (inside(mouseX, mouseY, x + 28 * i, y - 28, 28, 28)) {
                current = tabs.get(i);
                updateButton();
                client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected boolean isClickOutsideBounds(double mouseX, double mouseY, int left, int top, int button) {
        return !inside(mouseX, mouseY, x, y - 28, 275, 212);
    }

    @Override
    protected void drawBackground(DrawContext ctx, float delta, int mouseX, int mouseY) {
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i) != current) drawTab(ctx, i, 80, 184);
        }
        ctx.drawTexture(TEXTURE, x, y, 0, 0, 173, 184);
        ctx.drawTexture(TEXTURE, x + 173, y, 78, 184, 173, 0, 1, 184, 256, 256);
        ctx.drawTexture(TEXTURE, x + 251, y, 174, 0, 24, 184);

        RecipeEntry<WorkbenchRecipe> entry = selected();
        if (entry == null) return;
        int ci = tabs.indexOf(current);
        drawTab(ctx, ci, ci == 0 ? 80 : 108, 214);

        ItemStack out = entry.value().result();
        ctx.enableScissor(x + 8, y + 17, x + 168, y + 87);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x + 88 - 24, y + 36, 0);
        ctx.getMatrices().scale(3, 3, 1);
        ctx.drawItem(out, 0, 0);
        ctx.getMatrices().pop();
        ctx.disableScissor();

        MutableText name = out.getName().copy();
        if (out.getCount() > 1) name.append(Text.literal(" x" + out.getCount()).formatted(Formatting.GOLD));
        List<net.minecraft.text.OrderedText> lines = textRenderer.wrapLines(name, 124);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            ctx.drawCenteredTextWithShadow(textRenderer, lines.get(i), x + 88, y + 20 + i * 9, 0xFFFFFF);
        }

        List<WorkbenchRecipe.Material> mats = entry.value().materials();
        for (int i = 0; i < Math.min(6, mats.size()); i++) {
            WorkbenchRecipe.Material m = mats.get(i);
            int my = y + 63 + i * 19;
            boolean enough = m.countIn(client.player.getInventory()) >= m.count();
            ctx.drawTexture(TEXTURE, x + 172, my, 0, enough ? 184 : 222, 80, 19);
            ItemStack show = shown(m);
            ctx.drawItem(show, x + 174, my + 1);
            ctx.drawItemInSlot(textRenderer, show, x + 174, my + 1);
            String s = show.getName().getString();
            if (textRenderer.getWidth(s) > 55) s = textRenderer.trimToWidth(s, 48).trim() + "...";
            ctx.drawTextWithShadow(textRenderer, s, x + 194, my + 6, 0xFFFFFF);
        }
    }

    private void drawTab(DrawContext ctx, int i, int u, int v) {
        ctx.drawTexture(TEXTURE, x + 28 * i, y - 28, u, v, 28, 32);
        ctx.drawItem(icon(tabs.get(i)), x + 28 * i + 6, y - 20);
    }

    /** Для тегів (наприклад, дошки) показує варіанти по черзі. */
    private static ItemStack shown(WorkbenchRecipe.Material m) {
        ItemStack[] all = m.ingredient().getMatchingStacks();
        if (all.length == 0) return ItemStack.EMPTY;
        return all[(int) (System.currentTimeMillis() / 1000 % all.length)].copyWithCount(m.count());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        for (int i = 0; i < tabs.size(); i++) {
            if (inside(mouseX, mouseY, x + 28 * i, y - 28, 28, 28)) {
                ctx.drawTooltip(textRenderer, Text.translatable("gui.supernatural.workbench.tab." + tabs.get(i).key), mouseX, mouseY);
                return;
            }
        }
        RecipeEntry<WorkbenchRecipe> entry = selected();
        if (entry != null) {
            List<WorkbenchRecipe.Material> mats = entry.value().materials();
            for (int i = 0; i < Math.min(6, mats.size()); i++) {
                if (!inside(mouseX, mouseY, x + 172, y + 63 + i * 19, 80, 19)) continue;
                WorkbenchRecipe.Material m = mats.get(i);
                List<Text> tip = new ArrayList<>(getTooltipFromItem(client, shown(m)));
                int have = m.countIn(client.player.getInventory());
                tip.add(Text.translatable("gui.supernatural.workbench.have", have, m.count())
                        .formatted(have >= m.count() ? Formatting.GREEN : Formatting.RED));
                if (!m.consume()) {
                    tip.add(Text.translatable("gui.supernatural.workbench.kept").formatted(Formatting.GRAY));
                }
                ctx.drawTooltip(textRenderer, tip, mouseX, mouseY);
                return;
            }
            if (inside(mouseX, mouseY, x + 8, y + 40, 160, 47)) {
                ctx.drawItemTooltip(textRenderer, entry.value().result(), mouseX, mouseY);
                return;
            }
        }
        drawMouseoverTooltip(ctx, mouseX, mouseY);
    }
}
