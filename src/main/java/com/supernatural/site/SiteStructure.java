package com.supernatural.site;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.supernatural.SupernaturalMod;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;

import java.util.Optional;

/** Кладовище або занедбаний будинок: один із трьох варіантів на рівній сухій місцині. */
public class SiteStructure extends Structure {
    public static final MapCodec<SiteStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Structure.configCodecBuilder(i),
            Codec.BOOL.fieldOf("house").forGetter(s -> s.house)).apply(i, SiteStructure::new));
    public static final StructureType<SiteStructure> TYPE =
            Registry.register(Registries.STRUCTURE_TYPE, SupernaturalMod.id("site"), () -> CODEC);
    public static final StructurePieceType PIECE =
            Registry.register(Registries.STRUCTURE_PIECE, SupernaturalMod.id("site"), SitePiece::new);
    /** Найбільший перепад висот під ділянкою. */
    private static final int MAX_SLOPE = 5;

    public final boolean house;

    public SiteStructure(Structure.Config config, boolean house) {
        super(config);
        this.house = house;
    }

    public static void register() {
    }

    @Override
    protected Optional<Structure.StructurePosition> getStructurePosition(Structure.Context ctx) {
        Site site = Site.variant(house, ctx.random().nextInt(3));
        BlockRotation turn = BlockRotation.random(ctx.random());
        BlockPos middle = new BlockPos((site.min.getX() + site.max.getX()) / 2, 0, (site.min.getZ() + site.max.getZ()) / 2).rotate(turn);
        BlockPos flat = new BlockPos(ctx.chunkPos().getStartX() + 8 - middle.getX(), 0, ctx.chunkPos().getStartZ() + 8 - middle.getZ());

        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, sum = 0;
        for (int i = 0; i < 9; i++) { // сітка 3×3 точки
            int lx = site.min.getX() + (site.max.getX() - site.min.getX()) * (i % 3) / 2;
            int lz = site.min.getZ() + (site.max.getZ() - site.min.getZ()) * (i / 3) / 2;
            BlockPos c = flat.add(new BlockPos(lx, 0, lz).rotate(turn));
            int top = height(ctx, c, Heightmap.Type.WORLD_SURFACE_WG);
            if (top != height(ctx, c, Heightmap.Type.OCEAN_FLOOR_WG)) return Optional.empty(); // вода
            low = Math.min(low, top);
            high = Math.max(high, top);
            sum += top;
        }
        if (high - low > MAX_SLOPE) return Optional.empty();
        BlockPos origin = flat.up(Math.round(sum / 9.0f));
        long seed = ctx.random().nextLong();
        return Optional.of(new Structure.StructurePosition(origin.add(middle),
                pieces -> pieces.addPiece(new SitePiece(site, origin, turn, seed))));
    }

    private static int height(Structure.Context ctx, BlockPos c, Heightmap.Type type) {
        return ctx.chunkGenerator().getHeightInGround(c.getX(), c.getZ(), type, ctx.world(), ctx.noiseConfig());
    }

    @Override
    public StructureType<?> getType() {
        return TYPE;
    }
}