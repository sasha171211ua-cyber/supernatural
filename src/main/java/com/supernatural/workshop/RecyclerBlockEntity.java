package com.supernatural.workshop;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.block.entity.LockableContainerBlockEntity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.SidedInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.input.SingleStackRecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public class RecyclerBlockEntity extends LockableContainerBlockEntity implements SidedInventory {
    public static final int INPUT = 0, FUEL = 1, OUTPUT = 2;

    private DefaultedList<ItemStack> items = DefaultedList.ofSize(3, ItemStack.EMPTY);
    private int litTime, litDuration, progress, totalTime;
    private float storedXp;

    private final PropertyDelegate properties = new PropertyDelegate() {
        @Override
        public int get(int i) {
            return switch (i) {
                case 0 -> litTime;
                case 1 -> litDuration;
                case 2 -> progress;
                default -> totalTime;
            };
        }

        @Override
        public void set(int i, int v) {
            switch (i) {
                case 0 -> litTime = v;
                case 1 -> litDuration = v;
                case 2 -> progress = v;
                default -> totalTime = v;
            }
        }

        @Override
        public int size() {
            return 4;
        }
    };

    public RecyclerBlockEntity(BlockPos pos, BlockState state) {
        super(ModWorkshop.RECYCLER_ENTITY, pos, state);
    }

    public static int fuelTime(ItemStack stack) {
        Item item = stack.getItem();
        return stack.isEmpty() ? 0 : AbstractFurnaceBlockEntity.createFuelTimeMap().getOrDefault(item, 0);
    }

    public static void tick(World world, BlockPos pos, BlockState state, RecyclerBlockEntity be) {
        boolean wasLit = be.litTime > 0;
        boolean dirty = false;
        if (wasLit) be.litTime--;

        RecyclingRecipe recipe = be.findRecipe(world);
        boolean canRun = recipe != null && be.canOutput(recipe.result());
        if (be.litTime <= 0 && canRun) {
            ItemStack fuel = be.items.get(FUEL);
            int burn = fuelTime(fuel);
            if (burn > 0) {
                be.litTime = be.litDuration = burn;
                Item remainder = fuel.getItem().getRecipeRemainder();
                fuel.decrement(1);
                if (fuel.isEmpty()) {
                    be.items.set(FUEL, remainder == null ? ItemStack.EMPTY : new ItemStack(remainder));
                }
                dirty = true;
            }
        }
        if (be.litTime > 0 && canRun) {
            be.totalTime = recipe.time();
            if (++be.progress >= be.totalTime) {
                be.progress = 0;
                be.finish(recipe);
                dirty = true;
            }
        } else if (be.progress > 0) {
            be.progress = canRun ? Math.max(0, be.progress - 2) : 0;
        }

        boolean lit = be.litTime > 0;
        if (lit != wasLit) {
            world.setBlockState(pos, state.with(RecyclerBlock.LIT, lit), 3);
            dirty = true;
        }
        if (dirty) be.markDirty();
    }

    private RecyclingRecipe findRecipe(World world) {
        ItemStack in = items.get(INPUT);
        if (in.isEmpty()) return null;
        return world.getRecipeManager()
                .getFirstMatch(ModWorkshop.RECYCLING_RECIPE, new SingleStackRecipeInput(in), world)
                .map(RecipeEntry::value).orElse(null);
    }

    private boolean canOutput(ItemStack result) {
        ItemStack out = items.get(OUTPUT);
        if (out.isEmpty()) return true;
        return ItemStack.areItemsAndComponentsEqual(out, result)
                && out.getCount() + result.getCount() <= out.getMaxCount();
    }

    private void finish(RecyclingRecipe recipe) {
        ItemStack out = items.get(OUTPUT);
        if (out.isEmpty()) items.set(OUTPUT, recipe.result().copy());
        else out.increment(recipe.result().getCount());
        items.get(INPUT).decrement(1);
        storedXp += recipe.experience();
    }

    /** Досвід видається, коли гравець забирає результат. */
    public void dropExperience(ServerPlayerEntity player) {
        int xp = (int) storedXp;
        if (xp <= 0) return;
        storedXp -= xp;
        ExperienceOrbEntity.spawn(player.getServerWorld(), player.getPos(), xp);
        markDirty();
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        boolean same = ItemStack.areItemsAndComponentsEqual(items.get(slot), stack);
        super.setStack(slot, stack);
        if (slot == INPUT && !same) progress = 0;
    }

    @Override
    protected Text getContainerName() {
        return Text.translatable("block.supernatural.recycler");
    }

    @Override
    protected DefaultedList<ItemStack> getHeldStacks() {
        return items;
    }

    @Override
    protected void setHeldStacks(DefaultedList<ItemStack> stacks) {
        items = stacks;
    }

    @Override
    protected ScreenHandler createScreenHandler(int syncId, PlayerInventory inv) {
        return new RecyclerScreenHandler(syncId, inv, this, properties);
    }

    @Override
    public int size() {
        return 3;
    }

    @Override
    public boolean isValid(int slot, ItemStack stack) {
        return slot == INPUT || slot == FUEL && fuelTime(stack) > 0;
    }

    @Override
    public int[] getAvailableSlots(Direction side) {
        return switch (side) {
            case UP -> new int[]{INPUT};
            case DOWN -> new int[]{OUTPUT, FUEL};
            default -> new int[]{FUEL};
        };
    }

    @Override
    public boolean canInsert(int slot, ItemStack stack, Direction dir) {
        return isValid(slot, stack);
    }

    @Override
    public boolean canExtract(int slot, ItemStack stack, Direction dir) {
        return slot == OUTPUT || fuelTime(stack) == 0; // знизу паливо не витягуємо, лише порожнє відро
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        super.writeNbt(nbt, lookup);
        Inventories.writeNbt(nbt, items, lookup);
        nbt.putInt("LitTime", litTime);
        nbt.putInt("LitDuration", litDuration);
        nbt.putInt("Progress", progress);
        nbt.putInt("TotalTime", totalTime);
        nbt.putFloat("Xp", storedXp);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        super.readNbt(nbt, lookup);
        items = DefaultedList.ofSize(3, ItemStack.EMPTY);
        Inventories.readNbt(nbt, items, lookup);
        litTime = nbt.getInt("LitTime");
        litDuration = nbt.getInt("LitDuration");
        progress = nbt.getInt("Progress");
        totalTime = nbt.getInt("TotalTime");
        storedXp = nbt.getFloat("Xp");
    }
}
