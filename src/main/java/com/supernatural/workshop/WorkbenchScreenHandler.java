package com.supernatural.workshop;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerContext;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.ItemScatterer;
import net.minecraft.world.World;

import java.util.Comparator;
import java.util.List;

/** Меню верстата: слоти лише інвентаря гравця, крафт за списком матеріалів. */
public class WorkbenchScreenHandler extends ScreenHandler {
    public final Station station;
    private final ScreenHandlerContext context;

    public WorkbenchScreenHandler(Station station, int syncId, PlayerInventory inv, ScreenHandlerContext context) {
        super(ModWorkshop.WORKBENCH_HANDLERS.get(station), syncId);
        this.station = station;
        this.context = context;
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 9; x++) {
                addSlot(new Slot(inv, x + y * 9 + 9, 8 + x * 18, 102 + y * 18));
            }
        }
        for (int x = 0; x < 9; x++) {
            addSlot(new Slot(inv, x, 8 + x * 18, 160));
        }
    }

    public static List<RecipeEntry<WorkbenchRecipe>> recipes(World world, Station station) {
        return world.getRecipeManager().listAllOfType(ModWorkshop.WORKBENCH_RECIPE).stream()
                .filter(e -> e.value().station() == station)
                .sorted(Comparator.comparing(e -> e.id().toString()))
                .toList();
    }

    /** Викликається на сервері, коли гравець натиснув «Зібрати». */
    public void craft(ServerPlayerEntity player, Identifier recipeId) {
        if (!canUse(player)) return;
        for (RecipeEntry<WorkbenchRecipe> e : recipes(player.getWorld(), station)) {
            if (!e.id().equals(recipeId)) continue;
            WorkbenchRecipe r = e.value();
            if (!r.hasMaterials(player)) return;
            r.consumeMaterials(player);
            context.run((world, pos) -> ItemScatterer.spawn(world, pos.getX() + 0.5, pos.getY() + 1.125,
                    pos.getZ() + 0.5, r.result().copy()));
            sendContentUpdates();
            return;
        }
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return canUse(context, player, ModWorkshop.WORKBENCHES.get(station));
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasStack()) return ItemStack.EMPTY;
        ItemStack stack = slot.getStack();
        ItemStack before = stack.copy();
        boolean moved = index < 27 ? insertItem(stack, 27, 36, false) : insertItem(stack, 0, 27, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setStack(ItemStack.EMPTY);
        else slot.markDirty();
        return before;
    }
}
