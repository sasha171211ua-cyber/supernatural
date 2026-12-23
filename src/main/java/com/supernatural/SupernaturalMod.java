package com.supernatural;

import com.supernatural.block.ModBlocks;
import com.supernatural.entity.GhostEntity;
import com.supernatural.entity.ModEntities;
import com.supernatural.grave.GraveManager;
import com.supernatural.gun.GunNetworking;
import com.supernatural.gun.ModGuns;
import com.supernatural.item.ModItems;
import com.supernatural.site.Sites;
import com.supernatural.util.LightEffects;
import com.supernatural.workshop.ModWorkshop;
import com.supernatural.world.GraveFeature;
import com.supernatural.world.VillageGraves;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.PlacedFeature;

public class SupernaturalMod implements ModInitializer {
    public static final String MOD_ID = "supernatural";

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    public static final Feature<DefaultFeatureConfig> GRAVE_FEATURE =
            Registry.register(Registries.FEATURE, id("grave"), new GraveFeature());

    public static final Feature<DefaultFeatureConfig> VILLAGE_GRAVES =
            Registry.register(Registries.FEATURE, id("village_graves"), new VillageGraves());

    private static RegistryKey<PlacedFeature> placed(String name) {
        return RegistryKey.of(RegistryKeys.PLACED_FEATURE, id(name));
    }

    @Override
    public void onInitialize() {
        ModBlocks.register();
        ModEntities.register();
        ModItems.register();
        ModGuns.register();
        GunNetworking.register();
        ModWorkshop.register();

        // Сольові кристали: на стелі й підлозі підземель Верхнього світу
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(),
                GenerationStep.Feature.UNDERGROUND_DECORATION, placed("salt_crystal_floor"));
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(),
                GenerationStep.Feature.UNDERGROUND_DECORATION, placed("salt_crystal_ceiling"));

        // Могили: у підземеллях усього Верхнього світу
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(),
                GenerationStep.Feature.UNDERGROUND_STRUCTURES, placed("grave_underground"));

        // Занедбані села: 1–5 могил просто неба (після будівель того самого етапу)
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(),
                GenerationStep.Feature.SURFACE_STRUCTURES, placed("village_graves"));

        // Кладовища й занедбані будинки
        Sites.register();

        // гра скидає відкат ще до того, як удар дійде до цілі, тому запам'ятовуємо його тут
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (!world.isClient && entity instanceof GhostEntity ghost) {
                ghost.prepareHit(player, player.getAttackCooldownProgress(0.5f));
            }
            return ActionResult.PASS;
        });

        ServerChunkEvents.CHUNK_LOAD.register(GraveManager::onChunkLoad);
        ServerChunkEvents.CHUNK_UNLOAD.register(GraveManager::onChunkUnload);
        ServerTickEvents.END_WORLD_TICK.register(GraveManager::onWorldTick);
        ServerTickEvents.END_WORLD_TICK.register(LightEffects::tick);
    }
}
