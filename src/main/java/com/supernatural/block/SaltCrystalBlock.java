package com.supernatural.block;

import net.minecraft.block.AmethystClusterBlock;
import net.minecraft.block.BlockState;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

/** Соляний кристал: зрідка поблискує. */
public class SaltCrystalBlock extends AmethystClusterBlock {
    public SaltCrystalBlock(float height, float xzOffset, Settings settings) {
        super(height, xzOffset, settings);
    }

    @Override
    public void randomDisplayTick(BlockState state, World world, BlockPos pos, Random random) {
        if (random.nextInt(12) != 0) return;
        world.addParticle(ParticleTypes.WAX_OFF, pos.getX() + 0.25 + random.nextDouble() * 0.5,
                pos.getY() + 0.25 + random.nextDouble() * 0.5, pos.getZ() + 0.25 + random.nextDouble() * 0.5, 0, 0.02, 0);
    }
}