package com.supernatural.workshop;

import com.supernatural.SupernaturalMod;
import com.supernatural.item.ModItems;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.loot.LootPool;
import net.minecraft.loot.LootTables;
import net.minecraft.loot.condition.RandomChanceLootCondition;
import net.minecraft.loot.entry.ItemEntry;
import net.minecraft.loot.function.SetCountLootFunction;
import net.minecraft.loot.provider.number.UniformLootNumberProvider;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.RecipeType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerContext;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.feature.PlacedFeature;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Оригінальна система крафту Just Enough Guns: руди, матеріали, верстати трьох рівнів,
 * верстат для креслень і переробник. Рецепти лежать у data/supernatural/recipe.
 */
public final class ModWorkshop {
    // ---------- блоки ----------
    public static final Map<Station, Block> WORKBENCHES = new EnumMap<>(Station.class);

    static {
        bench(Station.SCRAP, AbstractBlock.Settings.copy(Blocks.OAK_PLANKS).nonOpaque().strength(1.5f));
        bench(Station.GUNMETAL, AbstractBlock.Settings.copy(Blocks.STONE).nonOpaque().strength(3.0f));
        bench(Station.GUNNITE, AbstractBlock.Settings.copy(Blocks.IRON_BLOCK).nonOpaque().strength(5.0f));
        bench(Station.BLUEPRINT, AbstractBlock.Settings.copy(Blocks.IRON_BLOCK).nonOpaque().strength(5.0f));
    }

