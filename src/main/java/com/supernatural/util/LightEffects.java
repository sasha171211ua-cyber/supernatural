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
import java.util.HashSet;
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
    private static final int RADIUS = 12, RADIUS_Y = 6, MAX_LIGHTS = 48;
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

    /** Оновлює перелік ламп бою: нові отримують свій випадковий початок, зниклі прибираються. */
    public static void track(ServerWorld sw, BlockPos ghost, BlockPos player, Map<BlockPos, Long> lamps) {
        Set<BlockPos> near = new HashSet<>();
        scan(sw, ghost, near);
        scan(sw, player, near);
        lamps.keySet().retainAll(near);
        List<BlockPos> fresh = new ArrayList<>(near);
        fresh.removeAll(lamps.keySet());
        Collections.shuffle(fresh, new java.util.Random());
        for (BlockPos p : fresh) {
            if (lamps.size() >= MAX_LIGHTS) break;
            lamps.put(p, sw.getTime() + sw.random.nextInt(pause(p)));
        }
    }

    /** Середня пауза між спалахами цієї лампи в тіках. Залежить від місця: одні лампи нервові, інші майже спокійні. */
    private static int pause(BlockPos p) {
        long h = p.asLong() * 0x9E3779B97F4A7C15L;
        int kind = (int) (h >>> 60), own = (int) (h >>> 50 & 15);
        if (kind < 5) return 12 + own / 2;   // часто: 0.6–1 с
        if (kind < 11) return 32 + own * 2;  // звичайно: 1.6–3 с
        return 80 + own * 5;                 // зрідка: 4–8 с
    }

    /** Щотіку під час бою: кожна лампа гасне у власному ритмі, незалежно від інших. */
    public static void flicker(ServerWorld sw, Map<BlockPos, Long> lamps, GhostType t) {
        long now = sw.getTime();
        boolean strong = t == GhostType.STRONG || t == GhostType.ANCIENT || t == GhostType.CURSED;
        for (Map.Entry<BlockPos, Long> e : lamps.entrySet()) {
            if (now < e.getValue()) continue;
            int off = strong && sw.random.nextInt(8) == 0 ? 14 + sw.random.nextInt(12) : 2 + sw.random.nextInt(6);
            blink(sw, e.getKey(), off);
            float pause = pause(e.getKey()) * (0.6f + 0.08f * t.flickerMaxSec) * (0.5f + sw.random.nextFloat());
            if (sw.random.nextInt(4) == 0) pause = 3 + sw.random.nextInt(4); // подвійний спалах
            e.setValue(now + off + Math.max(3, Math.round(pause)));
        }
    }

    /** Короткий «імпульс» біля привида: блимне одна лампа. strong = гаснуть усі, а повертаються вроздріб. */
    public static void run(ServerWorld sw, GhostEntity g, GhostType t, boolean strong) {
        if (!t.hostile()) return;
        List<BlockPos> found = new ArrayList<>();
        scan(sw, g.getBlockPos(), found);
        Collections.shuffle(found, new java.util.Random());
        int count = strong ? MAX_LIGHTS : 1;
        for (int i = 0; i < Math.min(count, found.size()); i++) {
            blink(sw, found.get(i), strong ? 30 + sw.random.nextInt(40) : 3 + sw.random.nextInt(6));
        }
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
