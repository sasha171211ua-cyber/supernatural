package com.supernatural.block;

import com.supernatural.entity.CrumbleEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

/** Погребальна урна. Тріщини (crack) видно лише під час анімації зникнення. */
public class UrnBlock extends DecorBlock {
    public static final IntProperty CRACK = IntProperty.of("crack", 0, 2);

    public UrnBlock(Settings settings, VoxelShape shape) {
        super(settings, shape);
        setDefaultState(getDefaultState().with(CRACK, 0));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(CRACK);
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (world instanceof ServerWorld sw) CrumbleEntity.spawn(sw, pos, state, CrumbleEntity.Kind.SHATTER);
        return super.onBreak(world, pos, state, player);
    }
}