    public static final Block RECYCLER = block("recycler", new RecyclerBlock(
            AbstractBlock.Settings.copy(Blocks.CAULDRON).nonOpaque().requiresTool().strength(2.0f)));
    public static final BlockEntityType<RecyclerBlockEntity> RECYCLER_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, SupernaturalMod.id("recycler"),
            BlockEntityType.Builder.create(RecyclerBlockEntity::new, RECYCLER).build(null));

    public static final Block SCRAP_ORE = cube("scrap_ore", Blocks.STONE, 3.0f, 0);
    public static final Block DEEPSLATE_SCRAP_ORE = cube("deepslate_scrap_ore", Blocks.DEEPSLATE, 4.5f, 0);
    public static final Block BRIMSTONE_ORE = cube("brimstone_ore", Blocks.DRIPSTONE_BLOCK, 1.5f, 3);
    public static final Block BLACKSTONE_BRIMSTONE_ORE = cube("blackstone_brimstone_ore", Blocks.BLACKSTONE, 1.5f, 3);
    public static final Block BASALT_BRIMSTONE_ORE = cube("basalt_brimstone_ore", Blocks.BASALT, 1.5f, 3);
    public static final Block SCRAP_BLOCK = cube("scrap_block", Blocks.IRON_BLOCK, 3.0f, 0);
    public static final Block GUNMETAL_BLOCK = cube("gunmetal_block", Blocks.COPPER_BLOCK, 4.0f, 0);
    public static final Block GUNNITE_BLOCK = cube("gunnite_block", Blocks.DIAMOND_BLOCK, 5.0f, 0);

    // ---------- матеріали ----------
    public static final Item SCRAP = item("scrap", 64);
    public static final Item TECH_TRASH = item("tech_trash", 64);
    public static final Item CIRCUIT_BOARD = item("circuit_board", 64);
    public static final Item GUNMETAL_GRIT = item("gunmetal_grit", 64);
    public static final Item GUNMETAL_NUGGET = item("gunmetal_nugget", 64);
    public static final Item GUNMETAL_INGOT = item("gunmetal_ingot", 64);
    public static final Item GUNNITE_INGOT = item("gunnite_ingot", 64);
    public static final Item RAW_BRIMSTONE = item("raw_brimstone", 64);
    public static final Item BRIMSTONE_CRYSTAL = item("brimstone_crystal", 64);
    public static final Item FIREARM_BLUEPRINT = item("firearm_blueprint", 64);
    public static final Item INFANTRY_RIFLE_BLUEPRINT = item("infantry_rifle_blueprint", 1);
    public static final Item REPEATING_SHOTGUN_BLUEPRINT = item("repeating_shotgun_blueprint", 1);

    // ---------- рецепти ----------
    public static final RecipeType<WorkbenchRecipe> WORKBENCH_RECIPE = recipeType("workbench");
    public static final RecipeType<RecyclingRecipe> RECYCLING_RECIPE = recipeType("recycling");
    public static final RecipeSerializer<WorkbenchRecipe> WORKBENCH_SERIALIZER = Registry.register(
            Registries.RECIPE_SERIALIZER, SupernaturalMod.id("workbench"), new WorkbenchRecipe.Serializer());
    public static final RecipeSerializer<RecyclingRecipe> RECYCLING_SERIALIZER = Registry.register(
            Registries.RECIPE_SERIALIZER, SupernaturalMod.id("recycling"), new RecyclingRecipe.Serializer());

    // ---------- меню ----------
    public static final Map<Station, ScreenHandlerType<WorkbenchScreenHandler>> WORKBENCH_HANDLERS =
            new EnumMap<>(Station.class);
    public static final ScreenHandlerType<RecyclerScreenHandler> RECYCLER_HANDLER = Registry.register(
            Registries.SCREEN_HANDLER, SupernaturalMod.id("recycler"),
            new ScreenHandlerType<RecyclerScreenHandler>(RecyclerScreenHandler::new, FeatureFlags.VANILLA_FEATURES));

    static {
        for (Station st : Station.values()) {
            WORKBENCH_HANDLERS.put(st, Registry.register(Registries.SCREEN_HANDLER, SupernaturalMod.id(st.blockId()),
                    new ScreenHandlerType<WorkbenchScreenHandler>((syncId, inv) -> new WorkbenchScreenHandler(st, syncId, inv,
                            ScreenHandlerContext.EMPTY), FeatureFlags.VANILLA_FEATURES)));
        }
    }

    private ModWorkshop() {
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(CraftPayload.ID, CraftPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CraftPayload.ID, (payload, context) -> {
            if (context.player().currentScreenHandler instanceof WorkbenchScreenHandler h) {
                h.craft(context.player(), payload.recipe());
            }
        });

        GenerationStep.Feature ores = GenerationStep.Feature.UNDERGROUND_ORES;
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), ores, placed("scrap_ore_placed"));
        BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_BADLANDS), ores, placed("brimstone_ore_placed"));
        BiomeModifications.addFeature(BiomeSelectors.includeByKey(BiomeKeys.DRIPSTONE_CAVES), ores,
                placed("dripstone_brimstone_ore_placed"));
        BiomeModifications.addFeature(BiomeSelectors.foundInTheNether(), ores, placed("nether_brimstone_ore_placed"));

        // здобич у скринях підземель і креслення з риболовлі (шанси з Just Enough Guns)
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (LootTables.SIMPLE_DUNGEON_CHEST.equals(key)) {
                table.pool(loot(SCRAP, 0.75f, 1, 6));
                table.pool(loot(TECH_TRASH, 0.6f, 1, 1));
            } else if (LootTables.FISHING_GAMEPLAY.equals(key)) {
                table.pool(loot(INFANTRY_RIFLE_BLUEPRINT, 0.05f, 1, 1));
                table.pool(loot(REPEATING_SHOTGUN_BLUEPRINT, 0.05f, 1, 1));
            }
        });
    }

    private static LootPool.Builder loot(Item item, float chance, int min, int max) {
        return LootPool.builder()
                .conditionally(RandomChanceLootCondition.builder(chance))
                .with(ItemEntry.builder(item)
                        .apply(SetCountLootFunction.builder(UniformLootNumberProvider.create(min, max))));
    }

    private static RegistryKey<PlacedFeature> placed(String name) {
        return RegistryKey.of(RegistryKeys.PLACED_FEATURE, SupernaturalMod.id(name));
    }

    private static void bench(Station st, AbstractBlock.Settings settings) {
        WORKBENCHES.put(st, block(st.blockId(), new WorkbenchBlock(settings, st)));
    }

    private static Block cube(String name, Block like, float strength, int light) {
        AbstractBlock.Settings s = AbstractBlock.Settings.create().sounds(like.getDefaultState().getSoundGroup())
                .mapColor(like.getDefaultMapColor()).requiresTool().strength(strength).luminance(st -> light);
        return block(name, new Block(s));
    }

    private static <T extends Block> T block(String name, T block) {
        Registry.register(Registries.BLOCK, SupernaturalMod.id(name), block);
        ModItems.addToTab(Registry.register(Registries.ITEM, SupernaturalMod.id(name),
                new BlockItem(block, new Item.Settings())));
        return block;
    }

    private static Item item(String name, int maxCount) {
        Item item = new Item(new Item.Settings().maxCount(maxCount)) {
            @Override
            public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
                tooltip.add(Text.translatable("tooltip.supernatural." + name).formatted(Formatting.GRAY));
            }
        };
        Registry.register(Registries.ITEM, SupernaturalMod.id(name), item);
        ModItems.addToTab(item);
        return item;
    }

    private static <T extends Recipe<?>> RecipeType<T> recipeType(String name) {
        return Registry.register(Registries.RECIPE_TYPE, SupernaturalMod.id(name), new RecipeType<T>() {
            @Override
            public String toString() {
                return "supernatural:" + name;
            }
        });
    }
}
