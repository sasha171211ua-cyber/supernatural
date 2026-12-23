package com.supernatural.grave;

import com.supernatural.block.DecorBlock;
import com.supernatural.block.RemainsBlock;
import com.supernatural.block.UrnBlock;
import com.supernatural.entity.CrumbleEntity;
import com.supernatural.entity.GhostEntity;
import com.supernatural.entity.GhostSounds;
import com.supernatural.entity.ModEntities;
import com.supernatural.ghost.GhostType;
import com.supernatural.item.ModItems;
import com.supernatural.site.Sites;
import com.supernatural.util.LightEffects;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.ItemScatterer;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Керує захороненнями: індекс останків у завантажених чанках, поява привидів, спалювання й нагороди.
 * Зберігання: GraveData (PersistentState). Нічого не скануємо щотіку: індекс будується один раз при завантаженні чанка.
 */
public final class GraveManager {
    private static final PersistentState.Type<GraveData> TYPE =
            new PersistentState.Type<>(GraveData::new, GraveData::fromNbt, null);
    private static final double SPAWN_RADIUS = 20; // на такій відстані від останків з'являється привид
    private static final Map<RegistryKey<World>, Set<Long>> LOADED = new HashMap<>();

    private GraveManager() {
    }

    public static GraveData data(ServerWorld w) {
        return w.getPersistentStateManager().getOrCreate(TYPE, "supernatural_graves");
    }

