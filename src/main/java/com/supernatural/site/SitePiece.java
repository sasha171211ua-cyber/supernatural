package com.supernatural.site;

import com.supernatural.SupernaturalMod;
import com.supernatural.block.ModBlocks;
import com.supernatural.ghost.GhostType;
import com.supernatural.world.GraveFeature;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;

/** Уся ділянка одним шматком. origin — світові координати місцевої точки (0, 0, 0). */
public class SitePiece extends StructurePiece {
    public final Site site;
    public final BlockPos origin;
    public final BlockRotation turn;
    private final long seed;

    public SitePiece(Site site, BlockPos origin, BlockRotation turn, long seed) {
        super(SiteStructure.PIECE, 0, box(site, origin, turn));
        this.site = site;
        this.origin = origin;
        this.turn = turn;
        this.seed = seed;
    }

    public SitePiece(StructureContext context, NbtCompound nbt) {
        super(SiteStructure.PIECE, nbt);
        this.site = Site.byId(nbt.getString("Site"));
        this.origin = BlockPos.fromLong(nbt.getLong("Origin"));
        this.turn = BlockRotation.values()[nbt.getInt("Turn") & 3];
        this.seed = nbt.getLong("Seed");
    }

    /** Низ меж — на рівні землі: гра вирівнює рельєф саме до нього, а підвал лишається під землею. */
    private static BlockBox box(Site site, BlockPos origin, BlockRotation turn) {
        BlockPos a = origin.add(site.min.rotate(turn)), b = origin.add(site.max.rotate(turn));
        return new BlockBox(Math.min(a.getX(), b.getX()), origin.getY() + 1, Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ()));
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putString("Site", site.id);
        nbt.putLong("Origin", origin.asLong());
        nbt.putInt("Turn", turn.ordinal());
        nbt.putLong("Seed", seed);
    }

    public BlockPos at(BlockPos local) {
        return origin.add(local.rotate(turn));
    }

    /** Ділянка ставиться після дерев: прибираємо крони й стовбури, що лишилися б висіти над нею. */
    private void clearCanopy(StructureWorldAccess world, BlockBox chunkBox) {
        for (int x = Math.max(boundingBox.getMinX(), chunkBox.getMinX()); x <= Math.min(boundingBox.getMaxX(), chunkBox.getMaxX()); x++) {
            for (int z = Math.max(boundingBox.getMinZ(), chunkBox.getMinZ()); z <= Math.min(boundingBox.getMaxZ(), chunkBox.getMaxZ()); z++) {
                for (int y = boundingBox.getMaxY() + 1; y <= boundingBox.getMaxY() + 28; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = world.getBlockState(p);
                    if (s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.LOGS) || s.isOf(Blocks.SNOW)) {
                        world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random,
                         BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        StructureTemplate template = world.toServerWorld().getStructureTemplateManager()
                .getTemplateOrBlank(SupernaturalMod.id(site.id));
        BlockPos corner = at(site.min);
        StructurePlacementData how = new StructurePlacementData().setRotation(turn).setBoundingBox(chunkBox);
        template.place(world, corner, corner, how, random, Block.NOTIFY_LISTENERS);

        clearCanopy(world, chunkBox);

        // у файлі скрізь звичайні останки: справжній вид привида обирається тут, однаково для всіх чанків ділянки
        Random dice = Random.create(seed);
        for (BlockPos local : site.remains) {
            GhostType type = GraveFeature.pick(dice);
            while (!type.hostile() && (site.house || site == Site.CEMETERY_3)) type = GraveFeature.pick(dice);
            BlockPos pos = at(local);
            if (chunkBox.contains(pos)) world.setBlockState(pos, ModBlocks.remainsOf(type).getDefaultState(), Block.NOTIFY_LISTENERS);
            if (site.house || dice.nextBoolean()) continue; // у половини могил кладовища урни немає
            BlockPos urn = at(local.south());
            if (chunkBox.contains(urn)) world.setBlockState(urn, Blocks.COARSE_DIRT.getDefaultState(), Block.NOTIFY_LISTENERS);
        }
    }
}