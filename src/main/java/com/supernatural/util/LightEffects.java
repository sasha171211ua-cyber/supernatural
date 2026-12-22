package com.supernatural.util;

import com.supernatural.entity.GhostEntity;
import com.supernatural.ghost.GhostType;
import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.RedstoneOreBlock;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Мерехтіння ламп, факелів, ліхтарів, свічок тощо біля привида.
 * Самі блоки у світі не змінюються: гравцям лише показується «згаслий» вигляд, тому нічого не може зникнути чи зламатися.
 */
public final class LightEffects {
    private static final int RADIUS = 12, RADIUS_Y = 6, MAX_LIGHTS = 32;
    private static final double VIEW = 80;
    private static final Pattern LAMP = Pattern.compile(
            "torch|lantern|lamp|candle|glowstone|shroomlight|froglight|end_rod|bulb|campfire|chandelier|sconce|brazier|.+_light$");

    /** Світ → (позиція → час, коли показати справжній вигляд). */
    private static final Map<RegistryKey<World>, Map<Long, Long>> DARK = new HashMap<>();

    private LightEffects() {
    }

    // ---------- що вважається лампою і як вона виглядає згаслою ----------
    public static boolean isLight(BlockState s) {
        if (s.getLuminance() <= 0) return false;
        Block b = s.getBlock();
        if (b instanceof AbstractFurnaceBlock || b instanceof RedstoneOreBlock) return false;
        return LAMP.matcher(Registries.BLOCK.getId(b).getPath()).find();
    }

    private static BlockState darkState(ServerWorld sw, BlockPos p, BlockState s) {
        if (s.contains(Properties.LIT)) return s.with(Properties.LIT, false);
        if (s.isOf(Blocks.TORCH) || s.isOf(Blocks.SOUL_TORCH)) {
            return Blocks.REDSTONE_TORCH.getDefaultState().with(Properties.LIT, false);
        }
        if (s.isOf(Blocks.WALL_TORCH) || s.isOf(Blocks.SOUL_WALL_TORCH)) {
            return Blocks.REDSTONE_WALL_TORCH.getDefaultState().with(Properties.LIT, false)
                    .with(Properties.HORIZONTAL_FACING, s.get(Properties.HORIZONTAL_FACING));
        }
        if (s.isOf(Blocks.JACK_O_LANTERN)) {
            return Blocks.CARVED_PUMPKIN.getDefaultState()
                    .with(Properties.HORIZONTAL_FACING, s.get(Properties.HORIZONTAL_FACING));
        }
        if (s.isFullCube(sw, p)) return Blocks.REDSTONE_LAMP.getDefaultState(); // світлокамінь, морський ліхтар тощо
        return Blocks.AIR.getDefaultState();
    }

    // ---------- мерехтіння ----------
    /** Шукає лампи навколо точки. */
    public static void scan(ServerWorld sw, BlockPos c, Collection<BlockPos> into) {
        for (BlockPos p : BlockPos.iterate(c.add(-RADIUS, -RADIUS_Y, -RADIUS), c.add(RADIUS, RADIUS_Y, RADIUS))) {
            if (sw.isChunkLoaded(p) && isLight(sw.getBlockState(p))) into.add(p.toImmutable());
        }
    }

    /** Один спалах: більша частина ламп разом гасне на мить. */
    public static void flicker(ServerWorld sw, Set<BlockPos> lights, GhostType t) {
        if (lights.isEmpty()) return;
        List<BlockPos> l = new ArrayList<>(lights);
        Collections.shuffle(l, new java.util.Random());
        int n = Math.min(MAX_LIGHTS, Math.max(1, Math.round(l.size() * (0.5f + sw.random.nextFloat() * 0.5f))));
        boolean strong = t == GhostType.STRONG || t == GhostType.ANCIENT || t == GhostType.CURSED;
        int duration = strong && sw.random.nextInt(5) == 0 ? 14 + sw.random.nextInt(12) : 4 + sw.random.nextInt(5);
        for (int i = 0; i < Math.min(n, l.size()); i++) blink(sw, l.get(i), duration);
    }

