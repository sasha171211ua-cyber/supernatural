package com.supernatural.site;

import com.supernatural.entity.GhostEntity;
import com.supernatural.grave.GraveManager;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Події на кладовищах і в занедбаних будинках. Працюють лише ділянки, біля яких є гравці. */
public final class Sites {
    private static final Map<RegistryKey<World>, Map<Long, Place>> ACTIVE = new HashMap<>();

    private Sites() {
    }

    public static void register() {
        SiteStructure.register();
        ServerTickEvents.END_WORLD_TICK.register(Sites::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ACTIVE.clear());
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> !guarded(world, player, pos));
        UseBlockCallback.EVENT.register((player, world, hand, hit) ->
                guarded(world, player, hit.getBlockPos()) ? ActionResult.FAIL : ActionResult.PASS);
    }

    public static void tick(ServerWorld w) {
        Map<Long, Place> here = ACTIVE.computeIfAbsent(w.getRegistryKey(), k -> new HashMap<>());
        if (w.getTime() % 10 == 0) {
            for (ServerPlayerEntity p : w.getPlayers()) {
                if (!p.isSpectator()) at(w, p.getBlockPos());
            }
        }
        here.values().removeIf(place -> !place.tick(w));
    }

    /** Ділянка, на якій (або поруч із якою) лежить точка. */
    @Nullable
    public static Place at(ServerWorld w, BlockPos pos) {
        Map<Long, Place> here = ACTIVE.computeIfAbsent(w.getRegistryKey(), k -> new HashMap<>());
        for (Place place : here.values()) if (place.near(pos, 12)) return place;
        for (StructureStart start : w.getStructureAccessor().getStructureStarts(new ChunkPos(pos), s -> s instanceof SiteStructure)) {
            for (StructurePiece piece : start.getChildren()) {
                if (!(piece instanceof SitePiece sp)) continue;
                Place place = new Place(sp.site, sp.origin, sp.turn);
                if (!place.near(pos, 12)) continue;
                here.put(sp.origin.asLong(), place);
                return place;
            }
        }
        return null;
    }

    /** Привид цих останків ще не чіпає гравців: на великому кладовищі — до пастки, у будинку — доки не спустяться в підвал. */
    public static boolean truce(ServerWorld w, BlockPos remains) {
        Place place = at(w, remains);
        return place != null && place.owns(remains) && place.truce(w);
    }

    /** Привид з'явився або прокинувся: на кладовищі сам дзвонить дзвін. */
    public static void onWake(ServerWorld w, BlockPos remains) {
        Place place = at(w, remains);
        if (place != null && place.owns(remains)) place.ringBell();
    }

    /** Для виживання: замкнений підвал не можна розібрати, а його скриню — відкрити до перемоги. */
    private static boolean guarded(World world, PlayerEntity player, BlockPos pos) {
        if (!(world instanceof ServerWorld w) || player.isCreative()) return false;
        Map<Long, Place> here = ACTIVE.get(w.getRegistryKey());
        if (here == null) return false;
        for (Place place : here.values()) {
            if (place.near(pos, 0) && place.guarded(w, pos)) {
                place.explain(player, pos);
                return true;
            }
        }
        return false;
    }

    static void rouse(ServerWorld w, BlockPos remains, ServerPlayerEntity p) {
        GhostEntity ghost = GraveManager.rouse(w, remains);
        if (ghost != null) ghost.wake(p);
    }
}