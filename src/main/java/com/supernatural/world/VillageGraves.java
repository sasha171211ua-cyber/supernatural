package com.supernatural.world;

import com.supernatural.block.ModBlocks;
import com.supernatural.block.TombstoneBlock;
import com.supernatural.ghost.GhostType;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.PoolStructurePiece;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1–5 могил у кожному занедбаному (зомбі) селі: просто неба, біля будинків, але не в будівлях і не на стежках.
 * Місця залежать лише від зерна світу й самого села, тому кожен чанк ставить свою частину незалежно від інших.
 */
public class VillageGraves extends Feature<DefaultFeatureConfig> {
    private static final int MAX_GRAVES = 5;
    private static final Map<String, List<BlockPos>> CACHE = new ConcurrentHashMap<>();

    public VillageGraves() {
        super(DefaultFeatureConfig.CODEC);
    }

    /** Чи це занедбане село: у ньому є хоч одна будівля з папки zombie. */
    public static boolean abandoned(StructureStart start) {
        for (StructurePiece piece : start.getChildren()) {
            if (piece instanceof PoolStructurePiece part) {
                String name = part.getPoolElement().toString();
                if (name.contains("minecraft:village/") && name.contains("/zombie/")) return true;
            }
        }
        return false;
    }

    /** Місця могил (y не має значення). */
    public static List<BlockPos> spots(ServerWorld w, ChunkGenerator gen, StructureStart start) {
        if (CACHE.size() > 200) CACHE.clear();
        ChunkPos cp = start.getPos();
        return CACHE.computeIfAbsent(w.getSeed() + ":" + cp.x + ":" + cp.z, k -> plan(w, gen, start));
    }

    private static List<BlockPos> plan(ServerWorld w, ChunkGenerator gen, StructureStart start) {
        ChunkPos cp = start.getPos();
        Random r = Random.create(w.getSeed() ^ cp.x * 341873128712L ^ cp.z * 132897987541L ^ 77003L);
        List<BlockBox> boxes = new ArrayList<>();
        for (StructurePiece piece : start.getChildren()) boxes.add(piece.getBoundingBox());
        int want = 1 + r.nextInt(MAX_GRAVES);
        List<BlockPos> found = new ArrayList<>();
        // правила потроху слабшають: спершу просторо й сухо, а в крайньому разі — будь-де поруч із селом
        for (int attempt = 0; attempt < 600 && found.size() < want; attempt++) {
            int strict = attempt < 300 ? 2 : attempt < 450 ? 1 : 0;
            if (strict == 0 && !found.isEmpty()) break;
            BlockBox near = boxes.get(r.nextInt(boxes.size()));
            int out = 2 + r.nextInt(strict == 0 ? 12 : 6);
            boolean alongX = r.nextBoolean(), plus = r.nextBoolean();
            int x = alongX ? between(r, near.getMinX(), near.getMaxX()) : plus ? near.getMaxX() + out : near.getMinX() - out;
            int z = !alongX ? between(r, near.getMinZ(), near.getMaxZ()) : plus ? near.getMaxZ() + out : near.getMinZ() - out;
            BlockPos spot = new BlockPos(x, 0, z);
            if (inside(boxes, spot, strict == 2 ? 2 : 1) || crowded(found, spot, strict == 2 ? 7 : 4)) continue;
            if (strict > 0 && wet(w, gen, spot)) continue;
            found.add(spot);
        }
        return found;
    }

    private static int between(Random r, int a, int b) {
        return a + r.nextInt(b - a + 1);
    }

    private static boolean inside(List<BlockBox> boxes, BlockPos p, int margin) {
        for (BlockBox b : boxes) {
            if (p.getX() >= b.getMinX() - margin && p.getX() <= b.getMaxX() + margin
                    && p.getZ() >= b.getMinZ() - margin && p.getZ() <= b.getMaxZ() + margin) return true;
        }
        return false;
    }

    private static boolean crowded(List<BlockPos> found, BlockPos p, int gap) {
        for (BlockPos f : found) if (Math.abs(f.getX() - p.getX()) < gap && Math.abs(f.getZ() - p.getZ()) < gap) return true;
        return false;
    }

    private static boolean wet(ServerWorld w, ChunkGenerator gen, BlockPos p) {
        var noise = w.getChunkManager().getNoiseConfig();
        return gen.getHeightInGround(p.getX(), p.getZ(), Heightmap.Type.WORLD_SURFACE_WG, w, noise)
                != gen.getHeightInGround(p.getX(), p.getZ(), Heightmap.Type.OCEAN_FLOOR_WG, w, noise);
    }

    @Override
    public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
        StructureWorldAccess w = ctx.getWorld();
        ServerWorld sw = w.toServerWorld();
        if (!(w instanceof ChunkRegion region)) return false;
        ChunkPos here = new ChunkPos(ctx.getOrigin());
        boolean any = false;
        for (StructureStart start : sw.getStructureAccessor().forRegion(region).getStructureStarts(here, s -> true)) {
            if (!abandoned(start)) continue;
            for (BlockPos spot : spots(sw, ctx.getGenerator(), start)) {
                if (spot.getX() >> 4 != here.x || spot.getZ() >> 4 != here.z) continue;
                bury(w, spot.up(w.getTopY(Heightmap.Type.WORLD_SURFACE_WG, spot.getX(), spot.getZ())), ctx.getRandom());
                any = true;
            }
        }
        return any;
    }

    /** top — клітинка над землею: тут надгробок, останки на 3 блоки нижче. */
    private static void bury(StructureWorldAccess w, BlockPos top, Random r) {
        GhostType type = GraveFeature.pick(r);
        BlockPos remains = top.down(3);
        BlockPos beside = remains.offset(Direction.Type.HORIZONTAL.random(r));
        for (int i = 1; i <= 2; i++) fill(w, top.down(i));
        fill(w, remains.down());
        BlockState stone = GraveFeature.tombstoneFor(w, top).getDefaultState()
                .with(TombstoneBlock.FACING, Direction.Type.HORIZONTAL.random(r));
        set(w, top, stone);
        set(w, top.up(), Blocks.AIR.getDefaultState());
        set(w, remains, ModBlocks.remainsOf(type).getDefaultState());
        if (r.nextInt(5) < 2) {
            set(w, beside, ModBlocks.BURIAL_URN.getDefaultState());
            fill(w, beside.up());
            fill(w, beside.down());
        }
    }

    /** Під могилою не має бути порожнечі й води. */
    private static void fill(StructureWorldAccess w, BlockPos p) {
        if (w.getBlockState(p).isAir() || !w.getFluidState(p).isEmpty()) set(w, p, Blocks.COARSE_DIRT.getDefaultState());
    }

    private static void set(StructureWorldAccess w, BlockPos p, BlockState s) {
        w.setBlockState(p, s, Block.NOTIFY_LISTENERS);
    }
}