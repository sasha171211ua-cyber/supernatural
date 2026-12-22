package com.supernatural.workshop;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.input.SingleStackRecipeInput;
import net.minecraft.screen.ArrayPropertyDelegate;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;

public class RecyclerScreenHandler extends ScreenHandler {
    private final Inventory inventory;
    private final PropertyDelegate properties;
    private final PlayerEntity player;

    public RecyclerScreenHandler(int syncId, PlayerInventory inv) {
        this(syncId, inv, new SimpleInventory(3), new ArrayPropertyDelegate(4));
    }

    public RecyclerScreenHandler(int syncId, PlayerInventory inv, Inventory inventory, PropertyDelegate properties) {
        super(ModWorkshop.RECYCLER_HANDLER, syncId);
        checkSize(inventory, 3);
        checkDataCount(properties, 4);
        this.inventory = inventory;
        this.properties = properties;
        this.player = inv.player;

        addSlot(new Slot(inventory, RecyclerBlockEntity.INPUT, 56, 17));
        addSlot(new Slot(inventory, RecyclerBlockEntity.FUEL, 56, 53) {
            @Override
            public boolean canInsert(ItemStack stack) {
                return RecyclerBlockEntity.fuelTime(stack) > 0;
            }
        });
        addSlot(new Slot(inventory, RecyclerBlockEntity.OUTPUT, 116, 35) {
            @Override
            public boolean canInsert(ItemStack stack) {
                return false;
            }

            @Override
            public void onTakeItem(PlayerEntity p, ItemStack stack) {
                if (p instanceof ServerPlayerEntity sp && inventory instanceof RecyclerBlockEntity be) {
                    be.dropExperience(sp);
                }
                super.onTakeItem(p, stack);
            }
        });
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 9; x++) {
                addSlot(new Slot(inv, x + y * 9 + 9, 8 + x * 18, 84 + y * 18));
            }
        }
        for (int x = 0; x < 9; x++) {
            addSlot(new Slot(inv, x, 8 + x * 18, 142));
        }
        addProperties(properties);
    }

    public boolean isLit() {
        return properties.get(0) > 0;
    }

    /** 0..13 */
    public int litProgress() {
        int d = properties.get(1);
        return properties.get(0) * 13 / (d == 0 ? 200 : d);
    }

    /** 0..24 */
    public int progress() {
        int total = properties.get(3);
        return total == 0 ? 0 : properties.get(2) * 24 / total;
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return inventory.canPlayerUse(player);
    }

    private boolean isRecyclable(ItemStack stack) {
        return player.getWorld().getRecipeManager()
                .getFirstMatch(ModWorkshop.RECYCLING_RECIPE, new SingleStackRecipeInput(stack), player.getWorld())
                .isPresent();
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasStack()) return ItemStack.EMPTY;
        ItemStack stack = slot.getStack();
        ItemStack before = stack.copy();
        boolean moved;
        if (index < 3) moved = insertItem(stack, 3, 39, index == RecyclerBlockEntity.OUTPUT);
        else if (isRecyclable(stack)) moved = insertItem(stack, 0, 1, false);
        else if (RecyclerBlockEntity.fuelTime(stack) > 0) moved = insertItem(stack, 1, 2, false);
        else if (index < 30) moved = insertItem(stack, 30, 39, false);
        else moved = insertItem(stack, 3, 30, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setStack(ItemStack.EMPTY);
        else slot.markDirty();
        slot.onTakeItem(player, stack);
        return before;
    }
}
