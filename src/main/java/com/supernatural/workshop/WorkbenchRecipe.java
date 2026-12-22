package com.supernatural.workshop;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.input.RecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.world.World;

import java.util.List;

/** Рецепт верстата: список матеріалів із кількістю (формат оригінальних рецептів Just Enough Guns). */
public record WorkbenchRecipe(Station station, List<Material> materials, ItemStack result)
        implements Recipe<RecipeInput> {

    /** consume = false: предмет лише має бути в інвентарі (креслення). */
    public record Material(Ingredient ingredient, int count, boolean consume) {
        public static final Codec<Material> CODEC = RecordCodecBuilder.create(i -> i.group(
                Ingredient.DISALLOW_EMPTY_CODEC.fieldOf("ingredient").forGetter(Material::ingredient),
                Codec.INT.optionalFieldOf("count", 1).forGetter(Material::count),
                Codec.BOOL.optionalFieldOf("consume", true).forGetter(Material::consume)
        ).apply(i, Material::new));

        public static final PacketCodec<RegistryByteBuf, Material> PACKET_CODEC = PacketCodec.tuple(
                Ingredient.PACKET_CODEC, Material::ingredient,
                PacketCodecs.VAR_INT, Material::count,
                PacketCodecs.BOOL, Material::consume,
                Material::new);

        public int countIn(PlayerInventory inv) {
            int n = 0;
            for (int i = 0; i < inv.size(); i++) {
                ItemStack s = inv.getStack(i);
                if (!s.isEmpty() && ingredient.test(s)) n += s.getCount();
            }
            return n;
        }
    }

    public boolean hasMaterials(PlayerEntity player) {
        for (Material m : materials) {
            if (m.countIn(player.getInventory()) < m.count()) return false;
        }
        return true;
    }

    public void consumeMaterials(PlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        for (Material m : materials) {
            if (!m.consume()) continue;
            int left = m.count();
            for (int i = 0; i < inv.size() && left > 0; i++) {
                ItemStack s = inv.getStack(i);
                if (s.isEmpty() || !m.ingredient().test(s)) continue;
                int t = Math.min(left, s.getCount());
                s.decrement(t);
                left -= t;
            }
        }
        inv.markDirty();
    }

    @Override
    public boolean matches(RecipeInput input, World world) {
        return false; // крафт іде через меню верстата, а не через сітку
    }

    @Override
    public ItemStack craft(RecipeInput input, RegistryWrapper.WrapperLookup lookup) {
        return result.copy();
    }

    @Override
    public boolean fits(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResult(RegistryWrapper.WrapperLookup lookup) {
        return result;
    }

    @Override
    public boolean isIgnoredInRecipeBook() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModWorkshop.WORKBENCH_SERIALIZER;
    }

    @Override
    public RecipeType<?> getType() {
        return ModWorkshop.WORKBENCH_RECIPE;
    }

    public static class Serializer implements RecipeSerializer<WorkbenchRecipe> {
        private static final MapCodec<WorkbenchRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Station.CODEC.fieldOf("station").forGetter(WorkbenchRecipe::station),
                Material.CODEC.listOf().fieldOf("materials").forGetter(WorkbenchRecipe::materials),
                ItemStack.VALIDATED_CODEC.fieldOf("result").forGetter(WorkbenchRecipe::result)
        ).apply(i, WorkbenchRecipe::new));

        private static final PacketCodec<RegistryByteBuf, WorkbenchRecipe> PACKET_CODEC = PacketCodec.ofStatic(
                (buf, r) -> {
                    buf.writeEnumConstant(r.station());
                    buf.writeVarInt(r.materials().size());
                    for (Material m : r.materials()) Material.PACKET_CODEC.encode(buf, m);
                    ItemStack.PACKET_CODEC.encode(buf, r.result());
                },
                buf -> {
                    Station st = buf.readEnumConstant(Station.class);
                    int n = buf.readVarInt();
                    List<Material> list = new java.util.ArrayList<>();
                    for (int k = 0; k < n; k++) list.add(Material.PACKET_CODEC.decode(buf));
                    return new WorkbenchRecipe(st, List.copyOf(list), ItemStack.PACKET_CODEC.decode(buf));
                });

        @Override
        public MapCodec<WorkbenchRecipe> codec() {
            return CODEC;
        }

        @Override
        public PacketCodec<RegistryByteBuf, WorkbenchRecipe> packetCodec() {
            return PACKET_CODEC;
        }
    }
}
