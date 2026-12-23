package com.supernatural.block;

import com.supernatural.entity.CrumbleEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

/** Погребальна урна. Тріщини (crack) видно лише під час анімації зникнення. */
public class UrnBlock extends DecorBlock {
    public static final IntProperty CRACK = IntProperty.of("crack", 0, 2);
    /** Урна з могили має вміст (loot_table/blocks/burial_urn), поставлена гравцем — порожня. */
    public static final BooleanProperty EMPTY = BooleanProperty.of("empty");

    public UrnBlock(Settings settings, VoxelShape shape) {
        super(settings, shape);
        setDefaultState(getDefaultState().with(CRACK, 0).with(EMPTY, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(CRACK, EMPTY);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState().with(EMPTY, true);
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        ItemStack tool = player.getMainHandStack();
        boolean whole = tool.getEnchantments().getEnchantments().stream()
                .anyMatch(e -> e.matchesKey(Enchantments.SILK_TOUCH)); // шовковий дотик: урна лишається цілою
        if (!whole && world instanceof ServerWorld sw) CrumbleEntity.spawn(sw, pos, state, CrumbleEntity.Kind.SHATTER);
        return super.onBreak(world, pos, state, player);
    }
}