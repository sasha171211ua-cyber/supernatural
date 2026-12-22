package com.supernatural.client;

import com.supernatural.block.ModBlocks;
import com.supernatural.entity.ModEntities;
import com.supernatural.item.ModItems;
import com.supernatural.workshop.ModWorkshop;
import com.supernatural.workshop.Station;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.block.Block;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.item.SpawnEggItem;

public class SupernaturalClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.GHOST, GhostRenderer::new);
        EntityRendererRegistry.register(ModEntities.CRUMBLE, CrumbleRenderer::new);
        // гра сама фарбує лише одне яйце на вид істоти, тож кольори задаємо самі
        for (SpawnEggItem egg : ModItems.GHOST_EGGS.values()) colorEgg(egg);
        colorEgg((SpawnEggItem) ModItems.GHOST_SPAWN_EGG);
        GunClient.init();
        for (Station st : Station.values()) {
            HandledScreens.register(ModWorkshop.WORKBENCH_HANDLERS.get(st), WorkbenchScreen::new);
            BlockRenderLayerMap.INSTANCE.putBlock(ModWorkshop.WORKBENCHES.get(st), RenderLayer.getCutout());
        }
        HandledScreens.register(ModWorkshop.RECYCLER_HANDLER, RecyclerScreen::new);
        BlockRenderLayerMap.INSTANCE.putBlock(ModWorkshop.RECYCLER, RenderLayer.getCutout());
        Block[] cutout = {
                ModBlocks.SALT_CRYSTAL, ModBlocks.SALT_LINE, ModBlocks.DEVILS_TRAP,
                ModBlocks.TOMBSTONE_NORMAL, ModBlocks.TOMBSTONE_OLD, ModBlocks.TOMBSTONE_CURSED,
                ModBlocks.TOMBSTONE_ANCIENT, ModBlocks.TOMBSTONE_PEACEFUL,
                ModBlocks.REMAINS_NORMAL, ModBlocks.REMAINS_EVIL, ModBlocks.REMAINS_STRONG,
                ModBlocks.REMAINS_ANCIENT, ModBlocks.REMAINS_CURSED, ModBlocks.REMAINS_PEACEFUL,
                ModBlocks.BURIAL_URN};
        for (Block b : cutout) {
            BlockRenderLayerMap.INSTANCE.putBlock(b, RenderLayer.getCutout());
        }
    }

    private static void colorEgg(SpawnEggItem egg) {
        ColorProviderRegistry.ITEM.register((stack, layer) -> 0xFF000000 | egg.getColor(layer), egg);
    }
}
