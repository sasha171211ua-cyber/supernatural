package com.supernatural.world;

import com.supernatural.SupernaturalMod;
import com.supernatural.block.ModBlocks;
import com.supernatural.block.RemainsBlock;
import com.supernatural.block.TombstoneBlock;
import com.supernatural.ghost.GhostType;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

/** Підземна могила: надгробок на підлозі печери (навколо повітря) + камера 2×1 з останками під ним. */
public class GraveFeature extends Feature<DefaultFeatureConfig> {
    private static final GhostType[] ORDER = {
            GhostType.NORMAL, GhostType.EVIL, GhostType.STRONG,
            GhostType.CURSED, GhostType.ANCIENT, GhostType.PEACEFUL};
    // Ймовірності типів для підземель: 30 / 25 / 20 / 10 / 13 / 2
    private static final int[] WEIGHTS = {30, 25, 20, 10, 13, 2};

    // Біоми для кожного вигляду надгробка: data/supernatural/tags/worldgen/biome/
    private static final TagKey<Biome> MOSSY = TagKey.of(RegistryKeys.BIOME, SupernaturalMod.id("grave_mossy"));
    private static final TagKey<Biome> SANDY = TagKey.of(RegistryKeys.BIOME, SupernaturalMod.id("grave_sandy"));
    private static final TagKey<Biome> SNOWY = TagKey.of(RegistryKeys.BIOME, SupernaturalMod.id("grave_snowy"));
    private static final TagKey<Biome> DEEP = TagKey.of(RegistryKeys.BIOME, SupernaturalMod.id("grave_deep"));

    // Сітка могил: на кожну ділянку 5×5 чанків одна, і між сусідніми завжди щонайменше 2 порожні чанки
    private static final int SPACING = 5, SEPARATION = 3;

    /** Чи обрано цей чанк для могили. Залежить лише від зерна світу й координат. */
    public static boolean isGraveChunk(long seed, int cx, int cz) {
        int gx = Math.floorDiv(cx, SPACING), gz = Math.floorDiv(cz, SPACING);
        Random r = Random.create(seed + gx * 341873128712L + gz * 132897987541L + 30805771L);
        return cx == gx * SPACING + r.nextInt(SPACING - SEPARATION + 1) && cz == gz * SPACING + r.nextInt(SPACING - SEPARATION + 1);
    }

    private static boolean hasGrave(StructureWorldAccess w, BlockPos o) {
        for (ChunkSection s : w.getChunk(o).getSectionArray()) {
            if (s != null && !s.isEmpty() && s.hasAny(st -> st.getBlock() instanceof RemainsBlock)) return true;
        }
        return false;
    }

    public GraveFeature() {
        super(DefaultFeatureConfig.CODEC);
    }

    public static GhostType pick(Random r) {
        int roll = r.nextInt(100);
        int sum = 0;
        for (int i = 0; i < WEIGHTS.length; i++) {
            sum += WEIGHTS[i];
            if (roll < sum) return ORDER[i];
        }
        return GhostType.NORMAL;
    }

    private static BlockState floorFor(GhostType t) {
        return switch (t) {
            case EVIL -> Blocks.BLACKSTONE.getDefaultState();
            case STRONG -> Blocks.STONE_BRICKS.getDefaultState();
            case CURSED -> Blocks.SOUL_SOIL.getDefaultState();
            case ANCIENT -> Blocks.CHISELED_STONE_BRICKS.getDefaultState();
            case PEACEFUL -> Blocks.MOSS_BLOCK.getDefaultState();
            default -> Blocks.COARSE_DIRT.getDefaultState();
        };
    }

    /** Вигляд надгробка за місцем: спершу біом, потім глибина. */
    public static Block tombstoneFor(StructureWorldAccess w, BlockPos o) {
        RegistryEntry<Biome> biome = w.getBiome(o);
        if (biome.isIn(DEEP)) return ModBlocks.TOMBSTONE_CURSED;
        if (biome.isIn(MOSSY)) return ModBlocks.TOMBSTONE_OLD;
        if (biome.isIn(SANDY)) return ModBlocks.TOMBSTONE_ANCIENT;
        if (biome.isIn(SNOWY)) return ModBlocks.TOMBSTONE_PEACEFUL;
        return o.getY() < 0 ? ModBlocks.TOMBSTONE_CURSED : ModBlocks.TOMBSTONE_NORMAL;
    }

    @Override
    public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
        StructureWorldAccess w = ctx.getWorld();
        BlockPos o = ctx.getOrigin(); // повітря над підлогою печери
        Random r = ctx.getRandom();

        if (!isGraveChunk(w.getSeed(), o.getX() >> 4, o.getZ() >> 4) || hasGrave(w, o)) return false;

        // навколо надгробка має бути повітря: його клітинка, 4 сусіди й 2 блоки вгору
        if (!w.getBlockState(o).isAir()) return false;
        for (Direction d : Direction.Type.HORIZONTAL) {
            if (!w.getBlockState(o.offset(d)).isAir()) return false;
        }
        if (!w.getBlockState(o.up()).isAir() || !w.getBlockState(o.up(2)).isAir()) return false;

        // під ним суцільна порода без рідини (там камера)
        for (int i = 1; i <= 4; i++) {
            BlockPos p = o.down(i);
            if (w.getBlockState(p).isAir() || !w.getFluidState(p).isEmpty()) return false;
        }

        GhostType type = pick(r);
        BlockPos remains = o.down(3);
        BlockPos second = remains.offset(Direction.Type.HORIZONTAL.random(r));
        if (!w.getFluidState(second).isEmpty() || !w.getFluidState(second.down()).isEmpty()) return false;

        set(w, o, tombstoneFor(w, o).getDefaultState()
                .with(TombstoneBlock.FACING, Direction.Type.HORIZONTAL.random(r)));
        set(w, remains, ModBlocks.remainsOf(type).getDefaultState());
        set(w, second, ModBlocks.BURIAL_URN.getDefaultState());
        set(w, remains.down(), floorFor(type));
        set(w, second.down(), floorFor(type));
        return true;
    }

    private static void set(StructureWorldAccess w, BlockPos p, BlockState s) {
        w.setBlockState(p, s, Block.NOTIFY_LISTENERS);
    }
}
