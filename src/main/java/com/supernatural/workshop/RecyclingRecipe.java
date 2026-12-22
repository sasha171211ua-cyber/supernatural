package com.supernatural.workshop;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.input.SingleStackRecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.world.World;

/** Рецепт переробника: один предмет -> матеріали. */
public record RecyclingRecipe(Ingredient ingredient, ItemStack result, float experience, int time)
        implements Recipe<SingleStackRecipeInput> {

    @Override
    public boolean matches(SingleStackRecipeInput input, World world) {
        return ingredient.test(input.item());
    }

    @Override
    public ItemStack craft(SingleStackRecipeInput input, RegistryWrapper.WrapperLookup lookup) {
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
        return ModWorkshop.RECYCLING_SERIALIZER;
    }

    @Override
    public RecipeType<?> getType() {
        return ModWorkshop.RECYCLING_RECIPE;
    }

    public static class Serializer implements RecipeSerializer<RecyclingRecipe> {
        private static final MapCodec<RecyclingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ingredient.DISALLOW_EMPTY_CODEC.fieldOf("ingredient").forGetter(RecyclingRecipe::ingredient),
                ItemStack.VALIDATED_CODEC.fieldOf("result").forGetter(RecyclingRecipe::result),
                Codec.FLOAT.optionalFieldOf("experience", 0f).forGetter(RecyclingRecipe::experience),
                Codec.INT.optionalFieldOf("time", 200).forGetter(RecyclingRecipe::time)
        ).apply(i, RecyclingRecipe::new));

        private static final PacketCodec<RegistryByteBuf, RecyclingRecipe> PACKET_CODEC = PacketCodec.tuple(
                Ingredient.PACKET_CODEC, RecyclingRecipe::ingredient,
                ItemStack.PACKET_CODEC, RecyclingRecipe::result,
                PacketCodecs.FLOAT, RecyclingRecipe::experience,
                PacketCodecs.VAR_INT, RecyclingRecipe::time,
                RecyclingRecipe::new);

        @Override
        public MapCodec<RecyclingRecipe> codec() {
            return CODEC;
        }

        @Override
        public PacketCodec<RegistryByteBuf, RecyclingRecipe> packetCodec() {
            return PACKET_CODEC;
        }
    }
}