    /** Короткий «імпульс» біля привида. strong = довге гасіння. */
    public static void run(ServerWorld sw, GhostEntity g, GhostType t, boolean strong) {
        if (!t.hostile()) return;
        List<BlockPos> found = new ArrayList<>();
        scan(sw, g.getBlockPos(), found);
        Collections.shuffle(found, new java.util.Random());
        int count = strong ? MAX_LIGHTS : 1 + sw.random.nextInt(3);
        for (int i = 0; i < Math.min(count, found.size()); i++) blink(sw, found.get(i), strong ? 50 : 6);
    }

    private static void blink(ServerWorld sw, BlockPos p, int duration) {
        Map<Long, Long> dark = DARK.computeIfAbsent(sw.getRegistryKey(), k -> new HashMap<>());
        if (dark.containsKey(p.asLong()) || !sw.isChunkLoaded(p)) return;
        BlockState s = sw.getBlockState(p);
        if (!isLight(s)) return;
        dark.put(p.asLong(), sw.getTime() + duration);
        show(sw, p, darkState(sw, p, s));
    }

    private static void show(ServerWorld sw, BlockPos p, BlockState s) {
        for (ServerPlayerEntity pl : sw.getPlayers()) {
            if (pl.getBlockPos().getSquaredDistance(p) < VIEW * VIEW) {
                pl.networkHandler.sendPacket(new BlockUpdateS2CPacket(p, s));
            }
        }
    }

    /** Щотіку: повертає справжній вигляд лампам, час яких вийшов. */
    public static void tick(ServerWorld sw) {
        Map<Long, Long> dark = DARK.get(sw.getRegistryKey());
        if (dark == null || dark.isEmpty()) return;
        long now = sw.getTime();
        Iterator<Map.Entry<Long, Long>> it = dark.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Long> e = it.next();
            long left = e.getValue() - now;
            if (left > 0 && left < 200) continue;
            it.remove();
            BlockPos p = BlockPos.fromLong(e.getKey());
            if (sw.isChunkLoaded(p)) show(sw, p, sw.getBlockState(p));
        }
    }

    /** Перемога: усі лампи одразу світять як раніше. */
    public static void restoreAll(ServerWorld sw) {
        Map<Long, Long> dark = DARK.get(sw.getRegistryKey());
        if (dark == null) return;
        dark.replaceAll((k, v) -> 0L);
        tick(sw);
    }

    /** Скільки ламп зараз показано згаслими. */
    public static int darkCount(ServerWorld sw) {
        Map<Long, Long> dark = DARK.get(sw.getRegistryKey());
        return dark == null ? 0 : dark.size();
    }

    // ---------- старі світи ----------
    public static LightRestoreData data(ServerWorld w) {
        return w.getPersistentStateManager().getOrCreate(LightRestoreData.TYPE, "supernatural_lights");
    }

    /** Повертає лампи, які прибрала попередня версія мода (тоді блоки справді зникали на час). */
    public static void process(ServerWorld sw) {
        LightRestoreData d = data(sw);
        if (d.entries.isEmpty()) return;
        long now = sw.getTime();
        Iterator<LightRestoreData.Entry> it = d.entries.iterator();
        boolean changed = false;
        while (it.hasNext()) {
            LightRestoreData.Entry e = it.next();
            if (now < e.time()) continue;
            BlockPos p = BlockPos.fromLong(e.pos());
            if (!sw.isChunkLoaded(p)) continue;
            BlockState saved = NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), e.state());
            if (sw.getBlockState(p).isAir() && saved.canPlaceAt(sw, p)) {
                sw.setBlockState(p, saved, Block.NOTIFY_ALL);
            }
            it.remove();
            changed = true;
        }
        if (changed) d.markDirty();
    }
}