    // ---------- індекс ----------
    public static void onChunkLoad(ServerWorld world, WorldChunk chunk) {
        ChunkSection[] sections = chunk.getSectionArray();
        int minSection = chunk.getBottomSectionCoord();
        ChunkPos cp = chunk.getPos();
        for (int i = 0; i < sections.length; i++) {
            ChunkSection s = sections[i];
            if (s == null || s.isEmpty()) continue;
            if (!s.hasAny(st -> st.getBlock() instanceof RemainsBlock)) continue;
            int baseY = (minSection + i) << 4;
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        if (s.getBlockState(x, y, z).getBlock() instanceof RemainsBlock) {
                            BlockPos p = new BlockPos(cp.getStartX() + x, baseY + y, cp.getStartZ() + z);
                            LOADED.computeIfAbsent(world.getRegistryKey(), k -> new HashSet<>()).add(p.asLong());
                        }
                    }
                }
            }
        }
    }

    public static void onChunkUnload(ServerWorld world, WorldChunk chunk) {
        Set<Long> set = LOADED.get(world.getRegistryKey());
        if (set == null) return;
        ChunkPos cp = chunk.getPos();
        set.removeIf(l -> new ChunkPos(BlockPos.fromLong(l)).equals(cp));
    }

    /** Останки поставлено у вже завантаженому чанку: старий запис на цьому місці (напр. спалений) більше не діє. */
    public static void onRemainsPlaced(ServerWorld world, BlockPos pos) {
        forget(world, pos.asLong());
        Set<Long> set = LOADED.computeIfAbsent(world.getRegistryKey(), k -> new HashSet<>());
        set.add(pos.asLong());
    }

    /** Останки прибрано не вогнем (креатив, команда): привид без останків зникає без нагороди. */
    public static void forget(ServerWorld world, long key) {
        GraveData data = data(world);
        GraveData.Grave g = data.get(key);
        if (g == null) return;
        if (g.status == GraveData.DESTROYED && world.getBlockState(BlockPos.fromLong(key)).isAir()) return; // щойно спалені
        if (g.status == GraveData.SPAWNED && g.ghost != null && world.getEntity(g.ghost) instanceof GhostEntity e) {
            world.spawnParticles(ParticleTypes.POOF, e.getX(), e.getY() + 1, e.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
            e.discard();
        }
        data.graves.remove(key);
        data.markDirty();
    }

    // ---------- щотіку (раз на 10/20 тиків) ----------
    public static void onWorldTick(ServerWorld world) {
        long t = world.getTime();
        if (t % 10 == 0) {
            LightEffects.process(world);
            absorbSalt(world);
        }
        if (t % 20 != 0) return;
        Set<Long> set = LOADED.get(world.getRegistryKey());
        if (set == null || set.isEmpty()) return;
        List<ServerPlayerEntity> players = world.getPlayers();
        if (players.isEmpty()) return;
        GraveData data = data(world);
        Iterator<Long> it = set.iterator();
        while (it.hasNext()) {
            long key = it.next();
            BlockPos pos = BlockPos.fromLong(key);
            if (!world.isChunkLoaded(pos)) continue;
            BlockState st = world.getBlockState(pos);
            if (!(st.getBlock() instanceof RemainsBlock rb)) {
                it.remove();
                continue;
            }
            GraveData.Grave g = data.get(key);
            if (g != null && g.status == GraveData.DESTROYED) continue;
            boolean near = false;
            for (ServerPlayerEntity p : players) {
                double dx = p.getX() - pos.getX();
                double dy = p.getY() - pos.getY();
                double dz = p.getZ() - pos.getZ();
                if (dx * dx + dy * dy + dz * dz < SPAWN_RADIUS * SPAWN_RADIUS) { near = true; break; }
            }
            if (!near) continue;
            if (g == null) g = data.getOrCreate(key);
            if (g.status == GraveData.SPAWNED && g.ghost != null && world.getEntity(g.ghost) == null
                    && t - g.lastSeen > 6000) {
                g.status = GraveData.DORMANT; // привид зник (напр. /kill): дозволяємо одну нову появу
                data.markDirty();
            }
            if (g.status == GraveData.DORMANT) spawnGhost(world, pos, rb, g, key, data);
        }
    }

    /** Сіль, кинута на останки поруч із гравцями. */
    private static void absorbSalt(ServerWorld world) {
        Set<Long> set = LOADED.get(world.getRegistryKey());
        if (set == null || set.isEmpty() || world.getPlayers().isEmpty()) return;
        for (long key : List.copyOf(set)) {
            BlockPos pos = BlockPos.fromLong(key);
            if (!world.isChunkLoaded(pos)) continue;
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (p.squaredDistanceTo(Vec3d.ofCenter(pos)) < SPAWN_RADIUS * SPAWN_RADIUS) {
                    RemainsBlock.absorbSalt(world, pos);
                    break;
                }
            }
        }
    }

    /** Привид цих останків; якщо він ще спить — з'являється одразу. null — захоронення вже немає. */
    public static GhostEntity rouse(ServerWorld sw, BlockPos pos) {
        if (!(sw.getBlockState(pos).getBlock() instanceof RemainsBlock rb)) return null;
        GraveData data = data(sw);
        GraveData.Grave g = data.getOrCreate(pos.asLong());
        if (g.status == GraveData.DESTROYED) return null;
        if (g.status == GraveData.SPAWNED && g.ghost != null && sw.getEntity(g.ghost) instanceof GhostEntity e) return e;
        spawnGhost(sw, pos, rb, g, pos.asLong(), data);
        return g.ghost != null && sw.getEntity(g.ghost) instanceof GhostEntity e ? e : null;
    }

    private static void spawnGhost(ServerWorld sw, BlockPos remains, RemainsBlock rb, GraveData.Grave g,
                                   long key, GraveData data) {
        GhostEntity e = ModEntities.GHOST.create(sw);
        if (e == null) return;
        e.setGhostType(rb.type);
        // у могилі над останками порода, тому привид з'являється біля надгробка; просто неба — одразу над останками
        boolean open = sw.isAir(remains.up()) && sw.isAir(remains.up(2));
        double x = remains.getX() + 0.5, y = remains.getY() + (open ? 1.1 : 4.1), z = remains.getZ() + 0.5;
        e.refreshPositionAndAngles(x, y, z, sw.random.nextFloat() * 360f, 0f);
        e.bindGrave(key, remains, BlockPos.ofFloored(x, y, z));
        e.appear();
        sw.spawnEntity(e);
        g.status = GraveData.SPAWNED;
        g.ghost = e.getUuid();
        g.lastSeen = sw.getTime();
        data.markDirty();
        sw.spawnParticles(ParticleTypes.SOUL, x, y + 0.5, z, 25, 0.4, 0.6, 0.4, 0.03);
        GhostSounds.play(sw, x, y, z, rb.type, GhostSounds.Cue.IDLE, 1.2f);
        Sites.onWake(sw, remains);
    }

    // ---------- виклики від привида ----------
    /** true, якщо цей привид має право представляти захоронення (захист від дублікатів). */
    public static boolean claim(ServerWorld sw, long key, UUID ghost) {
        GraveData data = data(sw);
        GraveData.Grave g = data.get(key);
        if (g == null) { // запису немає: останки прибрали, поки привид був не завантажений
            BlockPos pos = BlockPos.fromLong(key);
            return !sw.isChunkLoaded(pos) || sw.getBlockState(pos).getBlock() instanceof RemainsBlock;
        }
        if (g.status == GraveData.DESTROYED) return false;
        if (g.ghost == null || g.ghost.equals(ghost)) {
            g.ghost = ghost;
            g.status = GraveData.SPAWNED;
            data.markDirty();
            return true;
        }
        if (sw.getEntity(g.ghost) != null) return false;
        g.ghost = ghost;
        g.status = GraveData.SPAWNED;
        data.markDirty();
        return true;
    }

    public static void touch(ServerWorld sw, long key, UUID ghost) {
        GraveData data = data(sw);
        GraveData.Grave g = data.get(key);
        if (g == null || !ghost.equals(g.ghost)) return;
        g.lastSeen = sw.getTime();
        data.markDirty();
    }

    // ---------- спалювання останків ----------
    public static void burn(ServerWorld sw, BlockPos pos, RemainsBlock rb, ServerPlayerEntity p) {
        if (!destroy(sw, pos)) return; // нагорода лише одна, захоронення завершується один раз
        GraveData data = data(sw);
        GraveData.Grave g = data.getOrCreate(pos.asLong());

        GhostEntity ghost = null;
        if (g.ghost != null && sw.getEntity(g.ghost) instanceof GhostEntity ge) ghost = ge;
        if (ghost == null) { // привида ще не було поруч: створюємо, щоб програти розчинення й видати нагороду
            ghost = ModEntities.GHOST.create(sw);
            if (ghost == null) return;
            ghost.setGhostType(rb.type);
            ghost.refreshPositionAndAngles(p.getX(), p.getY(), p.getZ(), 0f, 0f);
            sw.spawnEntity(ghost);
        }
        ghost.beginDestruction(p, pos);
    }

    /** Останки зникають назавжди. false — це захоронення вже знищене. */
    public static boolean destroy(ServerWorld sw, BlockPos pos) {
        GraveData data = data(sw);
        GraveData.Grave g = data.getOrCreate(pos.asLong());
        if (g.status == GraveData.DESTROYED || g.reward) return false;
        g.status = GraveData.DESTROYED;
        g.reward = true;
        data.markDirty();
        if (!(sw.getBlockState(pos).getBlock() instanceof RemainsBlock)) return true;
        vanish(sw, pos, CrumbleEntity.Kind.REMAINS);
        sw.spawnParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 20, 0.3, 0.2, 0.3, 0.03);
        sw.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 13, 0.3, 0.3, 0.3, 0.05);
        return true;
    }

    /** Прибирає блок, а його анімацію зникнення програє CrumbleEntity. */
    private static void vanish(ServerWorld sw, BlockPos pos, CrumbleEntity.Kind kind) {
        BlockState st = sw.getBlockState(pos);
        if (st.contains(RemainsBlock.LIT)) st = st.with(RemainsBlock.LIT, false);
        sw.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        CrumbleEntity.spawn(sw, pos, st, kind);
    }

    /** Перемога: надгробок над останками та урна поруч розсипаються (див. розташування в GraveFeature). */
    public static void crumbleGrave(ServerWorld sw, BlockPos remains) {
        if (!sw.isChunkLoaded(remains)) return;
        BlockPos stone = remains.up(3);
        Block top = sw.getBlockState(stone).getBlock();
        if (top instanceof DecorBlock && !(top instanceof UrnBlock)) vanish(sw, stone, CrumbleEntity.Kind.TOMBSTONE);
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos p = remains.offset(d);
            if (!sw.isChunkLoaded(p) || !(sw.getBlockState(p).getBlock() instanceof UrnBlock)) continue;
            Block.dropStacks(sw.getBlockState(p), sw, p); // вміст висипається, сама урна — ні
            vanish(sw, p, CrumbleEntity.Kind.URN);
        }
    }

    // ---------- нагороди ----------
    public static void grantRewards(ServerWorld sw, GhostType t, Vec3d at) {
        var r = sw.random;
        int ecto = t.ectoMax > 0 ? r.nextBetween(t.ectoMin, t.ectoMax) : 0; // обидві межі включно
        if (ecto > 0) ItemScatterer.spawn(sw, at.x, at.y + 0.5, at.z, new ItemStack(ModItems.ECTOPLASM, ecto));
        if (r.nextInt(100) < t.shardChance) ItemScatterer.spawn(sw, at.x, at.y + 0.5, at.z, new ItemStack(ModItems.GHOST_SHARD));
    }
}